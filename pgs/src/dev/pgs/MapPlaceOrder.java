package dev.pgs;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Read-only map library ordering. Missing dates, times and estimates sort last. */
final class MapPlaceOrder {
    private MapPlaceOrder(){}
    static final int FAVORITE=1,PLACE=2,ROUTE=4,EVENT=8;
    static final int NAME=0,DATE=1,LOCAL_TIME=2,DISTANCE=3,COOLDOWN=4;
    static final class Item {
        final String key,name,details;
        final int category,minute;
        final long date,cooldown;
        final double distance;
        Item(String key,String name,String details,int category,long date,int minute,double distance,long cooldown){
            this.key=key;this.name=name;this.details=details;this.category=category;
            this.date=date>0?date:0;this.minute=minute>=0&&minute<1440?minute:Integer.MAX_VALUE;
            this.distance=Double.isFinite(distance)&&distance>=0?distance:Double.POSITIVE_INFINITY;
            this.cooldown=cooldown>=0?cooldown:Long.MAX_VALUE;
        }
    }
    static List<Item> select(List<Item> input,int mask,String query,int sort){
        String needle=(query==null?"":query).trim().toLowerCase(Locale.ROOT);
        List<Item> result=new ArrayList<>();
        for(Item e:input)if((mask&e.category)!=0&&(e.name+" "+e.details).toLowerCase(Locale.ROOT).contains(needle))result.add(e);
        Comparator<Item> order;
        switch(sort){
            case DATE:order=Comparator.comparingLong((Item e)->e.date).reversed();break;
            case LOCAL_TIME:order=Comparator.comparingInt(e->e.minute);break;
            case DISTANCE:order=Comparator.comparingDouble(e->e.distance);break;
            case COOLDOWN:order=Comparator.comparingLong(e->e.cooldown);break;
            default:order=Comparator.comparing((Item e)->e.name,String.CASE_INSENSITIVE_ORDER);
        }
        result.sort(order.thenComparing(e->e.name,String.CASE_INSENSITIVE_ORDER).thenComparing(e->e.key));
        return result;
    }
}
