package dev.pgs;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/** An in-activity panel: no root or system-overlay permission needed. */
public final class Pad {
    final Activity activity;
    private final FrameLayout parent;
    // Every on-screen overlay lives in this full-screen layer so "Hide overlay" can hide them all at once;
    // the three-finger watcher brings them back.
    private final FrameLayout overlays;
    private View unhideWatcher;
    private boolean overlaysHidden;
    private AlertDialog hideOverlaysDialog;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Stick stick;
    // The full-screen settings body (switches, captions, sections) owns its own construction/refresh.
    private final SettingsPanel settings;
    private View launcher;
    private VgpToggle vgpToggle;
    private VgpBadge vgpBadge;
    private int appliedUiScale,appliedJoystickRadius=-1;
    private int appliedWindowWidth,appliedWindowHeight;
    private final Rect appliedWindowBounds=new Rect();
    private LinearLayout joystickOverlay;
    private BerryOverlay encounterBerry;
    private Button cooldownTimer;
    // Small draggable overlay showing the local wall-clock time at the spoofed coordinates (not device time).
    private LocalTimeOverlay localTime;
    private TextView vgpActivity, buddyEmotionStatus, catchChance;
    private OverlayDrag catchChanceDrag;
    private OverlayDrag buddyEmotionDrag;
    private GymFeedOverlay gymFeedOverlay;
    private ShundoOverlay shundoOverlay;
    // Shiny Scanner: the latest shiny found, shown on the map until it expires or is tapped away; drag to move it.
    private TextView shinyBadge,shinyMark;private OverlayDrag shinyDrag;private AlertDialog shinyPopup;
    // Encounter counter badge (optional): this account's encounters in the last 24 hours; drag to move it.
    private TextView encounterBadge;private OverlayDrag encounterDrag;
    // Shundo Sniper's black screen: above the game, below PGS's overlays. Its hint fades after a few s.
    private FrameLayout blackScreen;private TextView blackHint;private boolean blackShown;
    private ProximityPocketMode proximityPocket;
    private TextView gymAutomationStatus;
    private TextView automationStatus;
    private OverlayDrag automationDrag;
    private OverlayDrag gymFeedDrag, shundoDrag;
    private VgpMarker vgpMarker;
    private MapCatchBadge mapCatchBadge;
    // Draggable, position-persisting handles for the cooldown and VGP overlays.
    private OverlayDrag cooldownDrag, vgpDrag;
    private OverlayDrag localTimeDrag;
    private QuickMenu quickMenu;
    // Draggable, position-persisting Keep All / transfer-rules overlay button.
    private TransferToggle transferToggle;
    private OverlayDrag transferDrag;
    private GameRoutesOverlay gameRoutesOverlay;
    private OverlayDrag gameRoutesDrag;
    private TextView stickBanner;
    private final Runnable hideStickBanner = () -> { if (stickBanner != null) stickBanner.setVisibility(View.GONE); };

    private void showStickBanner(String message) {
        if (stickBanner == null || closed) return;
        handler.removeCallbacks(hideStickBanner);
        stickBanner.setText(message);
        stickBanner.setVisibility(View.VISIBLE);
        handler.postDelayed(hideStickBanner, 1800);
    }

    private int dp(float x){return SettingsUi.dp(activity,x);}
    private int ink(){return SettingsUi.ink();}
    private int muted(){return SettingsUi.muted();}
    private int surface(){return SettingsUi.surface();}
    private int accent(){return SettingsUi.accent();}
    private GradientDrawable rounded(int color,int radius){return SettingsUi.rounded(activity,color,radius);}
    private void styleTree(View view){SettingsUi.styleTree(activity,view);}
    private Context dialogContext(){return SettingsUi.dialogContext(activity);}
    private TextView text(String label,int size,int color){return SettingsUi.text(activity,label,size,color);}
    private Button button(String label){return SettingsUi.button(activity,label);}

