package dev.pgs;

import android.app.Application;
import android.os.SystemClock;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

/**
 * Owns the VGP runtime-only state that must never persist: the guard reason, status text and the
 * on-screen target marker, plus the enable/cooldown-guard decision and the optional result
 * notification. Extracted from Control so this state has a single owner with explicit injected
 * dependencies.
 *
 * <p>The persistent VGP preferences (overlay, stop-on-cooldown, option mask) and the enabled/ready
 * flags stay as Control fields and are read/written through the accessors passed to the constructor,
 * so the runtime state lives in exactly one place and is never duplicated. The enabled/ready flags
 * remain at the Control bridge boundary, alongside its other feature readiness flags.
 *
 * <p>Locking: {@link #lock} serializes the compound enabled/target/guard decisions. The cooldown
 * clock is always read before the lock is taken, so the controller lock is never nested with
 * Cooldown's. The notification path and {@code saveSettings} run with no lock held. Turning VGP on
 * is refused while a live cooldown is guarded; a live cooldown trips it off through the heartbeat and
 * it stays off (no auto-resume); losing the foreground switches it off with a sticky reason.
 */
final class VgpController {
    /** Serializes the compound enabled/target/guard decisions; never held across Cooldown. */
    private final Object lock = new Object();
    /** Sticky reason for the current VGP pause/refusal; takes priority over native status when set. */
    private volatile String guardReason = "";
    static final int VISUAL_OFF=0,VISUAL_ON=1,VISUAL_PAUSED=2;
    private static final String COOLDOWN_PAUSE="Paused for active cooldown; tap VGP to resume once it clears";
    private volatile String status = "Waiting for VGP support";
    private volatile float targetX, targetY;
    private volatile long targetAt;
    private volatile boolean targetSpin;
    private MarkerClock stagedClock,activeClock;
    private MarkerPlacement stagedPlacement,activePlacement;
    private volatile Application application;
    private long lastOutcomeSerial,outcomeAcceptAfter;
    private OutcomeNotice outcome;

    private final BooleanSupplier enabled;
    private final Consumer<Boolean> enabledWriter;
    private final BooleanSupplier overlay;
    private final Consumer<Boolean> overlayWriter;
    private final BooleanSupplier stopOnCooldown;
    private final Consumer<Boolean> stopWriter;
    private final BooleanSupplier foreground;
    private final IntSupplier options;
    private final LongSupplier cooldownRemaining;
    private final Consumer<String> cooldownAction;
    private final BiConsumer<String,String> event;
    private final Runnable save;

    VgpController(BooleanSupplier enabled, Consumer<Boolean> enabledWriter,
                  BooleanSupplier overlay, Consumer<Boolean> overlayWriter,
                  BooleanSupplier stopOnCooldown, Consumer<Boolean> stopWriter,
                  BooleanSupplier foreground, IntSupplier options,
                  LongSupplier cooldownRemaining, Consumer<String> cooldownAction,
                  BiConsumer<String,String> event, Runnable save) {
        this.enabled = enabled; this.enabledWriter = enabledWriter;
        this.overlay = overlay; this.overlayWriter = overlayWriter;
        this.stopOnCooldown = stopOnCooldown; this.stopWriter = stopWriter;
        this.foreground = foreground; this.options = options;
        this.cooldownRemaining = cooldownRemaining; this.cooldownAction = cooldownAction;
        this.event = event; this.save = save;
    }

    void setApplication(Application app) { application = app; }

