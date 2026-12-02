package dev.pgs;

import android.app.Activity;
import android.content.Context;
import android.view.View;

/** Optional cartographic background; the existing map owns all gestures, points and actions. */
interface MapBackdrop {
    static boolean previewAllowed(Context context){
        return context!=null&&"dev.pgs.vector.preview".equals(context.getPackageName());
    }
    /** No MapLibre dependency or reflection attempt in either official packaging path. */
    static MapBackdrop open(Activity owner,Runnable changed){
        if(!previewAllowed(owner))return null;
        try{
            Class<?> type=Class.forName("dev.pgs.VectorMapBackdrop",true,owner.getClassLoader());
            return (MapBackdrop)type.getConstructor(Activity.class,Runnable.class).newInstance(owner,changed);
        }catch(ReflectiveOperationException|RuntimeException|LinkageError|OutOfMemoryError unavailable){return null;}
    }
    View view();
    void start();
    void viewport(double centerX,double centerY,double worldPixels,int width,int height);
    boolean ready();
    String status();
    void retry();
    void close();
}
