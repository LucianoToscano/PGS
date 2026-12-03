package dev.pgs;

/** Pure filter for categories and confirmed raid levels in already loaded snapshots. */
final class MapPoiFilter {
    private MapPoiFilter(){}
    static final int ALL=0,STOP=1,GYM=2,RAID=4,ROCKET=8;
    static final int ANY_TIER=0,OTHER_TIER=7,UNKNOWN_TIER=8;

    static int available(String kind,int layers,long raidEnd,int incident,long incidentEnd,long now){
        int categories=0;
        if("stop".equals(kind)){
            categories=STOP;
            if(incidentEnd>now&&incident>=1&&incident<=4)categories|=ROCKET;
        }else if("gym".equals(kind)){
            categories=GYM;
            if(raidEnd>now)categories|=RAID;
        }
        return categories&layers;
    }

    // The snapshot carries the raw game-resolved tier text. Only a plain number (with
    // optional enum underscore) is assigned a numeric level; special forms stay distinct.
    static int tier(String raw){
        if(raw==null)return UNKNOWN_TIER;
        String value=raw.trim().toUpperCase(java.util.Locale.ROOT);
        if(value.isEmpty()||value.equals("NULL")||value.equals("UNKNOWN")||value.equals("UNSET")||value.equals("NONE")||value.equals("0")||value.equals("_0"))return UNKNOWN_TIER;
        if(value.matches("_?[1-6]"))return value.charAt(value.length()-1)-'0';
        return OTHER_TIER;
    }

    static boolean matches(int available,int category,int tierFilter,String rawTier){
        if(available==0)return false;
        if(category!=ALL&&(available&category)==0)return false;
        // Tier selector is specific to the Raid category, not an implicit filter on gyms/stops.
        return category!=RAID||tierFilter==ANY_TIER||tier(rawTier)==tierFilter;
    }
}
