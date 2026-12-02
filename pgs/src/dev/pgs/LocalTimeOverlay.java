package dev.pgs;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.widget.TextView;
import java.util.Locale;

/** Small local clock driven by Pad's existing lifecycle/tick, with no background timer. */
final class LocalTimeOverlay extends TextView {
    private final LocalTimeClock clock = new LocalTimeClock();
    private long lastRefresh;
    private boolean closed;
    private int lastStyle=-1,lastBackground=-1;
    private boolean lastDark;

    LocalTimeOverlay(Activity activity) {
        super(activity);
        setTextSize(13); setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        setGravity(Gravity.CENTER); setSingleLine(true);
        setEllipsize(android.text.TextUtils.TruncateAt.END);
        int padding = SettingsUi.dp(activity, 10);
        setPadding(padding, 0, padding, 0);
        setMinWidth(SettingsUi.dp(activity, 100));
        setVisibility(GONE);
        applyTheme();
    }

    void applyTheme() {
        int style=Control.localTimeStyle(),background=Control.localTimeBackground();boolean dark=Control.darkTheme();
        lastStyle=style;lastBackground=background;lastDark=dark;
        int ink,fill;
        switch(style){
            case 1:ink=0xfff8fafc;fill=0xff141b25;break;
            case 2:ink=0xff17212b;fill=0xfff1f5f8;break;
            case 3:ink=0xff45e1ba;fill=0xff141b25;break;
            default:ink=SettingsUi.ink();fill=dark?0xff141b25:0xfff1f5f8;
        }
        setBackground(background==2?null:SettingsUi.rounded(getContext(),background==1?fill:(fill&0x00ffffff)|0xcc000000,10));
        setTextColor(ink);
        setShadowLayer(background==2?2f:0f,0,0,style==2||style==0&&!dark?0xffffffff:0xff000000);
    }

    void refresh(boolean allowed) {
        boolean visible = !closed && allowed && Control.localTimeOverlay() && Control.desiredEnabled();
        boolean showing = getVisibility() == VISIBLE;
        if (visible != showing) setVisibility(visible ? VISIBLE : GONE);
        if (!visible || !isShown() || getWindowVisibility() != VISIBLE) return;
        long elapsed = SystemClock.elapsedRealtime();
        if (showing && elapsed - lastRefresh < 1000) return;
        lastRefresh = elapsed;
        if(lastStyle!=Control.localTimeStyle()||lastBackground!=Control.localTimeBackground()||lastDark!=Control.darkTheme())applyTheme();
        int maxWidth=Math.max(SettingsUi.dp(getContext(),100),getResources().getDisplayMetrics().widthPixels*3/4);
        if(getMaxWidth()!=maxWidth)setMaxWidth(maxWidth);
        boolean known=Control.locationKnown()&&Control.engine.enabled;
        double lat=known?Control.currentLatitude():Double.NaN,lon=known?Control.currentLongitude():Double.NaN;
        long now=System.currentTimeMillis();int details=Control.localTimeDetails();
        boolean pt="pt-BR".equals(I18n.language());
        Locale language=pt?Locale.forLanguageTag("pt-BR"):Locale.getDefault();
        String label=clock.label(lat,lon,now,LocalTimeClock.hours24(Control.localTimeFormat(),DateFormat.is24HourFormat(getContext())),language);
        if((details&1)!=0){
            String offset=LocalTimeClock.utcOffsetAt(lat,lon,now);
            label+=" · "+(offset==null?"UTC —":offset);
        }
        if((details&2)!=0){
            String city=Hotspots.referenceCity(lat,lon);
            label+=" · "+(city==null?(pt?"Cidade não identificada":"City unknown"):(pt?"Próx. ":"Near ")+city);
        }
        if (!label.contentEquals(getText())) {
            setText(label);
            setContentDescription(I18n.format("Local time at spoofed location: %1$s. Drag to move.", String.valueOf((Object)(label))));
        }
    }

    void close() { closed = true; setVisibility(GONE); }
}
