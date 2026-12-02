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
        RoutePlanner.Editor editor=new RoutePlanner.Editor(source);
        check(!editor.changed()&&editor.size()==4,"initial editor");
        editor.move(1,3);
        check(editor.changed()&&Arrays.equals(editor.point(3),original[1]),"move down");
        check(Math.abs(editor.total()-RoutePlanner.distance(editor.copy("copy"),false))<0.001,"total");
        check(Math.abs(editor.cumulative(3)-editor.total())<0.001,"cumulative");
        editor.move(3,0);
        check(Arrays.equals(editor.point(0),original[1]),"move first");
        double[] escaped=editor.point(0);escaped[1]=99;
        check(Arrays.equals(editor.point(0),original[1]),"defensive point");
        try{editor.move(-1,0);throw new AssertionError("invalid from");}catch(IllegalArgumentException expected){}
        try{editor.move(0,editor.size());throw new AssertionError("invalid to");}catch(IllegalArgumentException expected){}
        editor.reset();check(!editor.changed()&&Arrays.deepEquals(original,editor.copy("reset").points()),"reset order");
        check(Arrays.deepEquals(original,source.points()),"original unchanged");
        RoutePlanner.Editor repeated=new RoutePlanner.Editor(repeat);repeated.move(0,2);
        check(repeated.size()==3&&RoutePlanner.duplicates(repeated.copy("repeat"))==2,"manual repeats");
        RoutePlanner.Editor single=new RoutePlanner.Editor(new GpxRoute("one",new double[][]{{0,0}}));
        single.move(0,0);check(!single.changed()&&single.total()==0,"single stop");
        double[][] many=new double[GpxCodec.MAX_POINTS][2];many[0][1]=1;
        RoutePlanner.Editor full=new RoutePlanner.Editor(new GpxRoute("full",many));full.move(0,full.size()-1);
        check(full.size()==GpxCodec.MAX_POINTS&&full.point(full.size()-1)[1]==1,"maximum point count");
        java.util.List<RoutePlanner.SnapshotPoint> shown=java.util.Arrays.asList(
            new RoutePlanner.SnapshotPoint("a",0,1),new RoutePlanner.SnapshotPoint("b",0,2),new RoutePlanner.SnapshotPoint("c",0,1));
        java.util.Map<String,RoutePlanner.SnapshotPoint> eligible=new java.util.HashMap<>();
        for(RoutePlanner.SnapshotPoint p:shown)eligible.put(p.id,p);
        GpxRoute batch=RoutePlanner.fromSnapshotSelection("batch",shown,new boolean[]{true,false,true},eligible);
        check(batch.size()==2&&RoutePlanner.duplicates(batch)==1,"selected order and repeat position");
        check(batch.points()[0][1]==1&&batch.points()[1][1]==1,"selected coordinates");
        eligible.remove("a");
        try{RoutePlanner.fromSnapshotSelection("batch",shown,new boolean[]{true,false,true},eligible);throw new AssertionError("missing point");}catch(IllegalArgumentException expected){}
        eligible.put("a",new RoutePlanner.SnapshotPoint("a",0,9));
        try{RoutePlanner.fromSnapshotSelection("batch",shown,new boolean[]{true,false,false},eligible);throw new AssertionError("changed point");}catch(IllegalArgumentException expected){}
        try{RoutePlanner.fromSnapshotSelection("batch",shown,new boolean[3],eligible);throw new AssertionError("empty batch");}catch(IllegalArgumentException expected){}
        double[][] large=new double[RoutePlanner.MAX_OPTIMIZE+1][2];
        try{RoutePlanner.optimize(new GpxRoute("large",large),false);throw new AssertionError("cap");}catch(IllegalArgumentException expected){}
        Thread.currentThread().interrupt();
        try{RoutePlanner.optimize(source,false);throw new AssertionError("cancel");}catch(InterruptedIOException expected){}
        finally{Thread.interrupted();}
        System.out.println("PASS: RoutePlanner batch, bounds, duplicate preservation, optimization and cancellation");
    }
}
