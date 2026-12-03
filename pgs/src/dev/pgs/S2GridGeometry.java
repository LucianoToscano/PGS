package dev.pgs;

import java.util.Arrays;
import java.util.HashSet;

/**
 * Read-only geometric grid, not S2 IDs or game eligibility. Independent implementation
 * of the public cube-face hierarchy and quadratic projection described at
 * https://s2geometry.io/devguide/s2cell_hierarchy.html.
 * Target cells are tiny geodesic quadrilaterals; each edge is sampled at its midpoint.
 */
final class S2GridGeometry {
    private S2GridGeometry() {}
    static final int MAX_CELLS = 2048, MAX_VISITED = 30000;
    static final class Result {
        final float[] lines;
        final boolean tooDense;
        Result(float[] lines, boolean tooDense) { this.lines=lines; this.tooDense=tooDense; }
    }
    static Result empty(boolean dense) { return new Result(new float[0],dense); }
    // The non-linear subdivision is symmetric around 0.5; no Hilbert ordering is needed
    // to draw the boundaries. Face orientation follows the conventional right-handed cube.
    static double uv(double st) {
        double a = st < .5 ? 1-st : st;
        return Math.copySign((4*a*a-1)/3, st-.5);
    }
    static double[] point(int face, double s, double t) {
        double u=uv(s),v=uv(t),x,y,z;
        switch(face) {
            case 0:x=1;y=u;z=v;break;
            case 1:x=-u;y=1;z=v;break;
            case 2:x=-u;y=-v;z=1;break;
            case 3:x=-1;y=-v;z=-u;break;
            case 4:x=v;y=-1;z=-u;break;
            case 5:x=v;y=u;z=-1;break;
            default:throw new IllegalArgumentException("face");
        }
        double length=Math.sqrt(x*x+y*y+z*z);
        return new double[]{x/length,y/length,z/length};
    }
    private static double dot(double[] a,double[] b){return a[0]*b[0]+a[1]*b[1]+a[2]*b[2];}
    private static double clamp(double n){return Math.max(-1,Math.min(1,n));}
    static double[] latLon(double[] p){return new double[]{Math.toDegrees(Math.atan2(p[2],Math.hypot(p[0],p[1]))),Math.toDegrees(Math.atan2(p[1],p[0]))};}
    private static double[] vector(double lat,double lon){
        double a=Math.toRadians(lat),b=Math.toRadians(lon),c=Math.cos(a);
        return new double[]{c*Math.cos(b),c*Math.sin(b),Math.sin(a)};
    }
    static Result render(int level,double centerX,double centerY,double world,int width,int height){
        if((level!=14&&level!=17)||!Double.isFinite(centerX)||!Double.isFinite(centerY)||!Double.isFinite(world)
                ||world<=0||width<=0||height<=0||centerY<0||centerY>1)return empty(false);
        int n=1<<level;
        if(world/n<96||width>=world||height>=world)return empty(true);
        double latitude=MapProjection.latitude(centerY),longitude=MapProjection.longitude(centerX);
        double north=MapProjection.latitude(centerY-height/(2*world)),south=MapProjection.latitude(centerY+height/(2*world));
        // Conservative cap: travel along the center latitude and then along a meridian.
        // Its length bounds the spherical distance to every point in the visible rectangle.
        double rad=Math.toRadians(Math.max(north-latitude,latitude-south))
                    +Math.PI*width/world*Math.cos(Math.toRadians(latitude))+1e-9;
        if(!Double.isFinite(rad)||rad>.3)return empty(true);
        State state=new State(level,centerX,centerY,world,width,height,vector(latitude,longitude),rad);
        for(int face=0;face<6&&!state.aborted;face++)state.visit(face,0,0,0);
        return state.aborted ? empty(!Thread.currentThread().isInterrupted()) : new Result(Arrays.copyOf(state.lines,state.used),false);
    }
    private static final class State {
        final int target,n,width,height;
        final double cx,cy,world,cosView,sinView;
        final double[] center;
        final float[] lines=new float[MAX_CELLS*32];
        final HashSet<Long> edges=new HashSet<>();
        int visited,cells,used; boolean aborted;
        State(int target,double cx,double cy,double world,int width,int height,double[] center,double radius){
            this.target=target;n=1<<target;this.cx=cx;this.cy=cy;this.world=world;this.width=width;this.height=height;
            this.center=center;cosView=Math.cos(radius);sinView=Math.sin(radius);
        }
        void visit(int face,int depth,int i,int j){
            if(aborted)return;
            if(++visited>MAX_VISITED||Thread.currentThread().isInterrupted()){aborted=true;return;}
            double div=1.0/(1<<depth),a=i*div,b=j*div,c=(i+1)*div,d=(j+1)*div;
            double[] mid=point(face,(a+c)/2,(b+d)/2);
            // A cube-face cell is the normalized convex cone of its vertices. Its cap
            // around mid therefore contains every edge and interior point.
            double cosCell=clamp(Math.min(Math.min(dot(mid,point(face,a,b)),dot(mid,point(face,c,b))),
                                          Math.min(dot(mid,point(face,a,d)),dot(mid,point(face,c,d)))));
            double limit=cosCell*cosView-Math.sqrt(Math.max(0,1-cosCell*cosCell))*sinView;
            if(dot(mid,center)<limit-2e-12)return;
            if(depth<target){
                for(int di=0;di<2;di++)for(int dj=0;dj<2;dj++)visit(face,depth+1,2*i+di,2*j+dj);
                return;
            }
            if(++cells>MAX_CELLS){aborted=true;return;}
            edge(face,0,i,j);edge(face,0,i,j+1);edge(face,1,i,j);edge(face,1,i+1,j);
        }
        private float[] screen(int face,double s,double t){
            double[] ll=latLon(point(face,s,t));
            return new float[]{(float)(width/2.0+MapProjection.deltaX(MapProjection.x(ll[1]),cx)*world),
                               (float)(height/2.0+(MapProjection.y(ll[0])-cy)*world)};
        }
        private void edge(int face,int axis,int i,int j){
            long key=(((long)face*2+axis)*(n+1)+i)*(n+1)+j;
            if(!edges.add(key))return;
            double s=(double)i/n,t=(double)j/n,ds=axis==0?1.0/n:0,dt=axis==1?1.0/n:0;
            float[] a=screen(face,s,t),m=screen(face,s+ds/2,t+dt/2),b=screen(face,s+ds,t+dt);
            segment(a,m);segment(m,b);
        }
        private void segment(float[] a,float[] b){
            if(!Float.isFinite(a[0])||!Float.isFinite(a[1])||!Float.isFinite(b[0])||!Float.isFinite(b[1]))return;
            if(Math.abs(a[0]-b[0])>world/2)return; // never draw across the far-side seam
            if(Math.max(a[0],b[0])<0||Math.min(a[0],b[0])>width||Math.max(a[1],b[1])<0||Math.min(a[1],b[1])>height)return;
            if(used+4>lines.length){aborted=true;return;}
            lines[used++]=a[0];lines[used++]=a[1];lines[used++]=b[0];lines[used++]=b[1];
        }
    }
}
