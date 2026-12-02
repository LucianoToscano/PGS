package dev.pgs;

import java.io.InterruptedIOException;
import java.util.Arrays;

public final class RoutePlannerTest {
    static void check(boolean value,String description){if(!value)throw new AssertionError(description);}
    static void invalid(String text) throws Exception {
        try{RoutePlanner.parse("Test",text);throw new AssertionError("accepted invalid list");}
        catch(IllegalArgumentException expected){}
    }
    public static void main(String[] args) throws Exception {
        GpxRoute source=RoutePlanner.parse("Rota São Paulo","0,0\n0,3\n0,1\n0,2");
        double[][] original=source.points();
        for(boolean loop:new boolean[]{false,true}){
            RoutePlanner.Plan p=RoutePlanner.optimize(source,loop);
            check(p.afterMeters<=p.beforeMeters,"no worsening");
            check(p.route.size()==source.size()&&Arrays.equals(p.route.points()[0],original[0]),"fixed start/count");
            check(Arrays.deepEquals(original,source.points()),"source immutable");
            check(Math.abs(p.afterMeters-RoutePlanner.distance(p.route,loop))<0.001,"distance");
        }
        check(RoutePlanner.optimize(source,false).afterMeters<RoutePlanner.distance(source,false),"known improvement");
        GpxRoute repeat=RoutePlanner.parse("repeat","0,180\r\n-0,-180\r\n0,180\n");
        check(RoutePlanner.duplicates(repeat)==2,"duplicate count");
        check(RoutePlanner.optimize(repeat,true).route.size()==3,"repeats preserved");
        check(RoutePlanner.distance(RoutePlanner.parse("date line","0,179.99\n0,-179.99"),false)<2300,"antimeridian");
        invalid("");invalid("91,0");invalid("0,181");invalid("NaN,0");invalid("0,1,2");invalid("https://maps.google.com/maps?q=1,2");invalid("0,0\nbad\n1,1");
        for(int count:new int[]{25,34}){
            StringBuilder text=new StringBuilder();
            for(int i=0;i<count;i++)text.append("0,").append((i%2==0?i:count-i)*0.001).append('\n');
            GpxRoute r=RoutePlanner.parse("Fixture "+count,text.toString());
            check(r.size()==count&&RoutePlanner.optimize(r,false).afterMeters<=RoutePlanner.distance(r,false),"reference size");
        }
        double[][] large=new double[RoutePlanner.MAX_OPTIMIZE+1][2];
        try{RoutePlanner.optimize(new GpxRoute("large",large),false);throw new AssertionError("cap");}catch(IllegalArgumentException expected){}
        Thread.currentThread().interrupt();
        try{RoutePlanner.optimize(source,false);throw new AssertionError("cancel");}catch(InterruptedIOException expected){}
        finally{Thread.interrupted();}
        System.out.println("PASS: RoutePlanner batch, bounds, duplicate preservation, optimization and cancellation");
    }
}
