package dev.pgs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Read-only preview of configured item limits; never executes or saves an item action. */
final class ItemRulePreview {
    private ItemRulePreview() {}
    static final class Row {
        final int id,limit,count;
        final String name;
        Row(int id,int limit,int count,String name){
            this.id=id;this.limit=limit;this.count=count;this.name=name;
        }
        int excess(){return count<0?-1:Math.max(0,count-limit);}
        boolean zero(){return limit==0;}
        // Unknown counts and positive surplus require review regardless of the configured limit.
        boolean requiresAttention(){return zero()||count<0||excess()>0;}
    }
    static List<Row> describe(Map<Integer,Integer> limits,Set<Integer> checked,String catalog){
        Map<Integer,Row> available=new HashMap<>();
        Set<Integer> ambiguous=new HashSet<>();
        if(catalog!=null&&catalog.length()<=100000){
            for(String line:catalog.split("\n")){
                String[] b=line.split("\\|",-1);
                if(b.length!=3)continue;
                try{
                    int id=Integer.parseInt(b[0]),count=Integer.parseInt(b[2]);
                    if(id<=0||count<0)continue;
                    if(available.containsKey(id))ambiguous.add(id);
                    available.put(id,new Row(id,0,count,clean(b[1],id)));
                }catch(NumberFormatException ignored){}
            }
        }
        for(int id:ambiguous)available.remove(id);
        List<Row> result=new ArrayList<>();
        for(Map.Entry<Integer,Integer> e:new TreeMap<>(limits).entrySet()){
            int id=e.getKey(),cap=e.getValue();
            if(!checked.contains(id))continue;
            if(id<=0||cap<0||cap>100000)throw new IllegalArgumentException("Invalid item limit");
            Row current=available.get(id);
            result.add(new Row(id,cap,current==null?-1:current.count,current==null?"#"+id:current.name));
        }
        return Collections.unmodifiableList(result);
    }
    static boolean containsZero(List<Row> rows){
        for(Row r:rows)if(r.zero())return true;
        return false;
    }
    private static String clean(String value,int id){
        String name=value.replaceAll("[\\p{Cntrl}\\p{Cf}]"," ").trim();
        if(name.isEmpty())return "#"+id;
        return name.length()>100?name.substring(0,100):name;
    }
}
