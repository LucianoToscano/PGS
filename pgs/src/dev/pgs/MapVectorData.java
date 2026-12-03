package dev.pgs;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Bounded decoder for Mapbox Vector Tile 2.x / OpenMapTiles. No Android or native dependency. */
final class MapVectorData {
    static final int MAX_BYTES=4*1024*1024, MAX_FEATURES=16000, MAX_VERTICES=200000;
    static final int MAX_ZOOM=14;
    private MapVectorData(){}
    static final class Feature {
        final String layer,kind,name;
        final int type,extent,rank;
        final int[] xy,parts;
        final int minX,minY,maxX,maxY;
        Feature(String layer,String kind,String name,int rank,int type,int extent,int[] xy,int[] parts){
            this.layer=layer;this.kind=kind;this.name=name;this.rank=rank;this.type=type;this.extent=extent;this.xy=xy;this.parts=parts;
            int a=Integer.MAX_VALUE,b=a,c=Integer.MIN_VALUE,d=c;
            for(int i=0;i<xy.length;i+=2){a=Math.min(a,xy[i]);b=Math.min(b,xy[i+1]);c=Math.max(c,xy[i]);d=Math.max(d,xy[i+1]);}
            minX=a;minY=b;maxX=c;maxY=d;
        }
    }
    static final class Tile {
        final List<Feature> features;
        final int vertices;
        Tile(List<Feature> features,int vertices){this.features=Collections.unmodifiableList(features);this.vertices=vertices;}
        int weight(){return 512+vertices*12+features.size()*192;}
    }
    static final class Address {
        final int z,x,y,factor,childX,childY;
        Address(int zoom,int tx,int ty)throws IOException{
            if(zoom<0||zoom>19||tx<0||ty<0||tx>=(1<<zoom)||ty>=(1<<zoom))throw bad("tile coordinates");
            z=Math.min(zoom,MAX_ZOOM);factor=1<<(zoom-z);x=tx/factor;y=ty/factor;
            childX=tx%factor;childY=ty%factor;
        }
        String key(){return z+"-"+x+"-"+y;}
        float pixel(int coordinate,int extent,int child){return (float)((double)coordinate*factor*256/extent-child*256);}
    }
    private static IOException bad(String reason){return new IOException("Invalid vector tile: "+reason);}
    private static final class Reader {
        final byte[] bytes; final int end; int pos;
        Reader(byte[] bytes,int pos,int end){this.bytes=bytes;this.pos=pos;this.end=end;}
        boolean more(){return pos<end;}
        long var()throws IOException{
            long value=0;
            for(int i=0;i<10;i++){
                if(pos>=end)throw bad("truncated varint");
                int b=bytes[pos++]&255;
                if(i==9&&(b&254)!=0)throw bad("varint overflow");
                value|=(long)(b&127)<<(7*i);
                if((b&128)==0)return value;
            }
            throw bad("varint length");
        }
        int uint()throws IOException{long v=var();if(v<0||v>0xffffffffL)throw bad("uint32");return (int)v;}
        int tag()throws IOException{int t=uint();if((t>>>3)==0)throw bad("field zero");return t;}
        Reader sub()throws IOException{long n=var();if(n<0||n>end-pos)throw bad("message length");int start=pos;pos+=(int)n;return new Reader(bytes,start,pos);}
        String str()throws IOException{Reader r=sub();if(r.end-r.pos>2048)throw bad("string length");return new String(bytes,r.pos,r.end-r.pos,StandardCharsets.UTF_8);}
        void skip(int tag)throws IOException{
            switch(tag&7){
                case 0:var();break;case 1:advance(8);break;case 2:sub();break;case 5:advance(4);break;default:throw bad("wire type");
            }
        }
        void advance(int n)throws IOException{if(n>end-pos)throw bad("fixed length");pos+=n;}
    }
    private static final class Ints {
        int[] a=new int[16];int n;final int limit;
        Ints(int limit){this.limit=limit;}
        void add(int v)throws IOException{if(n>=limit)throw bad("array limit");if(n==a.length)a=Arrays.copyOf(a,Math.min(limit,a.length*2));a[n++]=v;}
        int[] array(){return Arrays.copyOf(a,n);}
    }
    private static boolean layerWanted(String name){
        switch(name){
            case "landcover":case "landuse":case "park":case "water":case "waterway":
            case "building":case "transportation":case "boundary":case "place":case "water_name":case "transportation_name":return true;
            default:return false;
        }
    }
    static Tile decode(byte[] bytes)throws IOException{
        if(bytes==null||bytes.length>MAX_BYTES)throw bad("tile size");
        Reader r=new Reader(bytes,0,bytes.length);
        List<Feature> out=new ArrayList<>();int[] budget={0,0};int layers=0;
        while(r.more()){
            int tag=r.tag();
            if(tag==26){if(++layers>64)throw bad("layer count");layer(r.sub(),out,budget);}
            else r.skip(tag);
        }
        if(bytes.length>0&&layers==0)throw bad("no vector layers");
        return new Tile(out,budget[1]);
    }
    private static void layer(Reader r,List<Feature> out,int[] budget)throws IOException{
        String name="";int extent=4096,version=0;
        List<Reader> features=new ArrayList<>();List<String> keys=new ArrayList<>(),values=new ArrayList<>();
        while(r.more()){
            int tag=r.tag();
            switch(tag){
                case 10:name=r.str();break;
                case 18:if(++budget[0]>MAX_FEATURES)throw bad("feature count");features.add(r.sub());break;
                case 26:if(keys.size()>=16000)throw bad("keys");keys.add(r.str());break;
                case 34:if(values.size()>=16000)throw bad("values");values.add(value(r.sub()));break;
                case 40:extent=r.uint();break;
                case 120:version=r.uint();break;
                default:r.skip(tag);
            }
        }
        if(!layerWanted(name))return;
        if(version!=2||extent<1||extent>65536)throw bad("layer version or extent");
        for(Reader feature:features){Feature f=feature(feature,name,extent,keys,values,budget);if(f!=null)out.add(f);}
    }
    private static String value(Reader r)throws IOException{
        String value="";
        while(r.more()){
            int t=r.tag();
            if(t==10)value=r.str();
            else if(t==32||t==40||t==48||t==56){long x=r.var();if(t==48)x=(x>>>1)^-(x&1);value=Long.toString(x);}
            else r.skip(t);
        }
        return value;
    }
    private static void packed(Reader r,Ints a)throws IOException{while(r.more())a.add(r.uint());}
    private static int unzig(int n){return (n>>>1)^-(n&1);}
    private static Feature feature(Reader r,String layer,int extent,List<String> keys,List<String> values,int[] budget)throws IOException{
        int type=0;Ints tags=new Ints(512),commands=new Ints(600000);
        while(r.more()){
            int t=r.tag();
            switch(t){
                case 18:packed(r.sub(),tags);break;case 16:tags.add(r.uint());break;
                case 24:type=r.uint();break;
                case 34:packed(r.sub(),commands);break;case 32:commands.add(r.uint());break;
                default:r.skip(t);
            }
        }
        if(type<1||type>3||commands.n==0)return null;
        if(tags.n%2!=0)throw bad("tags");
        String kind="",name="",pt="",fallback="";int rank=0;
        for(int i=0;i<tags.n;i+=2){
            int k=tags.a[i],v=tags.a[i+1];
            if(k<0||k>=keys.size()||v<0||v>=values.size())throw bad("dictionary index");
            String key=keys.get(k),val=values.get(v);
            if(key.equals("class"))kind=val;
            else if(key.equals("name"))name=val;
            else if(key.equals("name:pt"))pt=val;
            else if(key.equals("name:en")||key.equals("name_en"))fallback=val;
            else if(key.equals("rank"))try{rank=Integer.parseInt(val);}catch(NumberFormatException ignored){}
        }
        name=!pt.isEmpty()?pt:!name.isEmpty()?name:fallback;
        Ints xy=new Ints(MAX_VERTICES*2),parts=new Ints(MAX_VERTICES);
        int cursor=0;long x=0,y=0;boolean open=false,hasLine=false;
        while(cursor<commands.n){
            int cmd=commands.a[cursor++],id=cmd&7,count=cmd>>>3;
            if(count==0)throw bad("zero geometry command");
            if(id==7){
                if(type!=3||count!=1||!open||!hasLine||xy.n/2-parts.a[parts.n-1]<3)throw bad("polygon closure");
                open=false;hasLine=false;continue;
            }
            if(id!=1&&id!=2)throw bad("geometry command");
            if(count>(commands.n-cursor)/2)throw bad("geometry parameters");
            if(id==1&&type!=1&&(count!=1||(open&&(type==3||!hasLine))))throw bad("geometry part");
            if(id==2&&(type==1||!open))throw bad("line start");
            for(int j=0;j<count;j++){
                x+=unzig(commands.a[cursor++]);y+=unzig(commands.a[cursor++]);
                if(Math.abs(x)>16L*extent||Math.abs(y)>16L*extent||++budget[1]>MAX_VERTICES)throw bad("geometry bounds");
                if(id==1){parts.add(xy.n/2);open=true;hasLine=false;}
                else hasLine=true;
                xy.add((int)x);xy.add((int)y);
            }
        }
        if(type==3&&open||type==2&&!hasLine)throw bad("unfinished geometry");
        return new Feature(layer,kind,name,rank,type,extent,xy.array(),parts.array());
    }
}