    /** The overlay toggle persists; turning it off also clears the runtime enable, target and guard. */
    void setOverlay(boolean value) {
        synchronized(lock) { overlayWriter.accept(value); if(!value)enabledWriter.accept(false); targetAt=0; clearMarkerClock(); revokeOutcome(); guardReason=""; }
        save.run();
    }
    /**
     * VGP active state is runtime only (never persisted). Turning it on while the cooldown guard is
     * armed and a cooldown is live is refused with a visible reason; turning it off clears the guard.
     */
    void setEnabled(boolean value) {
        if(!value){synchronized(lock){enabledWriter.accept(false);targetAt=0;clearMarkerClock();revokeOutcome();guardReason="";status="Off";}return;}
        // Read Cooldown before taking the lock so the two locks are never nested.
        boolean cooldownActive=stopOnCooldown.getAsBoolean()&&cooldownRemaining.getAsLong()>0;
        boolean refused=false,on=false;
        synchronized(lock){
            if(!overlay.getAsBoolean()||!foreground.getAsBoolean()){enabledWriter.accept(false);targetAt=0;clearMarkerClock();revokeOutcome();}
            else if(cooldownActive){enabledWriter.accept(false);targetAt=0;clearMarkerClock();revokeOutcome();guardReason="Cooldown active; tap VGP after it clears";refused=true;}
            else{if(!enabled.getAsBoolean())revokeOutcome();enabledWriter.accept(true);guardReason="";on=true;}
        }
        if(refused)event.accept("vgp-cooldown-guard","Enable refused; cooldown active");
        else if(on)event.accept("vgp-enabled","ON; runtime only");
    }
    /**
     * Arms or disarms the optional cooldown safety. Arming it while VGP is already active and a
     * cooldown is live switches VGP off immediately; disarming clears any lingering guard reason.
     */
    void setStopOnCooldown(boolean value) {
        boolean cooldownActive=value&&cooldownRemaining.getAsLong()>0;
        boolean tripped=false;
        synchronized(lock){
            stopWriter.accept(value);
            if(!value)guardReason="";
            else if(enabled.getAsBoolean()&&cooldownActive){enabledWriter.accept(false);targetAt=0;clearMarkerClock();revokeOutcome();guardReason=COOLDOWN_PAUSE;tripped=true;}
        }
        save.run();
        event.accept("vgp-stop-on-cooldown",value?(tripped?"ON; switched VGP off for active cooldown":"ON"):"OFF");
    }
    /**
     * When the guard is armed, a live cooldown trips VGP off before the next request and it stays off
     * (no auto-resume). Driven by the enabled/allowed heartbeat; the Cooldown read happens with no
     * lock held and logs only on the single off transition.
     */
    void guardCooldown() {
        if(!(enabled.getAsBoolean()&&stopOnCooldown.getAsBoolean()))return;
        if(cooldownRemaining.getAsLong()<=0)return;
        boolean tripped=false;
        synchronized(lock){
            if(enabled.getAsBoolean()&&stopOnCooldown.getAsBoolean()){enabledWriter.accept(false);targetAt=0;clearMarkerClock();revokeOutcome();guardReason=COOLDOWN_PAUSE;tripped=true;}
        }
        if(tripped)event.accept("vgp-cooldown-guard","VGP switched off; cooldown active");
    }
    // Read-only projection of existing state, never a new permission or auto-resume rule.
    int visualState(boolean held){
        synchronized(lock){
            if(!overlay.getAsBoolean()||!foreground.getAsBoolean())return VISUAL_OFF;
            if(enabled.getAsBoolean())return held?VISUAL_PAUSED:VISUAL_ON;
            return COOLDOWN_PAUSE.equals(guardReason)?VISUAL_PAUSED:VISUAL_OFF;
        }
    }
    void setStatus(String value) { status = value; }
    /** A guard reason (cooldown pause/refusal) is shown in place of a generic native status. */
    String status() { String reason=guardReason; return reason.length()>0?I18n.t(reason):status; }

