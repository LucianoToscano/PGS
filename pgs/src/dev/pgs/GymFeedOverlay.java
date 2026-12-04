package dev.pgs;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.RectF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Typeface;
import android.view.View;
import android.widget.Toast;

/** Draggable map handle; Pad owns its OverlayDrag, visibility, scale, and lifecycle. */
public final class GymFeedOverlay extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Bitmap gymIcon;
    private Bitmap berryIcon;
    private long artRevision=-1,nextArtRefresh;

    public GymFeedOverlay(Context context){
        super(context);
        gymIcon=loadIcon(context,"gym-automation.png");berryIcon=PgsAssetManager.berry(context,701);
        setClickable(true);setFocusable(true);
        setOnClickListener(v->{
            boolean wasOn=GymAutomationSettings.running();
            boolean nowOn=GymAutomationSettings.toggleRunning();
            if(!wasOn&&!nowOn)
                Toast.makeText(getContext(),GymAutomationSettings.status(),Toast.LENGTH_SHORT).show();
            refresh(true);
        });
    }

    /** Pad calls this on each heartbeat, hiding it beneath settings and quick menu. */
    public void refresh(boolean visible){
        boolean on=GymAutomationSettings.running();
        long revision=PgsAssetManager.nativeRevision();
        long now=System.nanoTime();
        if(visible&&GymAutomationSettings.overlayEnabled()&&PgsAssetManager.refreshDue(artRevision,revision,nextArtRefresh,now)){artRevision=revision;nextArtRefresh=now+PgsAssetManager.ART_REFRESH_NS;berryIcon=PgsAssetManager.berry(getContext(),701);}
        setVisibility(visible&&GymAutomationSettings.overlayEnabled()?VISIBLE:GONE);
        setContentDescription(I18n.format("Gym Slotter and Berry Feeder %1$s. Drag to reposition. %2$s", String.valueOf((Object)((on?I18n.t("on; tap to stop"):I18n.t("off; tap to start")))), String.valueOf((Object)(GymAutomationSettings.status()))));
        invalidate();
    }

    public void close(){setOnClickListener(null);setVisibility(GONE);}

    private static Bitmap loadIcon(Context context,String name){
        return PgsAssetManager.mapIcon(context,name,"gym-automation.png".equals(name)?8:1);
    }
    private void drawIcon(Canvas canvas,Bitmap icon,float left,float top,float right,float bottom){
        if(icon==null)return;
        float scale=Math.min((right-left)/icon.getWidth(),(bottom-top)/icon.getHeight());
        float w=icon.getWidth()*scale,h=icon.getHeight()*scale;
        float x=(left+right-w)/2,y=(top+bottom-h)/2;
        canvas.drawBitmap(icon,null,new RectF(x,y,x+w,y+h),paint);
    }

    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        boolean on=GymAutomationSettings.running();
        canvas.save();canvas.scale(getWidth()/54f,getHeight()/54f);
        paint.setStyle(Paint.Style.FILL);paint.setColor(MapTheme.surface());
        canvas.drawRoundRect(1,1,53,53,14,14,paint);
        // User-supplied transparent gym symbol with the bundled Razz Berry badge.
        paint.setColorFilter(new PorterDuffColorFilter(MapTheme.ink(),PorterDuff.Mode.SRC_IN));
        drawIcon(canvas,gymIcon,6,4,39,39);
        paint.setColorFilter(null);
        paint.setColor(MapTheme.surface());canvas.drawCircle(38,30,13,paint);
        drawIcon(canvas,berryIcon,26,17,50,41);
        paint.setColor(on?Color.rgb(56,181,112):MapTheme.ink());
        paint.setTextSize(11);paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(on?I18n.t("ON"):Cooldown.remaining()>0?I18n.t("CD"):I18n.t("OFF"),27,49,paint);
        canvas.restore();
    }
}