    /** Re-theme the overlays Pad owns, then the settings body. Invoked on dark/light toggle. */
    private void applyTheme(){
        settings.applyTheme();
        if(launcher!=null)launcher.invalidate();
        if(joystickOverlay!=null){joystickOverlay.setBackground(null);stick.setAlpha(1f);styleTree(joystickOverlay);joystickOverlay.getChildAt(0).invalidate();stick.invalidate();}
        if(encounterBerry!=null)encounterBerry.invalidate();
        if(cooldownTimer!=null)cooldownTimer.setBackground(SettingsUi.pillBackground(activity));
        if(localTime!=null)localTime.applyTheme();
        // Status pill colours depend only on the theme; refresh() must not reallocate them every tick.
        for(TextView pill:new TextView[]{gymAutomationStatus,buddyEmotionStatus,automationStatus,catchChance,vgpActivity,encounterBadge,shinyBadge}){
            if(pill!=null){pill.setBackground(SettingsUi.pillBackground(activity));pill.setTextColor(ink());}
        }
        if(transferToggle!=null)transferToggle.invalidate();
        if(gameRoutesOverlay!=null)gameRoutesOverlay.invalidate();
        if(quickMenu!=null)quickMenu.applyTheme();
    }
    private void draggable(View handle,View target,boolean clickable){
        handle.setOnTouchListener(new View.OnTouchListener(){float downX,downY,originX,originY;boolean moved;
            public boolean onTouch(View v,MotionEvent e){int a=e.getActionMasked();if(a==MotionEvent.ACTION_DOWN){downX=e.getRawX();downY=e.getRawY();originX=target.getX();originY=target.getY();moved=false;return true;}
                if(a==MotionEvent.ACTION_MOVE){float dx=e.getRawX()-downX,dy=e.getRawY()-downY;if(Math.hypot(dx,dy)>dp(6))moved=true;if(moved){Rect safe=UiViewport.bounds(parent);target.setX(UiViewportPolicy.clamp(originX+dx,safe.left,safe.right,OverlayDrag.visualWidth(target)));target.setY(UiViewportPolicy.clamp(originY+dy,safe.top,safe.bottom,OverlayDrag.visualHeight(target)));}return true;}
                if(a==MotionEvent.ACTION_UP){if(!moved&&clickable)v.performClick();return true;}return true;}
        });
    }
    private final class PgsIcon extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF dst = new RectF(), shadow = new RectF();
        private final ColorFilter shadowTint = new PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN);
        private final Bitmap shield;
        PgsIcon(Context context) {
            super(context);
            setContentDescription(I18n.t("Open PGS settings. Drag to reposition."));
            setFocusable(true);
            setClickable(true);
            Bitmap decoded = null;
            try (java.io.InputStream input = PgAssets.open(context, "pgs/branding/pgs-shield.webp")) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 4;
                decoded = BitmapFactory.decodeStream(input, null, options);
            } catch (java.io.IOException ignored) { /* Safe PGS text fallback for older assets. */ }
            shield = decoded;
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float scale = Math.min(getWidth(), getHeight()) / 48f;
            if (scale <= 0) return;
            canvas.save();
            canvas.scale(scale, scale);
            paint.setStyle(Paint.Style.FILL);
            if (shield != null && shield.getWidth() > 0 && shield.getHeight() > 0) {
                float ratio = Math.min(42f / shield.getWidth(), 42f / shield.getHeight());
                float width = shield.getWidth() * ratio, height = shield.getHeight() * ratio;
                dst.set(24-width/2, 24-height/2, 24+width/2, 24+height/2);
                shadow.set(dst);
                shadow.offset(1.5f, 1.5f);
                paint.setColorFilter(shadowTint);
                paint.setAlpha(180);
                canvas.drawBitmap(shield, null, shadow, paint);
                paint.setColorFilter(null);
                paint.setAlpha(255);
                canvas.drawBitmap(shield, null, dst, paint);
            } else {
                paint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(18f);
                paint.setColor(Color.WHITE);
                paint.setShadowLayer(1.5f, 1.2f, 1.2f, Color.BLACK);
                canvas.drawText("PGS", 24, 30, paint);
                paint.clearShadowLayer();
            }
            // Keep the existing draggable control and status dot, without a solid background.
            paint.setColor(Control.desiredEnabled() ? accent() : SettingsUi.faint());
            canvas.drawCircle(40, 40, 3.3f, paint);
            canvas.restore();
        }
    }

    private long lastTick = SystemClock.elapsedRealtime(), lastLog, lastPositionCheck;
    private String lastPosition = "";
    private boolean closed, lastEnabled, launcherSpoofing;
    private AlertDialog stopRouteDialog;
    public Pad(Activity host) {
        I18nAndroid.init(host.getApplication());
        activity = host;
        parent = (FrameLayout)host.getWindow().getDecorView();
        // Build the settings body first (not yet attached); it calls back through the narrow host
        // interface for the few overlay/joystick/engine actions Pad still owns.
        settings = new SettingsPanel(host, new SettingsPanel.Host(){
            public void refresh(){ Pad.this.refresh(); }
            public void applyTheme(){ Pad.this.applyTheme(); }
            public void releaseJoystick(boolean preserveWalk){ stick.release(preserveWalk); }
            public void setJoystickVisible(boolean visible){ stick.release(true); Control.setJoystickVisible(visible); refreshJoystickVisibility(); }
            public void openMap(){ openWorldMap(); }
            public void editLocation(){ edit(); }
        });

        stick = new Stick(host);
        joystickOverlay = new LinearLayout(host); joystickOverlay.setOrientation(LinearLayout.VERTICAL);
        joystickOverlay.setClipChildren(false); joystickOverlay.setClipToPadding(false);
        View grip = new View(host) {
            private final Paint gripPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                float cy = getHeight() / 2f;
                float diameter = Math.max(0f, getWidth() - 2f*dp(12));
                float left = dp(9), width = diameter * .29f, thickness = diameter * .035f;
                gripPaint.setColor(Color.WHITE);
                canvas.drawRect(left, cy-2f*thickness, left+width, cy-thickness, gripPaint);
                canvas.drawRect(left, cy, left+width, cy+thickness, gripPaint);
            }
        };
        grip.setContentDescription(I18n.t("Drag to reposition"));
        joystickOverlay.addView(grip, new LinearLayout.LayoutParams(-1, dp(40)));
        joystickOverlay.addView(stick, new LinearLayout.LayoutParams(dp(100), dp(100))); draggable(grip, joystickOverlay, false);

        // The settings panel is a full-screen modal; it consumes taps so the game behind it stays inert.
        parent.addView(settings.view(), new FrameLayout.LayoutParams(-1, -1));
        overlays=new FrameLayout(host);overlays.setClipChildren(false);parent.addView(overlays,new FrameLayout.LayoutParams(-1,-1));
        blackScreen=new FrameLayout(host);blackScreen.setBackgroundColor(Color.BLACK);blackScreen.setVisibility(View.GONE);
        blackHint=text(I18n.t("Black screen saves battery while Shundo Sniper runs.\nTap anywhere to show the game."),13,Color.rgb(140,140,140));blackHint.setGravity(Gravity.CENTER);
        blackScreen.addView(blackHint,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER));
        blackScreen.setOnClickListener(v->{ShundoSniper.setDark(false);refresh();});
        parent.addView(blackScreen,parent.indexOfChild(overlays),new FrameLayout.LayoutParams(-1,-1));

        FrameLayout.LayoutParams joyLayout=new FrameLayout.LayoutParams(dp(100),-2,Gravity.LEFT|Gravity.BOTTOM);joyLayout.leftMargin=dp(16);joyLayout.bottomMargin=dp(96);overlays.addView(joystickOverlay,joyLayout);

        // Compact catching-berry overlay; the popup chooses owned berries and Off.
        encounterBerry=new BerryOverlay(activity,this::refresh);
        FrameLayout.LayoutParams berryLayout=new FrameLayout.LayoutParams(dp(90),dp(50),Gravity.RIGHT|Gravity.CENTER_VERTICAL);berryLayout.rightMargin=dp(10);overlays.addView(encounterBerry,berryLayout);encounterBerry.setVisibility(View.GONE);

        cooldownTimer=button(I18n.t("History  --:--"));cooldownTimer.setTextSize(13);cooldownTimer.setTypeface(SettingsUi.mono());cooldownTimer.setTextColor(accent());FrameLayout.LayoutParams timerLayout=new FrameLayout.LayoutParams(dp(168),dp(44),Gravity.TOP|Gravity.RIGHT);timerLayout.topMargin=dp(44);timerLayout.rightMargin=dp(12);overlays.addView(cooldownTimer,timerLayout);cooldownTimer.setOnClickListener(v->Cooldown.show(activity));cooldownDrag=OverlayDrag.attach(overlays,cooldownTimer,"cooldown");

        // Small local-time overlay: the wall-clock time at the spoofed coordinates, formatted offline by the view.
        localTime=new LocalTimeOverlay(host);FrameLayout.LayoutParams localTimeLayout=new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,dp(32),Gravity.TOP|Gravity.RIGHT);localTimeLayout.rightMargin=dp(12);localTimeLayout.topMargin=dp(94);overlays.addView(localTime,localTimeLayout);localTime.setVisibility(View.GONE);localTimeDrag=OverlayDrag.attach(overlays,localTime,"local-time");

        // Window attachment: the panel pads itself inside the system bars/IME as insets arrive.
        View panelView=settings.view();
        panelView.setOnApplyWindowInsetsListener((view,insets) -> {settings.applyInsets(insets);return insets;});
        panelView.requestApplyInsets();

        vgpToggle=new VgpToggle(host);FrameLayout.LayoutParams vgpButtonLayout=new FrameLayout.LayoutParams(dp(54),dp(54),Gravity.TOP|Gravity.LEFT);vgpButtonLayout.leftMargin=dp(12);vgpButtonLayout.topMargin=dp(156);overlays.addView(vgpToggle,vgpButtonLayout);vgpToggle.setVisibility(View.GONE);vgpToggle.setOnClickListener(v->{Control.setVgpEnabled(!Control.vgpEnabled());refresh();});
        vgpActivity=text(I18n.t("VGP"),12,ink());vgpActivity.setPadding(dp(10),dp(6),dp(10),dp(6));vgpActivity.setMaxLines(2);vgpActivity.setEllipsize(android.text.TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams vgpLayout=new FrameLayout.LayoutParams(dp(220),-2,Gravity.TOP|Gravity.LEFT);vgpLayout.leftMargin=dp(12);vgpLayout.topMargin=dp(216);overlays.addView(vgpActivity,vgpLayout);vgpActivity.setVisibility(View.GONE);
        buddyEmotionStatus=text(I18n.t("EP: waiting"),12,ink());buddyEmotionStatus.setPadding(dp(10),dp(6),dp(10),dp(6));buddyEmotionStatus.setMaxLines(3);
        FrameLayout.LayoutParams buddyEpLayout=new FrameLayout.LayoutParams(dp(240),-2,Gravity.TOP|Gravity.LEFT);buddyEpLayout.leftMargin=dp(12);buddyEpLayout.topMargin=dp(265);overlays.addView(buddyEmotionStatus,buddyEpLayout);buddyEmotionStatus.setVisibility(View.GONE);
        buddyEmotionStatus.setOnClickListener(v->BuddyEmotionSettings.show(activity));buddyEmotionDrag=OverlayDrag.attach(overlays,buddyEmotionStatus,"buddy-emotion");
        gymFeedOverlay=new GymFeedOverlay(activity);FrameLayout.LayoutParams gymFeedLayout=new FrameLayout.LayoutParams(dp(54),dp(54),Gravity.TOP|Gravity.LEFT);gymFeedLayout.leftMargin=dp(12);gymFeedLayout.topMargin=dp(375);overlays.addView(gymFeedOverlay,gymFeedLayout);
        gymAutomationStatus=text(I18n.t("Off"),11,ink());gymAutomationStatus.setPadding(dp(6),dp(3),dp(6),dp(3));gymAutomationStatus.setMaxLines(1);gymAutomationStatus.setMaxWidth(dp(165));gymAutomationStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        overlays.addView(gymAutomationStatus,new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT));
        gymFeedDrag=OverlayDrag.attach(overlays,gymFeedOverlay,gymAutomationStatus,"gym-feed");
        automationStatus=text("",11,ink());automationStatus.setPadding(dp(8),dp(5),dp(8),dp(5));automationStatus.setMaxLines(3);
        FrameLayout.LayoutParams automationLayout=new FrameLayout.LayoutParams(dp(220),-2,Gravity.TOP|Gravity.LEFT);automationLayout.leftMargin=dp(12);automationLayout.topMargin=dp(440);
        overlays.addView(automationStatus,automationLayout);automationStatus.setVisibility(View.GONE);
        automationStatus.setOnClickListener(v->AutomationPanel.showRunning(activity));automationDrag=OverlayDrag.attach(overlays,automationStatus,"automation");
        // Catch chance for the open encounter, under the game's nameplate; drag to move it.
        catchChance=text("",12,ink());catchChance.setPadding(dp(10),dp(6),dp(10),dp(6));catchChance.setMaxLines(2);catchChance.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams catchLayout=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);catchLayout.topMargin=dp(400);
        overlays.addView(catchChance,catchLayout);catchChance.setVisibility(View.GONE);catchChanceDrag=OverlayDrag.attach(overlays,catchChance,"catch-chance");
        // The toggle is the drag handle; the status pill follows it as one coherent unit. Tap still flips VGP.
        vgpDrag=OverlayDrag.attach(overlays,vgpToggle,vgpActivity,"vgp");
        vgpBadge=new VgpBadge(host);overlays.addView(vgpBadge,new FrameLayout.LayoutParams(-1,-1));vgpBadge.setVisibility(View.GONE);
        mapCatchBadge=new MapCatchBadge(host);FrameLayout.LayoutParams mapCatchLayout=new FrameLayout.LayoutParams(dp(54),dp(54),Gravity.TOP|Gravity.LEFT);mapCatchLayout.leftMargin=dp(72);mapCatchLayout.topMargin=dp(100);overlays.addView(mapCatchBadge,mapCatchLayout);mapCatchBadge.setVisibility(View.GONE);
        vgpMarker=new VgpMarker(host);overlays.addView(vgpMarker,new FrameLayout.LayoutParams(dp(38),dp(46)));vgpMarker.setVisibility(View.GONE);
        // Compact Keep All / transfer-rules overlay; tap toggles Keep All, drag repositions (persists transfer.fx/fy).
        // Shundo Sniper card: status, counts and Start/Stop; drag to move it.
        shundoOverlay=new ShundoOverlay(activity);FrameLayout.LayoutParams shundoLayout=new FrameLayout.LayoutParams(dp(290),-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);shundoLayout.topMargin=dp(96);
        overlays.addView(shundoOverlay,shundoLayout);shundoOverlay.setVisibility(View.GONE);shundoDrag=OverlayDrag.attach(overlays,shundoOverlay,"shundo");
        EncounterCounter.prepare(activity);SessionStats.prepare(activity);encounterBadge=text("",12,ink());encounterBadge.setPadding(dp(10),dp(6),dp(10),dp(6));encounterBadge.setSingleLine(true);encounterBadge.setBackground(rounded(surface(),10));
        FrameLayout.LayoutParams encounterLayout=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT);encounterLayout.rightMargin=dp(12);encounterLayout.topMargin=dp(186);
        overlays.addView(encounterBadge,encounterLayout);encounterBadge.setVisibility(View.GONE);encounterDrag=OverlayDrag.attach(overlays,encounterBadge,"encounters");
        shinyMark=text("✨",19,Color.WHITE);shinyMark.setGravity(Gravity.CENTER);shinyMark.setShadowLayer(dp(4),0,0,Color.BLACK);shinyMark.setClickable(false);shinyMark.setFocusable(false);
        shinyMark.setContentDescription(I18n.t("Shiny Pokémon here"));overlays.addView(shinyMark,new FrameLayout.LayoutParams(dp(32),dp(32)));shinyMark.setVisibility(View.GONE);
        ShinyScanner.prepare(activity);shinyBadge=text("",13,ink());shinyBadge.setPadding(dp(12),dp(8),dp(12),dp(8));shinyBadge.setMaxLines(2);shinyBadge.setBackground(rounded(surface(),10));
        FrameLayout.LayoutParams shinyLayout=new FrameLayout.LayoutParams(dp(250),-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);shinyLayout.topMargin=dp(150);
        overlays.addView(shinyBadge,shinyLayout);shinyBadge.setVisibility(View.GONE);shinyBadge.setOnClickListener(v->{ShinyScanner.showFound();refresh();});shinyDrag=OverlayDrag.attach(overlays,shinyBadge,"shiny");
        transferToggle=new TransferToggle(host);FrameLayout.LayoutParams transferLayout=new FrameLayout.LayoutParams(dp(54),dp(54),Gravity.TOP|Gravity.LEFT);transferLayout.leftMargin=dp(12);transferLayout.topMargin=dp(300);overlays.addView(transferToggle,transferLayout);transferToggle.setOnClickListener(v->{Control.setTransferKeepAll(!Control.transferKeepAll());refresh();});
        transferDrag=OverlayDrag.attach(overlays,transferToggle,"transfer");transferToggle.setVisibility(View.GONE);
        gameRoutesOverlay=new GameRoutesOverlay(activity);
        FrameLayout.LayoutParams routesLayout=new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.RIGHT);
        routesLayout.rightMargin=dp(14);routesLayout.topMargin=dp(100);overlays.addView(gameRoutesOverlay,routesLayout);
        gameRoutesOverlay.setVisibility(View.GONE);gameRoutesDrag=OverlayDrag.attach(overlays,gameRoutesOverlay,"game-routes");
        launcher=new PgsIcon(host);FrameLayout.LayoutParams iconLayout=new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.LEFT);iconLayout.leftMargin=dp(12);iconLayout.topMargin=dp(100);overlays.addView(launcher,iconLayout);
        launcher.setContentDescription(I18n.t("Open PGS quick menu. Drag to reposition."));
        stickBanner=text("",24,Color.WHITE);stickBanner.setTypeface(Typeface.DEFAULT_BOLD);stickBanner.setGravity(Gravity.CENTER);stickBanner.setShadowLayer(dp(6),0,dp(2),0xe6000000);stickBanner.setClickable(false);stickBanner.setFocusable(false);stickBanner.setPadding(dp(12),dp(4),dp(12),dp(4));
        FrameLayout.LayoutParams stickBannerLayout=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);stickBannerLayout.topMargin=dp(64);overlays.addView(stickBanner,stickBannerLayout);stickBanner.setVisibility(View.GONE);
        // The PGS launcher now toggles the compact quick menu; Settings there opens this panel full screen.
        quickMenu=new QuickMenu(host,parent,launcher,new QuickMenu.Listener(){
            public void onMap(){openWorldMap();}
            public double onCycleWalkSpeed(){double s=Control.cycleWalkSpeed();refresh();return s;}
            public void onAutoWalk(){stick.release(true);AutoWalkDialog.show(activity);}
            public void onGameRoutes(){stick.release(true);GameRoutesDialog.show(activity);}
            public void onFeeds(){stick.release(true);FeedChooser.show(activity);}
            public void onFavorites(){stick.release(true);QuickLocationDialogs.showFavorites(activity,Pad.this::quickTeleport,Pad.this::quickWalk);}
            public void onTeleport(){stick.release(true);QuickLocationDialogs.showTeleport(activity,Pad.this::quickTeleport,Pad.this::quickWalk);}
            public void onHotspots(){stick.release(true);HotspotsDialog.showQuick(activity,Pad.this::quickTeleport,Pad.this::quickWalk);}
            public void onAccounts(){stick.release(true);AccountsDialog.show(activity);}
            public void onGifts(){stick.release(true);GiftBatchDialog.show(activity);}
            public void onSettings(){openSettings();}
            public void onHideOverlays(){confirmHideOverlays();}
        });
        launcher.setOnClickListener(v->{if(quickMenu!=null)quickMenu.toggle();refreshJoystickVisibility();});draggable(launcher,launcher,true);

        // Overlay status reads as telemetry: one monospace size, no per-tick font work.
        for(TextView pill:new TextView[]{vgpActivity,buddyEmotionStatus,gymAutomationStatus,automationStatus,catchChance,encounterBadge}){
            if(pill==null)continue;
            pill.setTextSize(11);pill.setTypeface(SettingsUi.mono());
        }
        settings.hide();refreshJoystickVisibility();applyTheme();
        unhideWatcher=new ThreeFingerWatcher(host);parent.addView(unhideWatcher,new FrameLayout.LayoutParams(-1,-1));
        proximityPocket=new ProximityPocketMode(host,parent);
        refresh();parent.post(this::applyMapScale); handler.post(tick);
    }
    /** Decode a bundled map-icon once; returns null (never throws, never hits the network) if unavailable. */
    private Bitmap decodeMapIcon(String name){
        return PgsAssetManager.mapIcon(activity,name);
    }
    private final class VgpToggle extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint art=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final RectF dst=new RectF();
        // Exact supplied PokeMiners Plus icons, decoded once with alpha intact; a null falls back to the vector glyph.
        private final Bitmap connected=decodeMapIcon("vgp-connected.png"),disconnected=decodeMapIcon("vgp-disconnected.png");
        private PgsAssetManager.ExplorerLayout nativeLayout;
        VgpToggle(Context context){super(context);setFocusable(true);setClickable(true);}
        // Move into the measured native slot only after its presentation-only
        // suppression has been acknowledged by the live Unity owner.
        void refreshNativeLayout(){
            if(getVisibility()!=View.VISIBLE)nativeLayout=null;
            if(vgpDrag==null||getWidth()<1||getHeight()<1){PgsAssetManager.explorerHandoff(null);return;}
            if(vgpDrag.isDragging()&&!vgpDrag.isPinned()){PgsAssetManager.explorerHandoff(null);return;}
            PgsAssetManager.ExplorerLayout v=getVisibility()==View.VISIBLE?PgsAssetManager.explorerMapLayout(parent.getWidth(),parent.getHeight()):null;
            if(v!=null&&(PgsAssetManager.explorerMapDevice()==null||PgsAssetManager.explorerMapBackground(Control.vgpVisualState()==VgpController.VISUAL_ON)==null))v=null;
            Rect safe=UiViewport.bounds(parent);
            if(v!=null&&(v.boxWidth()>safe.width()||v.boxHeight()>safe.height()))v=null;
            nativeLayout=v;
            float oldScale=UiViewportPolicy.fit(Control.uiScalePercent()/100f,getWidth(),getHeight(),safe.width(),safe.height());
            float sx=v!=null?v.boxWidth()/getWidth():oldScale,sy=v!=null?v.boxHeight()/getHeight():oldScale;
            if(sx>0&&sy>0&&(Math.abs(getScaleX()-sx)>.0001f||Math.abs(getScaleY()-sy)>.0001f)){
                setPivotX(0);setPivotY(0);setScaleX(sx);setScaleY(sy);vgpDrag.refreshBounds();
            }
            // Match a full-window Unity viewport. Do not infer an inset offset.
            int[] origin=new int[2];overlays.getLocationOnScreen(origin);
            boolean candidate=v!=null&&getVisibility()==View.VISIBLE&&Control.vgpEnabled()&&
                overlays.getWidth()==v.width&&overlays.getHeight()==v.height&&origin[0]==0&&origin[1]==0&&
                v.left>=safe.left&&v.top>=safe.top&&v.right<=safe.right&&v.bottom<=safe.bottom&&
                Math.abs(OverlayDrag.visualWidth(this)-v.boxWidth())<=1&&Math.abs(OverlayDrag.visualHeight(this)-v.boxHeight())<=1;
            boolean pulse=candidate&&vgpDrag.isPinned()&&Control.vgpVisualState()==VgpController.VISUAL_ON;
            boolean owned=PgsAssetManager.explorerHandoff(candidate?v:null,pulse);
            if(candidate&&owned)vgpDrag.pin(v.left,v.top);else vgpDrag.unpin();
        }
        protected void onDraw(Canvas canvas){super.onDraw(canvas);boolean on=Control.vgpEnabled();canvas.save();canvas.scale(getWidth()/54f,getHeight()/54f);
            // Native-first: both palette variants have independent session-scoped keys.
            // Select by VGP state, never the official device's gameplay state.
            Bitmap original=PgsAssetManager.explorerMapDevice();
            boolean active=Control.vgpVisualState()==VgpController.VISUAL_ON;
            Bitmap background=PgsAssetManager.explorerMapBackground(active);
            // Prefetch the other exact native palette only while this HUD is visible.
            // The shared bounded mailbox deduplicates pending requests.
            if(getVisibility()==View.VISIBLE)PgsAssetManager.explorerMapBackground(!active);
            boolean nativeBackground=original!=null&&background!=null&&background.getWidth()>0&&background.getHeight()>0;
            PgsAssetManager.ExplorerLayout v=nativeLayout;
            if(nativeBackground&&v!=null&&v.fresh(parent.getWidth(),parent.getHeight(),System.nanoTime())){
                dst.set(0,0,54,54);canvas.drawBitmap(background,null,dst,art);
                float sx=54f/v.boxWidth(),sy=54f/v.boxHeight();
                dst.set((v.iconLeft-v.left)*sx,(v.iconTop-v.top)*sy,(v.iconRight-v.left)*sx,(v.iconBottom-v.top)*sy);
                canvas.drawBitmap(original,null,dst,art);
                // The independent, non-interactive badge layer draws only a
                // matching native snapshot; the existing status pill remains.
                canvas.restore();return;
            }
            if(nativeBackground){
                float ratio=Math.min(52f/background.getWidth(),52f/background.getHeight());
                float w=background.getWidth()*ratio,h=background.getHeight()*ratio;
                dst.set(27-w/2f,27-h/2f,27+w/2f,27+h/2f);canvas.drawBitmap(background,null,dst,art);
            }else{
                paint.setStyle(Paint.Style.FILL);paint.setColor(surface());canvas.drawRoundRect(1,1,53,53,13,13,paint);
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.2f);paint.setColor(on?accent():SettingsUi.border());canvas.drawRoundRect(1,1,53,53,13,13,paint);
            }
            // If native layout is unavailable retain the previous geometry and text.
            Bitmap icon=original!=null?original:(on?connected:disconnected);
            if(icon!=null&&icon.getWidth()>0&&icon.getHeight()>0){float box=30f,ratio=Math.min(box/icon.getWidth(),box/icon.getHeight()),w=icon.getWidth()*ratio,h=icon.getHeight()*ratio;dst.set(27-w/2f,20-h/2f,27+w/2f,20+h/2f);canvas.drawBitmap(icon,null,dst,art);}
            else{paint.setColor(on?SettingsUi.success():SettingsUi.faint());canvas.drawCircle(27,19,12,paint);paint.setColor(surface());paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2.5f);canvas.drawArc(19,11,35,27,-55,290,false,paint);canvas.drawLine(27,7,27,19,paint);}
            paint.setStyle(Paint.Style.FILL);paint.setColor(on?accent():SettingsUi.faint());paint.setTextSize(9.5f);paint.setTypeface(SettingsUi.mono());paint.setTextAlign(Paint.Align.CENTER);
            String label=on?I18n.t("ON"):I18n.t("OFF");float labelWidth=paint.measureText(label);
            if(labelWidth>44)paint.setTextSize(9.5f*44/labelWidth);
            canvas.drawText(label,27,49,paint);
            canvas.restore();}
    }
    /** A native badge can extend beyond the button; never clip it or capture a tap. */
    private final class VgpBadge extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final RectF dst=new RectF();
        VgpBadge(Context c){
            super(c);setClickable(false);setFocusable(false);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            setElevation(dp(9));
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            if(vgpToggle==null||vgpToggle.getVisibility()!=View.VISIBLE||vgpDrag==null||vgpDrag.isDragging())return;
            PgsAssetManager.ExplorerLayout v=vgpToggle.nativeLayout;
            int w=parent.getWidth(),h=parent.getHeight();
            if(v==null||!v.fresh(w,h,System.nanoTime())||getWidth()!=w||getHeight()!=h)return;
            int state=Control.vgpVisualState();
            if(PgsAssetManager.explorerMapDevice()==null||PgsAssetManager.explorerMapBackground(state==VgpController.VISUAL_ON)==null)return;
            PgsAssetManager.ExplorerBadge badge=PgsAssetManager.explorerMapBadge(state,w,h);
            if(badge==null)return;
            float x=vgpToggle.getX(),y=vgpToggle.getY(),bw=vgpToggle.getWidth()*vgpToggle.getScaleX(),bh=vgpToggle.getHeight()*vgpToggle.getScaleY();
            if(bw<=0||bh<=0)return;
            dst.set(x+bw*badge.left,y+bh*badge.top,x+bw*badge.right,y+bh*badge.bottom);
            Rect safe=UiViewport.bounds(parent);
            if(dst.left<safe.left||dst.top<safe.top||dst.right>safe.right||dst.bottom>safe.bottom)return;
            canvas.drawBitmap(badge.image,null,dst,paint);
        }
    }
    private final class VgpMarker extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint art=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final RectF dst=new RectF();
        private PgsAssetManager.ExplorerTargetArt nativeArt;
        VgpMarker(Context context){super(context);setClickable(false);setFocusable(false);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        boolean place(boolean preferNative,boolean legacyVisible){
            int w=parent.getWidth(),h=parent.getHeight();
            if(getWidth()<1||getHeight()<1)return false;
            VgpController.MarkerPlacement p=preferNative?Control.vgpTargetPlacement():null;
            if(!legacyVisible&&p==null){nativeArt=null;return false;}
            nativeArt=preferNative?PgsAssetManager.explorerTargetArt(w,h):null;
            Rect safe=UiViewport.bounds(parent);
            if(nativeArt!=null&&(nativeArt.width>safe.width()||nativeArt.height>safe.height()))nativeArt=null;
            int[] origin=new int[2];overlays.getLocationOnScreen(origin);
            boolean exact=nativeArt!=null&&nativeArt.hasAnchor&&p!=null&&p.width==w&&p.height==h&&
                (!p.offscreen||nativeArt.canRotate)&&overlays.getWidth()==w&&overlays.getHeight()==h&&origin[0]==0&&origin[1]==0;
            if(exact){
                // Keep the original clamped anchor, measured native size and
                // true rotation pivot. Do not move an indicator over system insets.
                float ax=p.x*w,ay=p.y*h;
                exact=ax>=safe.left&&ax<=safe.right&&ay>=safe.top&&ay<=safe.bottom;
                if(exact){
                    float px=nativeArt.anchorX*getWidth(),py=nativeArt.anchorY*getHeight();
                    setPivotX(px);setPivotY(py);
                    setScaleX(nativeArt.width/getWidth());setScaleY(nativeArt.height/getHeight());
                    setRotation(p.angle);setX(ax-px);setY(ay-py);invalidate();return true;
                }
            }
            if(!legacyVisible){nativeArt=null;return false;}
            // Existing marker and projection remain the fallback, including
            // map-tap catches with VGP disabled.
            float scale=UiViewportPolicy.fit(Control.uiScalePercent()/100f,getWidth(),getHeight(),safe.width(),safe.height());
            setRotation(0);setPivotX(0);setPivotY(0);
            setScaleX(nativeArt!=null?nativeArt.width/getWidth():scale);
            setScaleY(nativeArt!=null?nativeArt.height/getHeight():scale);
            setX(Control.vgpTargetX()*w-getWidth()*getScaleX()/2f);
            setY(Control.vgpTargetY()*h-dp(36)-getHeight()*getScaleY());
            invalidate();return true;
        }
        private void drawLayer(Canvas canvas,PgsAssetManager.ExplorerTargetArt.Layer l){
            dst.set(l.l*getWidth(),l.t*getHeight(),l.r*getWidth(),l.b*getHeight());
            canvas.drawBitmap(l.image,null,dst,art);
        }
        private final Path timerClip=new Path();
        private final RectF timerOval=new RectF();
        private void drawNativeTimer(Canvas canvas,PgsAssetManager.ExplorerTargetArt source){
            float fraction=Control.vgpTargetRemaining();
            if(source.radial==null||!Float.isFinite(fraction)||fraction<=0)return;
            // Clip the original square Radial360 sprite in measured pixel space,
            // not in the non-square base View's coordinate system.
            PgsAssetManager.ExplorerTargetArt.Layer l=source.radial;
            canvas.save();canvas.scale(getWidth()/source.width,getHeight()/source.height);
            dst.set(l.l*source.width,l.t*source.height,l.r*source.width,l.b*source.height);
            if(fraction<1){
                float x=dst.centerX(),y=dst.centerY(),r=(float)Math.hypot(dst.width()/2f,dst.height()/2f)+1;
                timerOval.set(x-r,y-r,x+r,y+r);
                timerClip.reset();timerClip.moveTo(x,y);timerClip.arcTo(timerOval,source.startAngle(),source.sweepAngle(fraction),false);timerClip.close();
                canvas.clipPath(timerClip);
            }
            canvas.drawBitmap(l.image,null,dst,art);canvas.restore();
        }
        protected void onDraw(Canvas canvas){super.onDraw(canvas);
            if(nativeArt!=null&&nativeArt.matches(parent.getWidth(),parent.getHeight())&&Control.vgpEnabled()){
                drawLayer(canvas,nativeArt.backdrop);drawNativeTimer(canvas,nativeArt);drawLayer(canvas,nativeArt.center);return;
            }
            canvas.save();canvas.scale(getWidth()/38f,getHeight()/46f);
            paint.setStyle(Paint.Style.FILL);paint.setColor(surface());canvas.drawCircle(19,18,17,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.2f);paint.setColor(SettingsUi.border());canvas.drawCircle(19,18,16.4f,paint);
            paint.setStyle(Paint.Style.FILL);paint.setColor(Control.vgpTargetSpin()?accent():SettingsUi.danger());canvas.drawCircle(19,18,14,paint);
            paint.setColor(Color.WHITE);
            if(Control.vgpTargetSpin()){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3);canvas.drawCircle(19,18,8,paint);canvas.drawLine(19,5,19,10,paint);canvas.drawLine(19,26,19,31,paint);canvas.drawLine(6,18,11,18,paint);canvas.drawLine(27,18,32,18,paint);}
            else{paint.setStrokeWidth(3);canvas.drawLine(5,18,33,18,paint);canvas.drawCircle(19,18,5,paint);paint.setColor(SettingsUi.ink());canvas.drawCircle(19,18,2.5f,paint);}
            paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);Path arrow=new Path();arrow.moveTo(13,36);arrow.lineTo(25,36);arrow.lineTo(19,44);arrow.close();canvas.drawPath(arrow,paint);canvas.restore();
        }
    }
    /**
     * Compact overlay for the transfer policy with three clearly distinct states: KEEP (Keep All on,
     * manual catches are kept), XFER (Keep All off and the auto-transfer master on, so the rules run),
     * and OFF (auto-transfer master off, so nothing transfers regardless). Tap toggles Keep All only;
     * it never re-enables the master.
     */
    private final class TransferToggle extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        TransferToggle(Context c){super(c);setFocusable(true);setClickable(true);}
        protected void onDraw(Canvas canvas){super.onDraw(canvas);
            boolean keep=Control.transferKeepAll(),master=Control.autoTransferEnabled();
            int tint=keep?SettingsUi.success():(master?SettingsUi.warn():SettingsUi.faint());
            canvas.save();canvas.scale(getWidth()/54f,getHeight()/54f);
            paint.setStyle(Paint.Style.FILL);paint.setColor(surface());canvas.drawRoundRect(1,1,53,53,13,13,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.2f);paint.setColor(SettingsUi.border());canvas.drawRoundRect(1,1,53,53,13,13,paint);
            // Shield outline frames the state glyph.
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2.4f);paint.setColor(tint);paint.setStrokeCap(Paint.Cap.ROUND);
            Path shield=new Path();shield.moveTo(27,7);shield.lineTo(40,12);shield.lineTo(40,25);shield.cubicTo(40,34,34,39,27,42);shield.cubicTo(20,39,14,34,14,25);shield.lineTo(14,12);shield.close();canvas.drawPath(shield,paint);
            if(keep){canvas.drawLine(21,24,25,29,paint);canvas.drawLine(25,29,34,18,paint);} // check
            else if(master){canvas.drawLine(19,24,33,24,paint);Path a=new Path();a.moveTo(29,19);a.lineTo(35,24);a.lineTo(29,29);canvas.drawPath(a,paint);} // transfer-out arrow
            else{canvas.drawLine(21,24,33,24,paint);} // dash: master off
            paint.setStyle(Paint.Style.FILL);paint.setColor(tint);paint.setTextSize(9);paint.setTypeface(SettingsUi.mono());paint.setTextAlign(Paint.Align.CENTER);
            String label=keep?I18n.t("KEEP"):(master?I18n.t("XFER"):I18n.t("OFF"));float labelWidth=paint.measureText(label);
            if(labelWidth>44)paint.setTextSize(9f*44/labelWidth);
            canvas.drawText(label,27,51,paint);
            canvas.restore();}
    }
    private String transferToggleDescription(){
        boolean keep=Control.transferKeepAll(),master=Control.autoTransferEnabled();
        String state=keep?I18n.t("Keep All on; manual catches are kept"):(master?I18n.t("Normal transfer rules apply"):I18n.t("Auto transfer is off"));
        return I18n.format("Manual encounter transfer: %1$s. Tap to %2$s. Drag to reposition.",state,keep?I18n.t("use normal transfer rules"):I18n.t("keep manual catches"));
    }

    private void applyMapScale(){
        if(launcher==null||launcher.getWidth()==0||parent.getWidth()==0)return;
        Rect safe=UiViewport.bounds(parent);
        int percent=Control.uiScalePercent(),radius=Control.joystickRadiusDp();
        if(appliedUiScale==percent&&appliedJoystickRadius==radius&&appliedWindowWidth==parent.getWidth()&&appliedWindowHeight==parent.getHeight()&&appliedWindowBounds.equals(safe))return;
        Rect previousSafe=appliedWindowBounds.isEmpty()?safe:new Rect(appliedWindowBounds);
        appliedWindowBounds.set(safe);appliedWindowWidth=parent.getWidth();appliedWindowHeight=parent.getHeight();
        appliedUiScale=percent;appliedJoystickRadius=radius;float scale=percent/100f;
        for(View view:new View[]{launcher,joystickOverlay,cooldownTimer,localTime,vgpToggle,vgpActivity,vgpMarker,mapCatchBadge,transferToggle,gameRoutesOverlay,gymFeedOverlay,gymAutomationStatus,shundoOverlay,shinyBadge,shinyMark,encounterBadge}){
            if(view==null)continue;
            float x=view.getX(),y=view.getY();
            int oldWidth=OverlayDrag.visualWidth(view),oldHeight=OverlayDrag.visualHeight(view);
            // The original 100 dp Stick has a 38 dp disc (half width minus 12 dp inset).
            // Independent scale is requested only for the joystick and still fits the safe viewport.
            float requested=view==joystickOverlay&&radius>0?radius/38f:scale;
            float fitted=UiViewportPolicy.fit(requested,view.getWidth(),view.getHeight(),safe.width(),safe.height());
            view.setPivotX(0);view.setPivotY(0);view.setScaleX(fitted);view.setScaleY(fitted);
            view.setX(UiViewportPolicy.resizePosition(x,previousSafe.left,previousSafe.right,oldWidth,safe.left,safe.right,OverlayDrag.visualWidth(view)));
            view.setY(UiViewportPolicy.resizePosition(y,previousSafe.top,previousSafe.bottom,oldHeight,safe.top,safe.bottom,OverlayDrag.visualHeight(view)));
        }
        if(cooldownDrag!=null)cooldownDrag.refreshBounds();if(localTimeDrag!=null)localTimeDrag.refreshBounds();if(vgpDrag!=null)vgpDrag.refreshBounds();
        if(transferDrag!=null)transferDrag.refreshBounds();
        if(gameRoutesDrag!=null)gameRoutesDrag.refreshBounds();
        if(gymFeedDrag!=null)gymFeedDrag.refreshBounds();
        if(encounterBerry!=null)encounterBerry.applyUiScale(scale);
        if(quickMenu!=null)quickMenu.applyScale(scale);
    }
    private boolean joystickAllowed(){
        return !closed&&!overlaysHidden&&!settings.isVisible()
            &&!(quickMenu!=null&&quickMenu.isShowing())&&Control.joystickOnMap();
    }
    private void refreshJoystickVisibility(){
        boolean show=joystickAllowed();
        // Release before hiding so a held drag cannot resume when the map returns.
        // Do not stop an independent route or rewrite the saved joystick preference.
        if(!show&&stick.isHeld())stick.release(true);
        int visibility=show?View.VISIBLE:View.GONE;
        if(joystickOverlay.getVisibility()!=visibility)joystickOverlay.setVisibility(visibility);
    }
    private void refresh() {
        if(proximityPocket!=null)proximityPocket.sync(!closed&&Control.proximityPocketMode()&&!settings.isVisible()
                &&!(quickMenu!=null&&quickMenu.isShowing())&&!stick.isHeld());
        refreshJoystickVisibility();
        stick.refreshSkin();
        applyMapScale();
        if(gymFeedOverlay!=null)gymFeedOverlay.refresh(!settings.isVisible()&&!(quickMenu!=null&&quickMenu.isShowing()));
        boolean black=ShundoSniper.dark()&&!settings.isVisible();
        if(blackScreen!=null&&black!=blackShown){
            blackShown=black;blackScreen.setVisibility(black?View.VISIBLE:View.GONE);
            if(black){blackHint.setVisibility(View.VISIBLE);handler.postDelayed(()->{if(blackHint!=null)blackHint.setVisibility(View.GONE);},4000);}
        }
        if(encounterBadge!=null){String count=!Control.encounterOverlay()||settings.isVisible()||(quickMenu!=null&&quickMenu.isShowing())?"":EncounterCounter.label();
            encounterBadge.setVisibility(count.isEmpty()?View.GONE:View.VISIBLE);
            if(!count.isEmpty()){setTextIfChanged(encounterBadge,count);if(encounterDrag!=null)encounterDrag.refreshBounds();}}
        if(shinyMark!=null){boolean mark=ShinyScanner.targetVisible()&&!settings.isVisible();shinyMark.setVisibility(mark?View.VISIBLE:View.GONE);
            if(mark){// The point is the top of the Pokémon; the symbol sits just above it.
            shinyMark.setX(ShinyScanner.targetX()*parent.getWidth()-dp(16));shinyMark.setY(ShinyScanner.targetY()*parent.getHeight()-dp(34));}}
        {String[] found=ShinyScanner.takePopup();if(found!=null&&!closed&&!activity.isFinishing()&&!activity.isDestroyed()){
            if(shinyPopup!=null&&shinyPopup.isShowing())shinyPopup.dismiss();
            AlertDialog.Builder popup=new AlertDialog.Builder(MapTheme.wrap(activity)).setTitle(found[0]).setMessage(found[1]);
            // A found shiny: Catch it throws for you, Dismiss lets it go, Close keeps it (the badge reopens this).
            if("found".equals(found[2]))popup.setPositiveButton(I18n.t("Catch it"),(d,w)->{ShinyScanner.requestCatch();refresh();}).setNeutralButton(I18n.t("Dismiss"),(d,w)->{ShinyScanner.dismissFound();refresh();}).setNegativeButton(I18n.t("Close"),null);
            else popup.setPositiveButton(I18n.t("OK"),null);
            shinyPopup=popup.create();
            final AlertDialog shown=shinyPopup;shown.setCanceledOnTouchOutside(false);DialogLifecycle.bind(activity,shown,null);shown.setOnShowListener(d->MapTheme.styleButtons(shown));shown.show();}}
        if(shinyBadge!=null){String found=settings.isVisible()||(quickMenu!=null&&quickMenu.isShowing())?"":ShinyScanner.foundLabel();
            shinyBadge.setVisibility(found.isEmpty()?View.GONE:View.VISIBLE);
            if(!found.isEmpty()){setTextIfChanged(shinyBadge,found);shinyBadge.setContentDescription(I18n.format("%1$s. Tap for options.",found));if(shinyDrag!=null)shinyDrag.refreshBounds();}}
        if(shundoOverlay!=null){shundoOverlay.refresh(!settings.isVisible()&&!(quickMenu!=null&&quickMenu.isShowing()));if(shundoDrag!=null)shundoDrag.refreshBounds();}
        if(gymAutomationStatus!=null){gymAutomationStatus.setVisibility(gymFeedOverlay.getVisibility());setTextIfChanged(gymAutomationStatus,GymAutomationSettings.overlayStatus());gymFeedDrag.refreshBounds();}
        // Shared native HUD evidence (not the joystick's user preference).
        final boolean mapOverlayAllowed=!closed&&!overlaysHidden&&!settings.isVisible()&&!(quickMenu!=null&&quickMenu.isShowing());
        final boolean showVgp=mapOverlayAllowed&&Control.vgpOverlayVisible();
        PgsAssetManager.setExplorerHudVisible(showVgp);
        if(vgpToggle!=null){vgpToggle.setVisibility(showVgp?View.VISIBLE:View.GONE);vgpToggle.setContentDescription(I18n.format("Virtual Go Plus %1$s. %2$s",Control.vgpEnabled()?I18n.t("on; tap to turn off"):I18n.t("off; tap to turn on"),Control.vgpStatus()));vgpToggle.refreshNativeLayout();vgpToggle.invalidate();}
        if(vgpBadge!=null){vgpBadge.setVisibility(showVgp?View.VISIBLE:View.GONE);if(showVgp)vgpBadge.invalidate();}
        // Render only confirmed recent outcomes at a currently acknowledged native slot.
        if(!showVgp||!Control.vgpEnabled())Control.discardVgpOutcome();
        else if(vgpDrag!=null&&vgpDrag.isPinned()&&!vgpDrag.isDragging()){
            VgpController.OutcomeNotice notice=Control.vgpOutcomeNotice();
            if(notice!=null&&PgsAssetManager.explorerOutcome(notice.serial,notice.sample,I18n.t(notice.key),notice.kind,notice.success))Control.consumeVgpOutcome(notice.serial);
        }

        // Pair the status line with the toggle so the cooldown shutoff reason is visible even when VGP is off.
        if(buddyEmotionStatus!=null){buddyEmotionStatus.setVisibility(BuddyEmotionSettings.overlayEnabled()&&!settings.isVisible()&&!(quickMenu!=null&&quickMenu.isShowing())?View.VISIBLE:View.GONE);setTextIfChanged(buddyEmotionStatus,BuddyEmotionSettings.status());}
        if(catchChance!=null){catchChance.setVisibility(CatchChance.visible()&&!settings.isVisible()&&!(quickMenu!=null&&quickMenu.isShowing())?View.VISIBLE:View.GONE);setTextIfChanged(catchChance,CatchChance.text());}
        if(automationStatus!=null){automationStatus.setVisibility((OneShotAutomation.overlayVisible()||EzDailies.running()||AutoRaid.running()||AutoRocket.running()||AutoMax.running()||StampRally.running())&&!settings.isVisible()&&!(quickMenu!=null&&quickMenu.isShowing())?View.VISIBLE:View.GONE);setTextIfChanged(automationStatus,EzDailies.running()?I18n.t("Dailies")+" | "+EzDailies.status():AutoRaid.running()?I18n.t("Auto-Raid")+" | "+AutoRaid.status():AutoRocket.running()?I18n.t("Auto Rocket")+" | "+AutoRocket.status():AutoMax.running()?I18n.t("Auto Max")+" | "+AutoMax.status():StampRally.running()?I18n.t("PokéStop Tour")+" | "+StampRally.status():OneShotAutomation.overlayStatus());automationDrag.refreshBounds();}
        if(vgpActivity!=null){vgpActivity.setVisibility(showVgp?View.VISIBLE:View.GONE);setTextIfChanged(vgpActivity,I18n.format("VGP  |  %1$s",Control.vgpStatus()));}
        if(mapCatchBadge!=null)mapCatchBadge.refresh(!settings.isVisible()&&!(quickMenu!=null&&quickMenu.isShowing())&&!Control.catchScreenVisible());
        if(vgpMarker!=null){
            boolean hud=mapOverlayAllowed&&Control.mapHudVisible();
            boolean show=hud&&vgpMarker.place(showVgp&&Control.vgpAllowed(),Control.vgpTargetVisible());
            vgpMarker.setVisibility(show?View.VISIBLE:View.GONE);
            if(!show){vgpMarker.nativeArt=null;vgpMarker.setRotation(0);}
        }
        if(transferToggle!=null){transferToggle.setVisibility(Control.transferOverlayVisible()&&!settings.isVisible()&&!(quickMenu!=null&&quickMenu.isShowing())?View.VISIBLE:View.GONE);transferToggle.setContentDescription(transferToggleDescription());transferToggle.invalidate();}

        String routeReward=Control.takeGameRoutesRewardNotice();
        if(!routeReward.isEmpty()&&!overlaysHidden)Toast.makeText(activity,routeReward,Toast.LENGTH_LONG).show();
        if(gameRoutesOverlay!=null)gameRoutesOverlay.refresh(!settings.isVisible()&&!(quickMenu!=null&&quickMenu.isShowing()));
        if(cooldownTimer!=null){
            boolean visible=Control.cooldownOverlay();
            cooldownTimer.setVisibility(visible?View.VISIBLE:View.GONE);
            if(visible){
                Cooldown.Display display=Cooldown.display();
                setTextIfChanged(cooldownTimer,"☰  "+display.label);
                if(!display.description.contentEquals(String.valueOf(cooldownTimer.getContentDescription())))cooldownTimer.setContentDescription(display.description);
                int cooldownColor=CooldownState.displayColor(display.remaining,Control.cooldownWaitColor(),Control.darkTheme());
                if(cooldownTimer.getCurrentTextColor()!=cooldownColor)cooldownTimer.setTextColor(cooldownColor);
            }
        }
        // The view combines this Pad-side gate with Control.localTimeOverlay()/desiredEnabled() and its own throttle;
        // a false gate (settings open, quick menu up, or overlays hidden) stops its clock work entirely.
        if(localTime!=null){localTime.refresh(!overlaysHidden&&!settings.isVisible()&&!(quickMenu!=null&&quickMenu.isShowing()));if(localTimeDrag!=null&&localTime.getVisibility()==View.VISIBLE)localTimeDrag.refreshBounds();}
        if (lastEnabled != Control.engine.enabled) { lastEnabled = Control.engine.enabled; stick.invalidate(); }
        // The launcher's status dot shows whether spoofing is on; redraw it only when that changes.
        if (launcher != null && launcherSpoofing != Control.desiredEnabled()) { launcherSpoofing = Control.desiredEnabled(); launcher.invalidate(); }
        if(encounterBerry!=null)encounterBerry.refresh();
        if(quickMenu!=null)quickMenu.onRefresh();
        // The hidden panel is GONE; openSettings() refreshes it immediately after show().
        if(activity.hasWindowFocus())Updater.check(activity);
        if(settings.isVisible())settings.refresh();
    }
    // The toggles' drawn state; they are redrawn only when it changes, not on every 100 ms tick.
    private int vgpToggleLook=-1,transferToggleLook=-1;
    private static void setDescriptionIfChanged(View view,CharSequence value){
        if(!android.text.TextUtils.equals(view.getContentDescription(),value))view.setContentDescription(value);
    }
    /** TextView.setText requests a layout pass even for identical text; this tick runs every 100 ms. */
    private static void setTextIfChanged(TextView view,CharSequence value){
        if(!android.text.TextUtils.equals(view.getText(),value))view.setText(value);
    }
    private final Runnable tick = new Runnable() {
        public void run() {
            if (closed) return;
            Control.checkLease();
            long now = SystemClock.elapsedRealtime();
            refreshJoystickVisibility();
            stick.applyMotion(now);
            boolean wasWalking = Control.engine.walking;
            MotionEngine.RouteProgress before=Control.engine.routeProgress();
            Control.stepMotion((now-lastTick)/1000.0,stick.isHeld()); lastTick = now;
            Control.tickGameRoutes();
            MotionEngine.RouteProgress after=Control.engine.routeProgress();
            if (before.total>1 && after.total==before.total && after.visited>before.visited)
                Control.event("route-progress", "visited=" + after.visited + "/" + after.total);
            if (wasWalking && !Control.engine.walking && Control.engine.enabled) {
                Control.event(before.total>1 ? "route-completed" : "walk-arrived", String.format(Locale.US,"lat=%.7f lon=%.7f; holding destination",Control.engine.latitude,Control.engine.longitude));
                Control.saveState();
            }
            Control.checkpoint(now);
            refresh();
            if (now-lastPositionCheck >= 5000 && Control.engine.enabled) {
                lastPositionCheck = now;
                // Sample movement every five seconds, stationary once a minute; preserve room for failure evidence.
                String where = String.format(Locale.US, "lat=%.7f lon=%.7f speed=%.3f walking=%s idleWalking=%s", Control.engine.latitude, Control.engine.longitude, Control.engine.metersPerSecond(), Control.engine.walking, Control.engine.idleWalkingActive());
                if (!where.equals(lastPosition) || now-lastLog >= 60000) {
                    lastLog = now; lastPosition = where;
                    Control.event("position", where + String.format(Locale.US, " reads=%d/%d", Control.latitudeReads, Control.longitudeReads));
                }
            }
            handler.postDelayed(this, 100);
        }
    };
    private EditText input(String value, String hint) {
        EditText e = new EditText(dialogContext()); e.setSingleLine(true); e.setHint(hint); e.setText(value);
        e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED); return e;
    }
    private void edit() {
        if (Control.engine.walking) Control.event("walk-cancelled", "Coordinates editor opened");
        stick.release(); refresh();
        LinearLayout form = new LinearLayout(activity); form.setOrientation(LinearLayout.VERTICAL); form.setPadding(dp(24),dp(8),dp(24),dp(8));
        EditText lat = input(Double.toString(Control.engine.latitude), I18n.t("Latitude (-90 to 90)"));
        EditText lon = input(Double.toString(Control.engine.longitude), I18n.t("Longitude (-180 to 180)"));
        EditText speed = input(Double.toString(Control.engine.speedKmh), I18n.t("Speed (0.5–30 km/h)"));
        for (EditText field : new EditText[]{lat, lon, speed}) form.addView(field);
        AlertDialog dialog = new AlertDialog.Builder(dialogContext()).setTitle(I18n.t("Coordinates & speed")).setView(form).setNegativeButton(I18n.t("Cancel"),null).setPositiveButton(I18n.t("Apply"),null).create();
        final AlertDialog[] confirmation = {null};
        DialogLifecycle.bind(activity,dialog,()->{if(confirmation[0]!=null)confirmation[0].dismiss();});
        dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> {
            try {
                // Validate all fields before committing any state.
                MotionEngine check = new MotionEngine(); check.position(Double.parseDouble(lat.getText().toString().trim()), Double.parseDouble(lon.getText().toString().trim())); check.speed(Double.parseDouble(speed.getText().toString().trim()));
                confirmation[0]=TeleportDialog.confirm(activity,check.latitude,check.longitude,(latitude,longitude)->{
                    if(!quickTeleport(latitude,longitude))return false;
                    Control.engine.speed(check.speedKmh); Control.saveState();
                    Control.event("coordinates-set", latitude + "," + longitude + " speed=" + check.speedKmh);
                    refresh(); dialog.dismiss(); return true;
                });
            } catch (IllegalArgumentException error) { speed.setError(I18n.t("Enter valid coordinates and speed (0.5–30).")); }
        })); dialog.show();styleTree(form);
    }
    /** "Hide overlay": confirm first, naming the three-finger tap that shows the overlays again. */
    void confirmHideOverlays() {
        if(closed||overlaysHidden||activity.isFinishing()||activity.isDestroyed()||hideOverlaysDialog!=null)return;
        AlertDialog dialog=new AlertDialog.Builder(dialogContext())
            .setTitle(I18n.t("Hide overlay?"))
            .setMessage(I18n.t("All PGS buttons, status bars, messages and in-game IV text will be hidden so the game looks stock. To show them again, tap the screen with three fingers at once."))
            .setNegativeButton(I18n.t("Cancel"),null)
            .setPositiveButton(I18n.t("Hide"),(d,w)->setOverlaysHidden(true)).create();
        hideOverlaysDialog=dialog;
        DialogLifecycle.bind(activity,dialog,()->{if(hideOverlaysDialog==dialog)hideOverlaysDialog=null;});
        dialog.setOnShowListener(d->MapTheme.styleButtons(dialog));
        dialog.show();
    }
    private void setOverlaysHidden(boolean hidden){
        if(closed||overlaysHidden==hidden)return;
        overlaysHidden=hidden;Control.setOverlaysHidden(hidden);
        if(hidden){stick.release(true);if(quickMenu!=null&&quickMenu.isShowing())quickMenu.hide();}
        overlays.setVisibility(hidden?View.GONE:View.VISIBLE);
        Control.event("overlays",hidden?"hidden":"shown");
        if(!hidden){Toast.makeText(activity,I18n.t("PGS overlay shown"),Toast.LENGTH_SHORT).show();refresh();}
    }
    /**
     * Sees every finger that touches down anywhere on screen and never takes the touch, so the game
     * and the overlays behave as before. The decor view splits multi-finger touches, so each finger
     * arrives here as its own down event. While the overlay is hidden, three fingers landing within
     * 250 ms at least 24dp apart show it again; one finger tapping the same spot quickly does not.
     */
    private final class ThreeFingerWatcher extends View {
        private final long[] times=new long[3];
        private final float[] xs=new float[3],ys=new float[3];
        private int next;
        ThreeFingerWatcher(Context context){super(context);setClickable(false);setFocusable(false);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override public boolean dispatchTouchEvent(MotionEvent e){
            int action=e.getActionMasked();
            if(!overlaysHidden||(action!=MotionEvent.ACTION_DOWN&&action!=MotionEvent.ACTION_POINTER_DOWN))return false;
            if(e.getPointerCount()>=3){unhide();return false;}
            int index=e.getActionIndex();
            times[next]=e.getEventTime();xs[next]=e.getX(index);ys[next]=e.getY(index);next=(next+1)%3;
            long newest=e.getEventTime();float apart=dp(24);
            boolean together=true;
            for(int i=0;i<3&&together;i++){
                together=times[i]!=0&&newest-times[i]<=250;
                for(int j=i+1;j<3&&together;j++)together=Math.hypot(xs[i]-xs[j],ys[i]-ys[j])>=apart;
            }
            if(together)unhide();
            return false;
        }
        private void unhide(){java.util.Arrays.fill(times,0);post(()->setOverlaysHidden(false));}
    }
    /** A ground tap must never silently replace a planned route. */
    void confirmStopRoute() {
        if(closed||activity.isFinishing()||activity.isDestroyed()||stopRouteDialog!=null)return;
        final long token=Control.engine.activeRouteToken();if(token==0)return;
        AlertDialog dialog=new AlertDialog.Builder(dialogContext())
            .setTitle(I18n.t("Stop route?"))
            .setMessage(I18n.t("A route or Autowalk is running. Do you want to stop it?"))
            .setNegativeButton(I18n.t("Keep walking"),null)
            .setPositiveButton(I18n.t("Stop route"),(d,w)->{
                if(!closed&&Control.engine.stopRoute(token)){
                    Control.saveState();Control.event("route-stopped","Confirmed after map tap");refresh();
                }
            }).create();
        stopRouteDialog=dialog;
        DialogLifecycle.bind(activity,dialog,()->{if(stopRouteDialog==dialog)stopRouteDialog=null;});
        dialog.setOnShowListener(d->MapTheme.styleButtons(dialog));
        dialog.show();
    }

    /** Shared World map handler for both the settings list and the quick menu Map row. */
    private void openWorldMap() {
        if(quickMenu!=null)quickMenu.hide();
        stick.release(true);
        Control.event("map-open", "Browsing does not apply a destination; current walk=" + Control.engine.walking);
        WorldMapDialog.show(activity, Control.engine.latitude, Control.engine.longitude, (lat, lon) -> {
            if (!Control.canEnable()) { Toast.makeText(activity,I18n.t("Location adapter is not ready"),Toast.LENGTH_SHORT).show(); return false; }
            try {
                stick.release(); Control.teleport(lat, lon);
                Control.event("map-teleport", String.format(Locale.US,"lat=%.7f lon=%.7f",lat,lon));
                refresh(); return true;
            } catch (IllegalArgumentException error) { Toast.makeText(activity,I18n.t("Select valid coordinates"),Toast.LENGTH_SHORT).show(); return false; }
        }, (lat, lon) -> {
            if (!Control.canEnable()) { Toast.makeText(activity,I18n.t("Location adapter is not ready"),Toast.LENGTH_SHORT).show(); return false; }
            try {
                stick.release(); Control.walkTo(lat, lon);
                Control.event("walk-started", String.format(Locale.US,"targetLat=%.7f targetLon=%.7f speedKmh=%.2f",lat,lon,Control.engine.speedKmh));
                if (!Control.engine.walking) Control.event("walk-arrived", "Already at selected destination");
                refresh(); return true;
            } catch (IllegalArgumentException error) { Toast.makeText(activity,I18n.t("Select valid coordinates"),Toast.LENGTH_SHORT).show(); return false; }
        }, (waypoints, loop) -> {
            if (!Control.canEnable()) { Toast.makeText(activity,I18n.t("Location adapter is not ready"),Toast.LENGTH_SHORT).show(); return false; }
            try {
                stick.release(true); Control.walkRoute(waypoints, loop);
                MotionEngine.RouteProgress progress=Control.engine.routeProgress();
                Control.event("route-started", String.format(Locale.US,"stops=%d visited=%d remainingMeters=%.2f speedKmh=%.2f loop=%s",progress.total,progress.visited,progress.remainingMeters,Control.engine.speedKmh,loop));
                refresh(); return true;
            } catch (IllegalArgumentException error) { Toast.makeText(activity,I18n.t(error.getMessage()),Toast.LENGTH_SHORT).show(); return false; }
        });
    }
    /** Opens the existing settings panel full screen; the game runtime is left untouched. */
    private void openSettings() {
        if(quickMenu!=null)quickMenu.hide();
        stick.release(true);
        settings.show(); settings.applyInsets(parent.getRootWindowInsets());
        Control.event("settings-open", "Full-screen panel; runtime unaffected");
        refresh();
    }
    /** Shared quick teleport for the Favorites and Teleport modals; validates readiness. */
    private boolean quickTeleport(double latitude, double longitude) {
        if (!Control.canEnable()) { Toast.makeText(activity,I18n.t("Location adapter is not ready"),Toast.LENGTH_SHORT).show(); return false; }
        try {
            stick.release(); Control.teleport(latitude, longitude);
            Control.event("quick-teleport", String.format(Locale.US,"lat=%.7f lon=%.7f",latitude,longitude));
            refresh(); return true;
        } catch (IllegalArgumentException error) { Toast.makeText(activity,I18n.t("Enter valid coordinates"),Toast.LENGTH_SHORT).show(); return false; }
    }
    void confirmMapTeleport(double latitude,double longitude,int mode,int epoch) {
        TeleportDialog.confirm(activity,latitude,longitude,(lat,lon)->{
            if(closed||!Control.mapTapAllowed()||mode!=Control.mapTapMode()||epoch!=Control.mapTapEpoch()||Control.engine.activeRouteToken()!=0) {
                Toast.makeText(activity,I18n.t("Map-tap settings changed; tap the map again."),Toast.LENGTH_SHORT).show();return true;
            }
            if(!quickTeleport(lat,lon))return false;
            Control.event("map-tap-applied",String.format(Locale.US,"mode=%d lat=%.7f lon=%.7f",mode,lat,lon));return true;
        });
    }
    private boolean quickWalk(double latitude,double longitude) {
        if(!Control.canEnable()){Toast.makeText(activity,I18n.t("Location adapter is not ready"),Toast.LENGTH_SHORT).show();return false;}
        try {
            stick.release();Control.walkTo(latitude,longitude);
            Control.event("quick-walk",String.format(Locale.US,"lat=%.7f lon=%.7f",latitude,longitude));
            refresh();return true;
        } catch(IllegalArgumentException error){Toast.makeText(activity,I18n.t("Select valid coordinates"),Toast.LENGTH_SHORT).show();return false;}
    }
    public void close() {
        if (closed) return;
        if(proximityPocket!=null){proximityPocket.close();proximityPocket=null;}
        closed = true;PgsAssetManager.setExplorerHudVisible(false);if(stopRouteDialog!=null)stopRouteDialog.dismiss(); stick.release(false); Control.suspendForBackground(); handler.removeCallbacks(tick);
        if(quickMenu!=null){quickMenu.destroy();quickMenu=null;}
        if(cooldownDrag!=null){cooldownDrag.detach();cooldownDrag=null;}if(vgpDrag!=null){vgpDrag.detach();vgpDrag=null;}if(transferDrag!=null){transferDrag.detach();transferDrag=null;}if(gameRoutesDrag!=null){gameRoutesDrag.detach();gameRoutesDrag=null;}
        if(localTimeDrag!=null){localTimeDrag.detach();localTimeDrag=null;}if(localTime!=null){localTime.close();overlays.removeView(localTime);localTime=null;}
        if(buddyEmotionDrag!=null){buddyEmotionDrag.detach();buddyEmotionDrag=null;}
        if(buddyEmotionStatus!=null)overlays.removeView(buddyEmotionStatus);
        if(automationStatus!=null){overlays.removeView(automationStatus);automationStatus=null;}
        if(catchChanceDrag!=null){catchChanceDrag.detach();catchChanceDrag=null;}if(catchChance!=null){overlays.removeView(catchChance);catchChance=null;}
        if(gymFeedDrag!=null){gymFeedDrag.detach();gymFeedDrag=null;}
        handler.removeCallbacks(hideStickBanner);if(stickBanner!=null){overlays.removeView(stickBanner);stickBanner=null;}
        SessionStats.flush();if(encounterDrag!=null){encounterDrag.detach();encounterDrag=null;}if(encounterBadge!=null){overlays.removeView(encounterBadge);encounterBadge=null;}
        if(shinyPopup!=null){shinyPopup.dismiss();shinyPopup=null;}if(shinyMark!=null){overlays.removeView(shinyMark);shinyMark=null;}
        if(shinyDrag!=null){shinyDrag.detach();shinyDrag=null;}if(shinyBadge!=null){overlays.removeView(shinyBadge);shinyBadge=null;}
        if(shundoDrag!=null){shundoDrag.detach();shundoDrag=null;}if(shundoOverlay!=null){shundoOverlay.close();overlays.removeView(shundoOverlay);shundoOverlay=null;}
        if(gymAutomationStatus!=null){overlays.removeView(gymAutomationStatus);gymAutomationStatus=null;}
        if(gymFeedOverlay!=null){gymFeedOverlay.close();overlays.removeView(gymFeedOverlay);gymFeedOverlay=null;}
        settings.close();if(hideOverlaysDialog!=null)hideOverlaysDialog.dismiss();
        parent.removeView(settings.view());overlays.removeView(launcher);overlays.removeView(joystickOverlay);if(encounterBerry!=null){encounterBerry.close();overlays.removeView(encounterBerry);}if(cooldownTimer!=null)overlays.removeView(cooldownTimer);if(vgpToggle!=null)overlays.removeView(vgpToggle);if(vgpBadge!=null){overlays.removeView(vgpBadge);vgpBadge=null;}if(vgpActivity!=null)overlays.removeView(vgpActivity);if(vgpMarker!=null)overlays.removeView(vgpMarker);if(mapCatchBadge!=null){overlays.removeView(mapCatchBadge);mapCatchBadge=null;}if(transferToggle!=null)overlays.removeView(transferToggle);if(gameRoutesOverlay!=null){gameRoutesOverlay.close();overlays.removeView(gameRoutesOverlay);}
        parent.removeView(overlays);if(unhideWatcher!=null)parent.removeView(unhideWatcher);
        if(blackScreen!=null){blackScreen.setOnClickListener(null);parent.removeView(blackScreen);blackScreen=null;blackHint=null;}
        ShundoSniper.setDark(false);  // leaving the game ends the black screen; it is not brought back on return
        settings.view().setOnApplyWindowInsetsListener(null);
        Control.event("panel-closed", "Runtime suspended on activity change; desiredEnabled=" + Control.desiredEnabled() + "; movement stopped");
    }
    private final class Stick extends View {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final JoystickLock.State lockState = new JoystickLock.State();
        float x, y;
        long cameraGesture=-1;
        boolean gestureCamera;
        final Runnable centerLockRunnable = () -> {
            if (!joystickAllowed()) { release(true); return; }
            armCenterIfDue(SystemClock.uptimeMillis());
        };
        private void armCenterIfDue(long uptime) {
            if (lockState.armIfDue(uptime)) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                showStickBanner(I18n.t("Drag and release to lock direction"));
                invalidate();
            }
        }
        final Runnable unlockRunnable = () -> {
            if (lockState.onUnlockTimerFired()) {
                release(false);
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                Control.event("joystick-unlocked", "Padlock long press");
                showStickBanner(I18n.t("Joystick unlocked"));
            }
        };

        Stick(Context c) {
            super(c);
            setHapticFeedbackEnabled(true);
            baseSprite = loadJoystickSprite("ui_pic_joystick_right_pad.png");
            knobSprite = loadJoystickSprite("ui_pic_joystick_control_ball_mini.png");
            arrowSprite = loadJoystickSprite("ui_pic_joystick_arrow.png");
            updateDescription();
        }

        boolean isHeld() { return lockState.isHeld(); }

        private void updateDescription() {
            setContentDescription(lockState.isLocked ? I18n.t("Location joystick: locked, long-press lock icon to unlock") : I18n.t("Location joystick: drag to move, release to stop. Hold the centre, then drag and release to lock direction."));
        }

        void release() { release(false); }
        void release(boolean preserveWalk) {
            removeCallbacks(centerLockRunnable);
            removeCallbacks(unlockRunnable);
            lockState.release(Control.engine, preserveWalk);
            x = y = 0;
            cameraGesture = -1;
            updateDescription();
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            Control.saveState();
            invalidate();
        }

        private void finishLock() {
            removeCallbacks(centerLockRunnable);
            removeCallbacks(unlockRunnable);
            double angle = lockState.lockAngle;
            x = (float) Math.cos(angle);
            y = (float) Math.sin(angle);
            updateDescription();
            getParent().requestDisallowInterceptTouchEvent(false);
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            applyMotion(SystemClock.elapsedRealtime());
            if (!lockState.isLocked) return;
            Control.event("joystick-locked", String.format(Locale.US, "Locked at %.1f deg", Math.toDegrees(angle)));
            showStickBanner(I18n.t("Joystick locked; hold the lock icon to stop"));
            invalidate();
        }

        private float discRadius(float cx, float cy) {
            return Math.min(cx, cy) - dp(12);
        }

        void applyMotion(long now) {
            if (!lockState.isHeld()) return;
            if (!joystickAllowed() || !Control.engine.enabled || !Control.canEnable() || gestureCamera != Control.cameraRelative()) {
                release(true);
                return;
            }
            boolean wasWalking = Control.engine.walking;
            if (gestureCamera) {
                if (!Control.applyCameraInput(cameraGesture, x, -y, now)) {
                    // A lock cannot silently resume against a new camera or after its heading went stale.
                    release(true);
                    Control.event("joystick-released", "Camera unavailable or changed; a new drag is required");
                    return;
                }
            } else Control.engine.input(x, -y);
            if (wasWalking) Control.event("walk-cancelled", "Manual joystick input");
        }
        private final RectF lockShackleRect = new RectF(), lockBodyRect = new RectF();
        private void drawLockIcon(Canvas canvas, float lx, float ly, float size, int color, int holeColor, boolean locked) {
            paint.setColor(color);
            float prevWidth = paint.getStrokeWidth();
            Paint.Style prevStyle = paint.getStyle();
            Paint.Cap prevCap = paint.getStrokeCap();

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(dp(1.8f));
            float shackleW = size * 0.44f;
            float shackleH = size * 0.44f;
            float shackleTop = ly - size * 0.50f;
            float bodyTop = ly - size * 0.08f;
            RectF shackleRect = lockShackleRect;
            shackleRect.set(lx - shackleW / 2f, shackleTop, lx + shackleW / 2f, shackleTop + shackleH);
            canvas.drawArc(shackleRect, 180, 180, false, paint);
            canvas.drawLine(shackleRect.left, shackleTop + shackleH / 2f, shackleRect.left, bodyTop, paint);
            canvas.drawLine(shackleRect.right, shackleTop + shackleH / 2f, shackleRect.right, bodyTop - (locked ? 0 : size * 0.14f), paint);

            paint.setStyle(Paint.Style.FILL);
            float bodyW = size * 0.62f;
            float bodyH = size * 0.44f;
            RectF body = lockBodyRect;
            body.set(lx - bodyW / 2f, bodyTop, lx + bodyW / 2f, bodyTop + bodyH);
            canvas.drawRoundRect(body, dp(2.5f), dp(2.5f), paint);

            paint.setColor(holeColor);
            canvas.drawCircle(lx, ly + size * 0.08f, dp(1.6f), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.3f));
            canvas.drawLine(lx, ly + size * 0.08f, lx, ly + size * 0.20f, paint);

            paint.setStyle(prevStyle);
            paint.setStrokeWidth(prevWidth);
            paint.setStrokeCap(prevCap);
        }
        // Original supplied PNGs; keep a vector fallback for unreadable runtime assets.
        private final Bitmap baseSprite, knobSprite, arrowSprite;
        private Bitmap customBase;
        private long skinRevision=-1;
        private final Path skinClip=new Path();
        private final Paint spritePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF spriteBounds = new RectF();

        void refreshSkin(){
            if(closed)return;
            long revision=JoystickSkin.revision();
            if(revision==skinRevision)return;
            skinRevision=revision;
            JoystickSkin.load(getContext(),bitmap->{
                if(closed||skinRevision!=revision||JoystickSkin.revision()!=revision){
                    if(bitmap!=null)bitmap.recycle();return;
                }
                customBase=bitmap;invalidate();
            });
        }
        private void drawCustomBase(Canvas canvas,float cx,float cy,float radius){
            if(customBase==null)return;
            float scale=2f*radius/Math.max(customBase.getWidth(),customBase.getHeight());
            float halfW=customBase.getWidth()*scale/2,halfH=customBase.getHeight()*scale/2;
            spriteBounds.set(cx-halfW,cy-halfH,cx+halfW,cy+halfH);
            skinClip.reset();skinClip.addCircle(cx,cy,radius,Path.Direction.CW);
            int save=canvas.save();canvas.clipPath(skinClip);
            canvas.drawBitmap(customBase,null,spriteBounds,spritePaint);canvas.restoreToCount(save);
        }
        private Bitmap loadJoystickSprite(String name) {
            try (java.io.InputStream in = PgAssets.open(getContext(), "pgs/joystick/" + name)) {
                return BitmapFactory.decodeStream(in);
            } catch (java.io.IOException | RuntimeException ignored) { return null; }
        }
        private void drawSprite(Canvas canvas, Bitmap image, float cx, float cy, float radius) {
            spriteBounds.set(cx-radius, cy-radius, cx+radius, cy+radius);
            canvas.drawBitmap(image, null, spriteBounds, spritePaint);
        }
        // Preserve the existing gesture/lock coordinate system.
        private final Path directionChevron = new Path();
        private final RectF directionArc = new RectF();
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth()/2f, cy = getHeight()/2f, radius = discRadius(cx, cy);
            if (radius <= 0f) return;
            boolean dark = Control.darkTheme();
            boolean enabled = Control.engine.enabled;
            int base = dark ? 0xc43b3e43 : 0xc495999e;
            int rim = dark ? 0xe59ca0a5 : 0xe5e8eaed;
            int white = enabled ? 0xffffffff : 0xffd6d9dd;
            paint.setStyle(Paint.Style.FILL);
            boolean originals = (customBase != null || baseSprite != null) && knobSprite != null && arrowSprite != null;
            float magnitude = (float)Math.hypot(x, y);
            float kx = cx+x*radius*(float)JoystickLock.PADLOCK_OFFSET;
            float ky = cy+y*radius*(float)JoystickLock.PADLOCK_OFFSET;
            float knobRadius = radius * .36f;
            int knobColor = dark ? 0xff55595e : 0xff8b9095;
            if (originals) {
                // Source art is transparent. Darken the map without painting a gray disc.
                paint.setColor(0x44000000);
                canvas.drawCircle(cx, cy, radius, paint);
                spritePaint.setAlpha(enabled ? 255 : 180);
                if(customBase!=null)drawCustomBase(canvas,cx,cy,radius);
                else drawSprite(canvas, baseSprite, cx, cy, radius);
                if (magnitude > 0f && enabled) {
                    // The source arrow is left-facing in its 588px square.
                    // Rotate the complete image around its original centre, preserving the trace.
                    float angle = (float)Math.toDegrees(Math.atan2(y,x)) + 180f;
                    float arrowRadius = Math.min(Math.min(cx,cy), radius*1.23f);
                    canvas.save();
                    canvas.rotate(angle,cx,cy);
                    drawSprite(canvas,arrowSprite,cx,cy,arrowRadius);
                    canvas.restore();
                }
                if (lockState.isLocked || lockState.centerArmed) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(knobColor);
                    canvas.drawCircle(kx,ky,knobRadius,paint);
                }
                drawSprite(canvas,knobSprite,kx,ky,knobRadius);
            } else {
                paint.setColor(base);
                canvas.drawCircle(cx, cy, radius, paint);
                if(customBase!=null){spritePaint.setAlpha(enabled?255:180);drawCustomBase(canvas,cx,cy,radius);}
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(rim);
                paint.setStrokeWidth(radius * .035f);
                canvas.drawCircle(cx, cy, radius * .94f, paint);
                // Four white chevrons remain fixed while the centre follows the input.
                float tip = radius * .80f;
                float tail = radius * .63f;
                float side = radius * .105f;
                directionChevron.reset();
                directionChevron.moveTo(-side, -tail);
                directionChevron.lineTo(0f, -tip);
                directionChevron.lineTo(side, -tail);
                paint.setColor(white);
                paint.setStrokeWidth(radius * .045f);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                for (int angle=0; angle<360; angle+=90) {
                    canvas.save();
                    canvas.translate(cx, cy);
                    canvas.rotate(angle);
                    canvas.drawPath(directionChevron, paint);
                    canvas.restore();
                }

                // Direction highlight is painted only while the input is displaced.
                if (magnitude > 0f && enabled) {
                    float a = (float)Math.toDegrees(Math.atan2(y, x));
                    float arcRadius = radius * .97f;
                    directionArc.set(cx-arcRadius, cy-arcRadius, cx+arcRadius, cy+arcRadius);
                    paint.setColor(0xffff9c31);
                    paint.setStrokeWidth(radius * .085f);
                    canvas.drawArc(directionArc, a-15f, 30f, false, paint);
                }
                // Keep the knob centre identical to the lock hit target (PADLOCK_OFFSET).
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(knobColor);
                canvas.drawCircle(kx, ky, knobRadius, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(radius * .055f);
                paint.setColor(white);
                canvas.drawCircle(kx, ky, knobRadius, paint);
            }

            if (lockState.isLocked || lockState.centerArmed) {
                drawLockIcon(canvas, kx, ky, originals ? radius*.22f : radius*.27f, Color.WHITE, knobColor, lockState.isLocked);
                if (lockState.unlockHolding || lockState.centerArmed) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(0xffff9c31);
                    paint.setStrokeWidth(radius*.045f);
                    canvas.drawCircle(kx, ky, knobRadius+radius*.09f, paint);
                }
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStrokeJoin(Paint.Join.MITER);
        }

        public boolean onTouchEvent(MotionEvent e) {
            if (!joystickAllowed()) {
                if (lockState.isHeld()) release(true);
                getParent().requestDisallowInterceptTouchEvent(false);
                return false;
            }
            int action = e.getActionMasked();
            float cx = getWidth() / 2f, cy = getHeight() / 2f, radius = discRadius(cx, cy);
            if (radius <= 0) { release(true); return false; }
            if (action == MotionEvent.ACTION_DOWN) {
                float rawDownX = (e.getX() - cx) / radius;
                float rawDownY = (e.getY() - cy) / radius;
                float distDown = (float) Math.hypot(rawDownX, rawDownY);
                if (lockState.isLocked) {
                    if (!lockState.onDown(e.getPointerId(0), rawDownX, rawDownY)) return false;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    removeCallbacks(unlockRunnable);
                    postDelayed(unlockRunnable, JoystickLock.UNLOCK_HOLD_MS);
                    invalidate();
                    return true;
                }
                if (distDown > 1.12f) return false;
                getParent().requestDisallowInterceptTouchEvent(true);
                if (Control.engine.walking) {
                    Control.engine.stop();
                    Control.saveState();
                    Control.event("walk-cancelled", "Manual joystick touch");
                }
                removeCallbacks(centerLockRunnable);
                removeCallbacks(unlockRunnable);
                lockState.onDownAt(e.getPointerId(0), rawDownX, rawDownY, e.getEventTime());
                if (lockState.holdingCenter) {
                    postDelayed(centerLockRunnable, Math.max(0L, lockState.centerDeadline - SystemClock.uptimeMillis()));
                }
                gestureCamera = Control.cameraRelative();
                cameraGesture = gestureCamera ? Control.beginCameraGesture() : -1;
            }
            if (action == MotionEvent.ACTION_CANCEL) {
                getParent().requestDisallowInterceptTouchEvent(false);
                release(true);
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                int upId = e.getPointerId(e.getActionIndex());
                if (action == MotionEvent.ACTION_UP) getParent().requestDisallowInterceptTouchEvent(false);
                if (upId != lockState.pointer) return true;
                getParent().requestDisallowInterceptTouchEvent(false);
                removeCallbacks(centerLockRunnable);
                removeCallbacks(unlockRunnable);
                if (lockState.isLocked) {
                    lockState.onPointerUp(upId);
                    invalidate();
                    return true;
                }
                // A busy UI may deliver the hold deadline and final lift together.
                armCenterIfDue(e.getEventTime());
                // Android may deliver the final finger position only in the lift event.
                int upIndex = e.getActionIndex();
                float upX = (e.getX(upIndex) - cx) / radius;
                float upY = (e.getY(upIndex) - cy) / radius;
                if (lockState.onPointerUp(upId, upX, upY)) {
                    finishLock();
                } else {
                    release(false);
                    Control.event("joystick", "released");
                }
                return true;
            }
            if (lockState.pointer < 0) return true;
            int index = e.findPointerIndex(lockState.pointer);
            if (index < 0) { release(true); return true; }
            float rawX = (e.getX(index) - cx) / radius;
            float rawY = (e.getY(index) - cy) / radius;
            if (lockState.isLocked) {
                if (!lockState.onLockedMove(rawX, rawY)) {
                    removeCallbacks(unlockRunnable);
                    invalidate();
                }
                return true;
            }
            // Evaluate the hold before processing the new direction; the timer is only a visual cue.
            armCenterIfDue(e.getEventTime());
            float dist = (float) Math.hypot(rawX, rawY);
            float length = Math.max(1f, dist);
            x = rawX / length;
            y = rawY / length;
            if (dist < 0.08f) x = y = 0;

            boolean wasHoldingCenter = lockState.holdingCenter;
            lockState.onMove(dist, Math.atan2(y, x));
            // The resting knob stays centered during the hold and until a real drag begins.
            if (lockState.holdingCenter || (lockState.centerArmed && !lockState.centerDragged)) x = y = 0;
            if (wasHoldingCenter && !lockState.holdingCenter) {
                removeCallbacks(centerLockRunnable);
            }

            applyMotion(SystemClock.elapsedRealtime());
            invalidate();
            return true;
        }

        @Override
        protected void onDetachedFromWindow() {
            release(true);
            super.onDetachedFromWindow();
        }
    }
}