    // Clock is accepted only alongside the following matching marker update.
    // CLOCK_BOOTTIME and elapsedRealtime share the same device clock.
    static final class MarkerClock {
        final long sample,start,end;
        final double x,y;
        MarkerClock(long sample,long start,long end,double x,double y){
            this.sample=sample;this.start=start;this.end=end;this.x=x;this.y=y;
        }
        static MarkerClock parse(String detail,long now){
            if(detail==null||detail.length()>160)return null;
            try{
                String[] p=detail.split("\\|",-1);if(p.length!=5)return null;
                long sample=Long.parseLong(p[0]),start=Long.parseLong(p[1]),end=Long.parseLong(p[2]);
                double x=Double.parseDouble(p[3]),y=Double.parseDouble(p[4]);
                if(start<=0||sample<start||end<=sample||end-start>1800||sample>now||now-sample>250||now>=end||
                   !Double.isFinite(x)||!Double.isFinite(y)||x<0||x>1||y<0||y>1)return null;
                return new MarkerClock(sample,start,end,x,y);
            }catch(RuntimeException invalid){return null;}
        }
        boolean matches(double x,double y,long now){
            return now>=sample&&now-sample<=250&&now<end&&Math.abs(this.x-x)<=.000001&&Math.abs(this.y-y)<=.000001;
        }
        float remaining(long now){
            if(now<sample||now-sample>250||now>=end)return -1;
            return Math.max(0f,Math.min(1f,(float)(end-now)/(end-start)));
        }
    }
    static final class MarkerPlacement {
        final long sample;
        final boolean visible,spin,offscreen;
        final double baseX,baseY;
        final int width,height;
        final float x,y,angle;
        MarkerPlacement(long sample,boolean visible,boolean spin,double bx,double by,int w,int h,float x,float y,float angle,boolean off){
            this.sample=sample;this.visible=visible;this.spin=spin;baseX=bx;baseY=by;width=w;height=h;this.x=x;this.y=y;this.angle=angle;offscreen=off;
        }
        static MarkerPlacement parse(String detail,long now){
            if(detail==null||detail.length()>240)return null;
            try{
                String[] p=detail.split("\\|",-1);if(p.length!=11)return null;
                long sample=Long.parseLong(p[0]);
                int visible=Integer.parseInt(p[1]),spin=Integer.parseInt(p[2]),w=Integer.parseInt(p[5]),h=Integer.parseInt(p[6]),off=Integer.parseInt(p[10]);
                double bx=Double.parseDouble(p[3]),by=Double.parseDouble(p[4]);
                float x=Float.parseFloat(p[7]),y=Float.parseFloat(p[8]),angle=Float.parseFloat(p[9]);
                if(sample<=0||sample>now||now-sample>250||visible<0||visible>1||spin<0||spin>1||off<0||off>1||
                   !Double.isFinite(bx)||!Double.isFinite(by)||Math.abs(bx)>1000||Math.abs(by)>1000||
                   (visible==1&&(bx<0||bx>1||by<0||by>1))||w<1||h<1||w>16384||h>16384||
                   !Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(angle)||x<0||x>1||y<0||y>1||
                   Math.abs(angle)>180||(off==0&&angle!=0)||(off==1&&x>0&&x<1&&y>0&&y<1))return null;
                return new MarkerPlacement(sample,visible==1,spin==1,bx,by,w,h,x,y,angle,off==1);
            }catch(RuntimeException invalid){return null;}
        }
        boolean fresh(long now){return now>=sample&&now-sample<=250;}
        boolean matches(boolean visible,double bx,double by,boolean spin,long now){
            return fresh(now)&&this.visible==visible&&this.spin==spin&&Math.abs(baseX-bx)<=.000001&&Math.abs(baseY-by)<=.000001;
        }
    }
    private void clearMarkerClock(){stagedClock=null;activeClock=null;stagedPlacement=null;activePlacement=null;}
    void stageMarkerPlacement(String detail){
        synchronized(lock){
            stagedPlacement=MarkerPlacement.parse(detail,SystemClock.elapsedRealtime());
            if(stagedPlacement==null)activePlacement=null;
        }
    }
    MarkerPlacement targetPlacement(){
        synchronized(lock){
            return activePlacement!=null&&activePlacement.fresh(SystemClock.elapsedRealtime())&&
                   overlay.getAsBoolean()&&enabled.getAsBoolean()&&foreground.getAsBoolean()?activePlacement:null;
        }
    }
    void stageMarkerClock(String detail){
        synchronized(lock){
            stagedClock=MarkerClock.parse(detail,SystemClock.elapsedRealtime());
            if(stagedClock==null)activeClock=null;
        }
    }
    float targetRemaining(){
        synchronized(lock){
            if(activeClock==null||targetAt<=0||targetSpin||!overlay.getAsBoolean()||
               !enabled.getAsBoolean()||!foreground.getAsBoolean())return -1;
            return activeClock.remaining(SystemClock.elapsedRealtime());
        }
    }
    void setTarget(boolean visible,double x,double y,boolean spin) {
        synchronized(lock){
            long now=SystemClock.elapsedRealtime();
            MarkerClock offered=stagedClock;MarkerPlacement placement=stagedPlacement;clearMarkerClock();
            if(placement!=null&&placement.matches(visible,x,y,spin,now)&&overlay.getAsBoolean()&&enabled.getAsBoolean()&&foreground.getAsBoolean())activePlacement=placement;
            if(!visible){if(targetAt>0)targetAt=Math.min(targetAt,now-600);return;}
            if(!Double.isFinite(x)||!Double.isFinite(y)||x<0||x>1||y<0||y>1){targetAt=0;return;}
            targetX=(float)x;targetY=(float)y;targetSpin=spin;targetAt=now;
            if(!spin&&offered!=null&&offered.matches(x,y,now)&&enabled.getAsBoolean()&&overlay.getAsBoolean())activeClock=offered;
        }
    }
    /** Drops any pending target without touching the enable/guard state (used on settings reload). */
    void clearTarget() { synchronized(lock){targetAt=0;clearMarkerClock();} }
    boolean targetVisible(boolean allowed,boolean mapVisible) {
        long age=SystemClock.elapsedRealtime()-targetAt;
        return allowed&&mapVisible&&targetAt>0&&age>=0&&age<1200;
    }
    float targetX() { return targetX; }
    float targetY() { return targetY; }
    boolean targetSpin() { return targetSpin; }

