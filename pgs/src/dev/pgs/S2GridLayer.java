package dev.pgs;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** One bounded worker, latest viewport only. No source, game or network calls. */
final class S2GridLayer {
    private final View view;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(1),r->new Thread(r,"pgs-s2-grid"),new ThreadPoolExecutor.DiscardOldestPolicy());
    private int mask,previousMask=-1,width,height;
    private double cx=Double.NaN,cy=Double.NaN,world=Double.NaN;
    private long generation;
    private boolean closed;
    private Future<?> running;
    private S2GridGeometry.Result coarse,fine;
    private final Runnable submit=this::start;
    S2GridLayer(View view){this.view=view;paint.setStyle(Paint.Style.STROKE);}
    void set(int level,boolean on){
        int bit=level==14?1:level==17?2:0;
        mask=on?mask|bit:mask&~bit;
    }
    void update(double x,double y,double pixels,int w,int h){
        if(closed)return;
        if(previousMask==mask&&cx==x&&cy==y&&world==pixels&&width==w&&height==h)return;
        previousMask=mask;cx=x;cy=y;world=pixels;width=w;height=h;
        generation++; main.removeCallbacks(submit);
        if(running!=null){running.cancel(true);running=null;worker.purge();}
        coarse=fine=null;view.invalidate();
        if(mask!=0&&w>0&&h>0)main.postDelayed(submit,90);
    }
    private void start(){
        if(closed||mask==0)return;
        final long token=generation; final int enabled=mask,w=width,h=height; final double x=cx,y=cy,pixels=world;
        running=worker.submit(()->{
            S2GridGeometry.Result a=(enabled&1)!=0?S2GridGeometry.render(14,x,y,pixels,w,h):null;
            if(Thread.currentThread().isInterrupted())return;
            S2GridGeometry.Result b=(enabled&2)!=0?S2GridGeometry.render(17,x,y,pixels,w,h):null;
            if(Thread.currentThread().isInterrupted())return;
            main.post(()->{if(!closed&&generation==token){coarse=a;fine=b;view.invalidate();}});
        });
    }
    void draw(Canvas canvas){
        if(closed)return;
        float density=view.getResources().getDisplayMetrics().density;
        // Fine level first so the coarse boundary stays distinguishable where they coincide.
        if(fine!=null&&fine.lines.length>0){paint.setColor(0xc0ea580c);paint.setStrokeWidth(Math.max(1,density));canvas.drawLines(fine.lines,paint);}
        if(coarse!=null&&coarse.lines.length>0){paint.setColor(0xe02563eb);paint.setStrokeWidth(Math.max(2,2*density));canvas.drawLines(coarse.lines,paint);}
    }
    void close(){
        if(closed)return;closed=true;generation++;main.removeCallbacks(submit);
        if(running!=null)running.cancel(true);worker.shutdownNow();coarse=fine=null;
    }
}
