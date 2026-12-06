package dev.pgs;

/**
 * Runs real Control VGP policy to exercise VgpController state transitions; the Android shells and
 * the controllable Cooldown clock are supplied by test_control_java.py. These transitions (cooldown
 * refusal, guard trip, no auto-resume, background off, overlay off) were previously only covered by
 * device testing.
 */
public final class VgpControllerTest {
    private static void check(boolean value,String message) { if(!value)throw new AssertionError(message); }
    private static void foreground(boolean value) throws Exception {
        java.lang.reflect.Field field=Control.class.getDeclaredField("foreground");
        field.setAccessible(true); field.setBoolean(null,value);
    }
    private static boolean logged(String kind,String detail) {
        return android.util.Log.lines.stream().anyMatch(line->line.contains("["+kind+"] "+detail));
    }
    public static void main(String[] args) throws Exception {
        // Overlay off: the feature cannot be active regardless of an enable request.
        check(!Control.vgpOverlay() && !Control.vgpEnabled(),"Default overlay/active off");
        check(Control.vgpVisualState()==VgpController.VISUAL_OFF,"Initial visual off");
        foreground(true);
        Control.setVgpEnabled(true);
        check(!Control.vgpEnabled(),"Enable refused while overlay off");

        // Overlay on, no cooldown armed: an enable request turns the runtime flag on.
        Control.setVgpOverlay(true);
        Control.setVgpEnabled(true);
        check(Control.vgpEnabled() && Control.vgpOverlay(),"Enabled with overlay on in foreground");
        check(Control.vgpVisualState()==VgpController.VISUAL_ON,"Enabled visual on");
        check(logged("vgp-enabled","ON; runtime only"),"Enable logged");
        java.util.Properties spin=new java.util.Properties();
        spin.setProperty("smartCatchEnabled","true");spin.setProperty("smartCatchSpinGyms","true");
        SmartCatchSettings.read(spin);
        Control.event("gym-spin","{\"message\":\"Gym spun\"}");
        check(Control.vgpStatus().equals("Gym spun"),"Gym spin reports through VGP status");
        SmartCatchSettings.read(new java.util.Properties());Control.setVgpStatus("Ready");
        Control.event("gym-spin","{\"message\":\"Gym spun\"}");
        check(Control.vgpStatus().equals("Ready"),"Late gym spin status ignored when VGP+ gym spin is disabled");

        // Arming the guard with no live cooldown keeps VGP on.
        Control.setVgpStopOnCooldown(true);
        check(Control.vgpStopOnCooldown() && Control.vgpEnabled(),"Arming guard without cooldown keeps VGP on");

        // A live cooldown trips VGP off through the heartbeat and shows the sticky pause reason.
        Cooldown.remaining=5000;
        check(!Control.vgpEnabled(),"Live cooldown trips VGP off");
        check(Control.vgpVisualState()==VgpController.VISUAL_PAUSED,"Real cooldown trip has pause visual");
        check(Control.vgpStatus().equals("Paused for active cooldown; tap VGP to resume once it clears"),"Pause reason shown");
        check(logged("vgp-cooldown-guard","VGP switched off; cooldown active"),"Guard trip logged");

        // No auto-resume: clearing the cooldown does not turn VGP back on.
        Cooldown.remaining=0;
        check(!Control.vgpEnabled(),"No auto-resume after cooldown clears");
        check(Control.vgpVisualState()==VgpController.VISUAL_PAUSED,"Clearing cooldown does not fake an active badge");

        // Only an explicit tap re-enables, once the cooldown is clear.
        Control.setVgpEnabled(true);
        check(Control.vgpEnabled(),"Manual re-enable after cooldown clears");

        // Enable is refused while a cooldown is live and the guard is armed.
        Control.setVgpEnabled(false);
        check(!Control.vgpEnabled(),"Explicit off");
        check(Control.vgpVisualState()==VgpController.VISUAL_OFF,"Explicit stop is not pause");
        Cooldown.remaining=5000;
        Control.setVgpEnabled(true);
        check(!Control.vgpEnabled(),"Enable refused during live cooldown");
        check(Control.vgpVisualState()==VgpController.VISUAL_OFF,"Refusal is not an active pause");
        check(Control.vgpStatus().equals("Cooldown active; tap VGP after it clears"),"Refusal reason shown");
        check(logged("vgp-cooldown-guard","Enable refused; cooldown active"),"Refusal logged");

        // Disarming the guard clears the lingering reason; status falls back to the native text.
        Control.setVgpStatus("Ready");
        Control.setVgpStopOnCooldown(false);
        check(Control.vgpStatus().equals("Ready"),"Disarming clears guard reason");

        // Background switches VGP off with its own reason and never auto-resumes.
        Cooldown.remaining=0;
        Control.setVgpEnabled(true);
        check(Control.vgpEnabled(),"On before backgrounding");
        Control.suspendForBackground();
        android.os.Handler.drain();
        check(!Control.vgpEnabled(),"Background switches VGP off");
        check(Control.vgpVisualState()==VgpController.VISUAL_OFF,"Background visual off");
        check(Control.vgpStatus().equals("App left foreground; tap VGP to start"),"Background reason shown");

        // Returning to the foreground and turning the overlay off clears the runtime enable.
        foreground(true);
        Control.setVgpOverlay(true);
        Control.setVgpEnabled(true);
        check(Control.vgpEnabled(),"Re-enabled after returning to foreground");
        Control.setVgpOverlay(false);
        check(!Control.vgpOverlay() && !Control.vgpEnabled(),"Overlay off clears active VGP");

        // Target marker state round-trips and rejects out-of-range coordinates without clobbering.
        Control.setVgpTarget(true,0.25,0.75,true);
        check(Control.vgpTargetX()==0.25f && Control.vgpTargetY()==0.75f && Control.vgpTargetSpin(),"Marker stored");
        Control.setVgpTarget(true,2.0,0.5,false);
        check(Control.vgpTargetX()==0.25f,"Out-of-range marker leaves prior coordinates intact");

        // The actual scheduled wait, never the RPC timeout, owns the radial clock.
        VgpController.MarkerClock clock=VgpController.MarkerClock.parse("1100|1000|1800|0.25|0.75",1100);
        check(clock!=null&&Math.abs(clock.remaining(1200)-.75f)<.0001,"Real remaining fraction");
        check(clock.remaining(1400)<0&&clock.remaining(1800)<0,"Stale or expired timing not rendered");
        check(VgpController.MarkerClock.parse("1100|1000|21000|0.25|0.75",1100)==null,"RPC timeout cannot be displayed as wait");
        check(VgpController.MarkerClock.parse("1200|1000|1800|0.25|0.75",1100)==null,"Reject future sample");
        check(VgpController.MarkerClock.parse("1100|1000|1800|NaN|0.75",1100)==null,"Reject invalid target");
        check(clock.matches(.25,.75,1100)&&!clock.matches(.3,.75,1100),"Clock requires matching target coordinates");

        // A placement receipt must bind to the same baseline marker and viewport.
        VgpController.MarkerPlacement place=VgpController.MarkerPlacement.parse("1100|0|1|1.1|0.5|740|1536|1|0.5|-90|1",1100);
        check(place!=null&&place.offscreen&&place.spin&&place.angle==-90&&place.x==1,"Native right-edge placement");
        check(place.matches(false,1.1,.5,true,1150)&&!place.matches(true,1.1,.5,true,1150)&&
              !place.matches(false,1.1,.5,false,1150)&&!place.fresh(1351),"Bind geometry to current target");
        check(VgpController.MarkerPlacement.parse("1100|1|0|.2|.3|740|1536|.2|.3|90|0",1100)==null,"Visible marker cannot rotate");
        check(VgpController.MarkerPlacement.parse("1100|0|0|1.1|.5|740|1536|.5|.5|90|1",1100)==null,"Offscreen anchor must be on edge");
        check(VgpController.MarkerPlacement.parse("1100|0|0|1.1|.5|740|1536|1|.5|NaN|1",1100)==null,"Reject non-finite angle");
        check(VgpController.MarkerPlacement.parse("1100|0|0|1.1|.5|740|1536|1|.5|90|1",1099)==null,"Reject future geometry");

        // Outcome presentation is independent of notification permission and never invents success.
        check("Pokémon caught".equals(VgpController.OutcomeNotice.key("catch",true))&&
              "Pokémon not caught".equals(VgpController.OutcomeNotice.key("catch",false)),"Confirmed catch outcomes");
        check("PokéStop spun".equals(VgpController.OutcomeNotice.key("spin",true))&&
              "Spin unsuccessful".equals(VgpController.OutcomeNotice.key("spin",false)),"Confirmed spin outcomes");
        check(VgpController.OutcomeNotice.key("unknown",true)==null,"No notice for unknown action");
        VgpController.OutcomeNotice notice=new VgpController.OutcomeNotice(1,1000,"Pokémon caught",1,true);
        check(notice.fresh(1600)&&!notice.fresh(1601)&&!notice.fresh(999),"Bounded outcome lifetime");
        check(notice.kind==1&&notice.success,"Notice carries explicit action and confirmed outcome");
        VgpController.OutcomeNotice visual=VgpController.OutcomeNotice.parse("17|1000|2|1",1100);
        check(visual!=null&&visual.serial==17&&visual.sample==1000&&visual.kind==2&&visual.success,"Parse actual native result serial");
        check(visual.newerThan(16,999)&&!visual.newerThan(17,999)&&!visual.newerThan(16,1000),"Reject replay or pre-revocation receipt");
        check(VgpController.OutcomeNotice.parse("17|1000|2|1",1601)==null,"Expired native visual receipt");
        check(VgpController.OutcomeNotice.parse("17|1001|2|1",1000)==null,"Future native visual receipt");
        check(VgpController.OutcomeNotice.parse("17|1000|3|1",1100)==null&&VgpController.OutcomeNotice.parse("17|1000|2|2",1100)==null,"Malformed kind/result rejected");
        check(VgpController.OutcomeNotice.parse("0|1000|2|1",1100)==null,"No anonymous native result");
        // Exercise the actual controller bridge without changing the old
        // notification/cooldown opcode contract.
        long priorClock=android.os.SystemClock.now;
        Control.discardVgpOutcome();
        android.os.SystemClock.now=priorClock+1;
        Control.event("vgp-visual-outcome","17|"+android.os.SystemClock.now+"|1|1");
        VgpController.OutcomeNotice offered=Control.vgpOutcomeNotice();
        if(Control.vgpEnabled()&&Control.vgpOverlay()){
            check(offered!=null&&offered.serial==17,"Actual native receipt queued");
            Control.consumeVgpOutcome(17);
            Control.event("vgp-visual-outcome","17|"+android.os.SystemClock.now+"|1|1");
            check(Control.vgpOutcomeNotice()==null,"Consumed serial cannot be replayed");
        }
        Control.discardVgpOutcome();
        android.os.SystemClock.now=priorClock;

        // The option mask is a saved preference, independent of the runtime flag.
        Control.setVgpOptions(5);
        check(Control.vgpOptions()==5,"Option mask stored");

        // Exercise the actual Java permission boundary, not a source slice evaluated as JS.
        Control.configureQuickSummary(true); Control.setQuickSummaryReady(true,"Ready");
        Control.setItemReady(true,"Ready"); Control.setVgpReady(true,"Ready");
        Control.connect(); foreground(true); Control.setVgpOverlay(true); Control.setVgpEnabled(true);
        check(Control.vgpAllowed(),"Off-map foreground may run VGP");
        foreground(false); check(!Control.vgpAllowed(),"Background blocks permission"); foreground(true);
        Control.setVgpReady(false,"Unavailable"); check(!Control.vgpAllowed(),"Native readiness blocks permission");
        Control.setVgpReady(true,"Ready");
        java.lang.reflect.Field desired=Control.class.getDeclaredField("desiredEnabled"); desired.setAccessible(true);
        desired.setBoolean(null,false); check(!Control.vgpAllowed(),"Unknown location blocks permission");
        Control.observeRealLocation(Double.NaN,0);Control.observeRealLocation(91,0);Control.observeRealLocation(0,181);
        check(!Control.locationKnown(),"Invalid provider fixes cannot unlock location readiness");
        double spoofLatitude=Control.engine.latitude,spoofLongitude=Control.engine.longitude;
        Control.observeRealLocation(-3.73,-38.52);
        check(Control.locationKnown()&&Control.vgpAllowed(),"A complete provider fix enables VGP without spoofing");
        check(Control.currentLatitude()==-3.73&&Control.currentLongitude()==-38.52,"Provider coordinates stored together");
        long fixAt=android.os.SystemClock.now;
        android.os.SystemClock.now+=30_001;
        check(!Control.locationKnown()&&!Control.vgpAllowed()&&Double.isNaN(Control.currentLatitude()),"Expired fix blocks passive use");
        Control.observeRealCoordinate(true,12);
        android.os.SystemClock.now+=1001;
        Control.observeRealCoordinate(false,43);
        check(!Control.locationKnown(),"Coordinates from different sampling windows cannot be paired");
        Control.observeRealCoordinate(true,11);
        check(Control.currentLatitude()==11 && Control.currentLongitude()==43,"Recent components form a fix");
        android.os.SystemClock.now=fixAt;Control.observeRealLocation(-3.73,-38.52);
        Control.observeRealLocation(4,Double.NaN);
        check(Control.currentLatitude()==-3.73&&Control.currentLongitude()==-38.52,"Invalid pair leaves both real coordinates unchanged");
        desired.setBoolean(null,true);Control.observeRealLocation(4,5);desired.setBoolean(null,false);
        check(Control.currentLatitude()==-3.73&&Control.currentLongitude()==-38.52,"Provider fix cannot overwrite real location while spoofing is enabled");
        check(Control.engine.latitude==spoofLatitude&&Control.engine.longitude==spoofLongitude,
            "Observing real fixes never changes the saved spoofed position");
        desired.setBoolean(null,true);
        Control.setVgpStopOnCooldown(true); Cooldown.remaining=5000;
        check(!Control.vgpAllowed() && !Control.vgpEnabled(),"Cooldown revokes permission and active state");

        System.out.println("PASS: real Control VGP enable, cooldown refusal/trip, no auto-resume, background off, overlay off, marker bounds");
    }
}
