package dev.pgs;

import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Offline planning of user-provided point lists. Never starts movement or writes a saved route. */
final class RoutePlanner {
    private RoutePlanner() {}
    static final int MAX_TEXT = 256 * 1024;
    // Quadratic nearest-neighbor work is explicitly bounded and runs off the UI thread.
    static final int MAX_OPTIMIZE = 500;

    static final class Plan {
        final GpxRoute route;
        final double beforeMeters, afterMeters;
        final int duplicates;
        Plan(GpxRoute route, double before, double after, int duplicates) {
            this.route=route;this.beforeMeters=before;this.afterMeters=after;this.duplicates=duplicates;
        }
    }
    static GpxRoute parse(String name,String text) throws InterruptedIOException {
        if(text==null||text.length()>MAX_TEXT)throw new IllegalArgumentException("Coordinate list is too large (256 KiB limit).");
        List<double[]> points=new ArrayList<>();
        String[] lines=text.split("\\r\\n|\\n|\\r",-1);
        for(int i=0;i<lines.length;i++){
            cancelled();
            String line=lines[i].trim();
            if(line.isEmpty())continue;
            if(points.size()>=GpxCodec.MAX_POINTS)throw new IllegalArgumentException("Too many route points.");
            // Do not accept or resolve links, names or embedded metadata in a batch.
            double[] point=CoordinateInput.containsLink(line)?null:CoordinateInput.find(line);
            if(point==null)throw new IllegalArgumentException("Invalid coordinates on line "+(i+1)+".");
            points.add(point);
        }
        return new GpxRoute(name,points.toArray(new double[0][]));
    }
    /** Exact repeated positions; +/-180 and signed zero represent the same coordinate. */
    static int duplicates(GpxRoute route) {
        Set<String> seen=new HashSet<>();
        int repeated=0;
        for(double[] p:route.points()){
            double lat=p[0]==0?0:p[0],lon=p[1]==0?0:Math.abs(p[1])==180?180:p[1];
            if(!seen.add(Double.toString(lat)+","+Double.toString(lon)))repeated++;
        }
        return repeated;
    }
    static double distance(GpxRoute route,boolean loop){return distance(route.points(),loop);}
    private static double distance(double[][] points,boolean loop){
        double sum=0;
        for(int i=1;i<points.length;i++)sum+=edge(points[i-1],points[i]);
        if(loop&&points.length>1)sum+=edge(points[points.length-1],points[0]);
        return sum;
    }
    private static double edge(double[] a,double[] b){return RouteStart.meters(a[0],a[1],b[0],b[1]);}
    static Plan optimize(GpxRoute original,boolean loop) throws InterruptedIOException {
        if(original==null||original.size()>MAX_OPTIMIZE)throw new IllegalArgumentException("Optimization supports up to "+MAX_OPTIMIZE+" points.");
        cancelled();
        double[][] points=original.points();
        double[][] ordered=new double[points.length][];
        boolean[] used=new boolean[points.length];
        int current=0;ordered[0]=points[0];used[0]=true;
        // Fixed first point and stable ties: preserve every original stop, including repeats.
        for(int i=1;i<points.length;i++){
            cancelled();
            int best=-1;double nearest=Double.POSITIVE_INFINITY;
            for(int j=0;j<points.length;j++){
                if(used[j])continue;
                double meters=edge(points[current],points[j]);
                if(meters<nearest){nearest=meters;best=j;}
            }
            used[best]=true;ordered[i]=points[best];current=best;
        }
        double before=distance(points,loop),after=distance(ordered,loop);
        // A greedy candidate is not guaranteed to improve a route; retain the original if not better.
        if(after>=before){ordered=points;after=before;}
        cancelled();
        return new Plan(new GpxRoute(original.name,ordered),before,after,duplicates(original));
    }
    private static void cancelled() throws InterruptedIOException {
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Route planning cancelled.");
    }
}
