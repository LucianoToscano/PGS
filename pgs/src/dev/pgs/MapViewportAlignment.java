package dev.pgs;

/** Pure Mercator-to-MapLibre scale and alignment contract. No device or game dependencies. */
final class MapViewportAlignment {
    private MapViewportAlignment(){}
    static double vectorZoom(double worldPixels,double pixelRatio){
        if(!Double.isFinite(worldPixels)||!Double.isFinite(pixelRatio)||worldPixels<=0||pixelRatio<=0)return Double.NaN;
        return Math.log(worldPixels/(512.0*pixelRatio))/Math.log(2.0);
    }
    static boolean supported(double zoom,int width,int height){
        return Double.isFinite(zoom)&&zoom>=0&&zoom<=21&&width>0&&height>0;
    }
    /** center, east and south (or north near the Mercator boundary), in map-view screen pixels. */
    static double[][] samples(double cx,double cy,double world,int width,int height){
        if(!Double.isFinite(cx)||!Double.isFinite(cy)||!Double.isFinite(world)||world<=0||width<=0||height<=0)return new double[0][];
        double step=Math.min(64,Math.min(width,height)/4.0);
        double dx=step/world,dy=cy+step/world<=1?step/world:-step/world;
        double[][] normalized={{cx,cy},{MapProjection.wrap(cx+dx),cy},{cx,MapProjection.clampY(cy+dy)}};
        double[][] result=new double[3][4];
        for(int i=0;i<3;i++){
            double x=normalized[i][0],y=normalized[i][1];
            result[i]=new double[]{MapProjection.latitude(y),MapProjection.longitude(x),width/2.0+MapProjection.deltaX(x,cx)*world,height/2.0+(y-cy)*world};
        }
        return result;
    }
    static boolean close(double expectedX,double expectedY,double actualX,double actualY){
        return Double.isFinite(actualX)&&Double.isFinite(actualY)&&Math.hypot(expectedX-actualX,expectedY-actualY)<=3.0;
    }
}