    static final class OutcomeNotice {
        final long serial,sample;
        final String key;
        final int kind;
        final boolean success;
        OutcomeNotice(long serial,long sample,String key,int kind,boolean success){
            this.serial=serial;this.sample=sample;this.key=key;this.kind=kind;this.success=success;
        }
        boolean fresh(long now){return sample>0&&now>=sample&&now-sample<=600;}
        static OutcomeNotice parse(String detail,long now){
            if(detail==null||detail.length()>96)return null;
            try{
                String[] p=detail.split("\\|",-1);if(p.length!=4)return null;
                long serial=Long.parseLong(p[0]),sample=Long.parseLong(p[1]);
                int kind=Integer.parseInt(p[2]),ok=Integer.parseInt(p[3]);
                if(serial<=0||sample<=0||now<sample||now-sample>600||
                   (kind!=1&&kind!=2)||(ok!=0&&ok!=1))return null;
                boolean success=ok==1;
                return new OutcomeNotice(serial,sample,key(kind==1?"catch":"spin",success),kind,success);
            }catch(RuntimeException invalid){return null;}
        }
        boolean newerThan(long previous,long revokedAt){return serial>previous&&sample>revokedAt;}
        static String key(String action,boolean success){
            if("catch".equals(action))return success?"Pokémon caught":"Pokémon not caught";
            if("spin".equals(action))return success?"PokéStop spun":"Spin unsuccessful";
            return null;
        }
    }
    OutcomeNotice outcomeNotice(){
        synchronized(lock){
            if(outcome==null||!outcome.fresh(SystemClock.elapsedRealtime())||!enabled.getAsBoolean()||
               !overlay.getAsBoolean()||!foreground.getAsBoolean()){outcome=null;return null;}
            return outcome;
        }
    }
    // Caller holds lock. A delayed receipt from before disable/menu cannot
    // become a new visual outcome when the overlay is enabled again.
    private void revokeOutcome(){outcome=null;outcomeAcceptAfter=SystemClock.elapsedRealtime();}
    void discardOutcome(){synchronized(lock){revokeOutcome();}}
    void consumeOutcome(long serial){synchronized(lock){if(outcome!=null&&outcome.serial==serial)outcome=null;}}
    void visualOutcome(String detail){
        synchronized(lock){
            OutcomeNotice next=OutcomeNotice.parse(detail,SystemClock.elapsedRealtime());
            if(next==null||!next.newerThan(lastOutcomeSerial,outcomeAcceptAfter)||
               !enabled.getAsBoolean()||!overlay.getAsBoolean()||!foreground.getAsBoolean())return;
            lastOutcomeSerial=next.serial;outcome=next;
        }
    }
    void result(String action,boolean success) {
        String key=OutcomeNotice.key(action,success);
        if(key==null)return;
        // Existing opcode 58 still owns the gameplay cooldown and notification.
        // Only the separately serial-bound visual receipt can create a toast.
        if(success&&"spin".equals(action))cooldownAction.accept("Pokestop spin");
        Application app=application;if(!enabled.getAsBoolean()||(options.getAsInt()&4)==0||app==null)return;
        if(android.os.Build.VERSION.SDK_INT>=33&&app.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
        try{android.app.NotificationManager manager=(android.app.NotificationManager)app.getSystemService(android.content.Context.NOTIFICATION_SERVICE);
            manager.createNotificationChannel(new android.app.NotificationChannel("pgs-vgp",I18n.t("PGS VGP"),android.app.NotificationManager.IMPORTANCE_LOW));
            String message=key;
            manager.notify(7301,new android.app.Notification.Builder(app,"pgs-vgp").setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle(I18n.t("PGS VGP")).setContentText(I18n.t(message)).setAutoCancel(true).build());
        }catch(RuntimeException error){event.accept("vgp-notification-error",error.toString());}
    }
    /** Losing the foreground switches VGP off, clears any target, and never auto-resumes. */
    void suspend() {
        synchronized(lock){enabledWriter.accept(false);targetAt=0;clearMarkerClock();revokeOutcome();guardReason="App left foreground; tap VGP to start";}
    }
}
