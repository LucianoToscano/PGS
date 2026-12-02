package dev.pgs;

public final class S2GridGeometryTest {
    private static void check(boolean x){if(!x)throw new AssertionError();}
    private static void near(double expected,double value){check(Math.abs(expected-value)<1e-9);}
    private static void visible(int level,double lat,double lon){
        double world=256.0*(1<<level);
        S2GridGeometry.Result r=S2GridGeometry.render(level,MapProjection.x(lon),MapProjection.y(lat),world,720,1024);
        check(!r.tooDense&&r.lines.length>0&&r.lines.length%4==0&&r.lines.length<=S2GridGeometry.MAX_CELLS*32);
        for(int i=0;i<r.lines.length;i+=4){
            for(int j=0;j<4;j++)check(Float.isFinite(r.lines[i+j]));
            check(Math.abs(r.lines[i]-r.lines[i+2])<world/2);
            check(Math.max(r.lines[i],r.lines[i+2])>=0&&Math.min(r.lines[i],r.lines[i+2])<=720);
        }
    }
    public static void main(String[] args){
        near(-1,S2GridGeometry.uv(0));near(0,S2GridGeometry.uv(.5));near(1,S2GridGeometry.uv(1));
        near(5.0/12,S2GridGeometry.uv(.75));near(-5.0/12,S2GridGeometry.uv(.25));
        double[] p=S2GridGeometry.latLon(S2GridGeometry.point(0,.5,.5));near(0,p[0]);near(0,p[1]);
        p=S2GridGeometry.latLon(S2GridGeometry.point(0,.75,.5));near(0,p[0]);near(Math.toDegrees(Math.atan(5.0/12)),p[1]);
        for(int level:new int[]{14,17}){
            visible(level,0,0);visible(level,-5.8,-35.2);visible(level,0,45);visible(level,0,179.999);visible(level,0,-179.999);
            visible(level,84,12);visible(level,-84,-12);
            check(S2GridGeometry.render(level,.5,.5,256,720,1024).tooDense);
        }
        check(S2GridGeometry.render(16,.5,.5,1e8,720,1024).lines.length==0);
        check(S2GridGeometry.render(14,Double.NaN,.5,1e8,720,1024).lines.length==0);
        check(S2GridGeometry.render(17,.5,.5,1e8,100000,100000).tooDense);
        Thread.currentThread().interrupt();
        check(S2GridGeometry.render(14,.5,.5,256*(1<<14),720,1024).lines.length==0);
        Thread.interrupted();
    }
}
