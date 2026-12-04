package dev.pgs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Native-first Android artwork resolver. Only a verified owner-thread adapter may
 * publish an immutable pixel snapshot; no Unity objects or pointers cross here.
 * Until that adapter is proven, callers use the existing packaged or generic fallback.
 * PGS-owned artwork stays local and is never overridden by game art.
 */
final class PgsAssetManager {
    private static final int MAX_DEX = 1025;
    private static final int CACHE_BYTES = 6 * 1024 * 1024;
    // Charge negative and small entries at least 4 KiB so both bytes and entry count are bounded.
    private static final int MIN_ENTRY_BYTES = 4096;
    private static final Bitmap MISSING = Bitmap.createBitmap(1, 1, Bitmap.Config.ALPHA_8);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(CACHE_BYTES) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value == MISSING ? MIN_ENTRY_BYTES : Math.max(MIN_ENTRY_BYTES, value.getAllocationByteCount());
        }
    };

    // The bridge opens a session; the native worker checks metadata and ownership
    // before touching a game resource. Unavailable artwork always falls back.
    enum GameArt {
        ITEM, SPECIES_BASE, SPECIES_VARIANT, EGG, INCUBATOR, MEDAL, TYPE,
        BUDDY, REWARD, TEAM, GYM, MAP_OBJECT, RAID, EFFECT_FRAME, MODEL_THUMBNAIL, EXPLORER_DEVICE, EXPLORER_BACKGROUND, EXPLORER_LAYOUT, EXPLORER_BADGE, EXPLORER_TARGET_ART
    }
    static final class NativeSession {
        private NativeSession() {}
    }
    private static NativeSession nativeSession;
    private static long nativeRevision;
    private static ExplorerLayout explorerLayout;
    private static ExplorerTargetArt explorerTargetArt;
    private static final ExplorerBadge[] explorerBadges=new ExplorerBadge[3];
    private static boolean explorerHudVisible;
    private static long explorerHudGeneration;
    private static final long LAYOUT_TTL_NS=8_000_000_000L,LAYOUT_REFRESH_NS=2_000_000_000L;
    private static final String NATIVE_PREFIX = "native:";
    private static final int MAX_NATIVE_EDGE = 512;
    private static final int MAX_NATIVE_BYTES = 1024 * 1024;
    private static final int NATIVE_HEADER = 28, MAX_NATIVE_NAME = 96;
    static final long ART_REFRESH_NS = 1_000_000_000L;

    // The transport daemon is the only JNI mailbox client. UI lookups merely
    // offer bounded identity keys and immediately use the existing fallback.
    private static final int MAX_PENDING = 96;
    private static final long RETRY_NS = 60_000_000_000L;
    private static final long EXPLORER_RETRY_NS = 5_000_000_000L;
    private static long bridgeRetryAfterNs;
    private static final LinkedHashMap<String,Integer> explorerFailures=new LinkedHashMap<>();
    private static final LinkedHashMap<String,ArtRequest> pending = new LinkedHashMap<>();
    private static final LinkedHashMap<String,Long> retry = new LinkedHashMap<>();
    private static boolean bridgeEnabled;
    private static long bridgeEpoch, startedEpoch;
    private static ArtRequest inFlight;
    private static long flightDeadline;
    private static final class ArtRequest {
        final GameArt art; final String identity, key, name;
        final int kind, id, flags;
        final long hudGeneration;
        ArtRequest(GameArt art,String identity,int kind,int id,int flags,String name){
            this.art=art;this.identity=identity;this.key=nativeKey(art,identity);
            this.kind=kind;this.id=id;this.flags=flags;this.name=name;
            this.hudGeneration=explorerHudGeneration;
        }
    }

    // Screen-space rectangles only, never Unity pointers or disguised Bitmap data.
    static final class ExplorerLayout {
        final int width,height;
        final float left,top,right,bottom,iconLeft,iconTop,iconRight,iconBottom;
        final long received;
        private ExplorerLayout(int w,int h,float[] r,long now){
            width=w;height=h;left=r[0];top=r[1];right=r[2];bottom=r[3];
            iconLeft=r[4];iconTop=r[5];iconRight=r[6];iconBottom=r[7];received=now;
        }
        static ExplorerLayout decode(int w,int h,ByteBuffer b,long now){
            if(w<1||h<1||w>16384||h>16384||b.remaining()!=32)return null;
            float[] r=new float[8];
            for(int i=0;i<8;i++){r[i]=b.getFloat();if(!Float.isFinite(r[i]))return null;}
            for(int i=0;i<8;i+=4)if(r[i]<0||r[i+1]<0||r[i+2]>w||r[i+3]>h||r[i+2]-r[i]<1||r[i+3]-r[i+1]<1)return null;
            if(r[2]-r[0]>w*.4f||r[3]-r[1]>h*.4f||r[4]<r[0]||r[5]<r[1]||r[6]>r[2]||r[7]>r[3])return null;
            return new ExplorerLayout(w,h,r,now);
        }
        float boxWidth(){return right-left;}
        float boxHeight(){return bottom-top;}
        boolean fresh(int w,int h,long now){long age=now-received;return w==width&&h==height&&age>=0&&age<LAYOUT_TTL_NS;}
    }

    static final class ExplorerBadge {
        final int viewportWidth,viewportHeight;
        final float left,top,right,bottom;
        final Bitmap image;
        private ExplorerBadge(int vw,int vh,float l,float t,float r,float b,Bitmap bitmap){
            viewportWidth=vw;viewportHeight=vh;left=l;top=t;right=r;bottom=b;image=bitmap;
        }
        static ExplorerBadge decode(int w,int h,ByteBuffer b){
            if(w<1||h<1||w>256||h>256||b.remaining()!=24+w*h*4)return null;
            int vw=b.getInt(),vh=b.getInt();
            float l=b.getFloat(),t=b.getFloat(),r=b.getFloat(),bt=b.getFloat();
            if(vw<1||vh<1||vw>16384||vh>16384||!Float.isFinite(l)||!Float.isFinite(t)||
               !Float.isFinite(r)||!Float.isFinite(bt)||l<-1||t<-1||r>2||bt>2||r<=l||bt<=t||r-l>1||bt-t>1)return null;
            byte[] rgba=new byte[b.remaining()];b.get(rgba);
            int[] argb=rgbaToArgb(w,h,true,rgba);if(argb==null)return null;
            try{return new ExplorerBadge(vw,vh,l,t,r,bt,Bitmap.createBitmap(argb,w,h,Bitmap.Config.ARGB_8888));}
            catch(RuntimeException|OutOfMemoryError unavailable){return null;}
        }
        boolean matches(int w,int h){return viewportWidth==w&&viewportHeight==h&&!image.isRecycled();}
    }
    private static String badgeIdentity(int state){
        return state==0?"off":state==1?"on":state==2?"pause":null;
    }
    private static int badgeState(String identity){
        return "off".equals(identity)?0:"on".equals(identity)?1:"pause".equals(identity)?2:-1;
    }
    private static boolean hudScoped(GameArt art){return art==GameArt.EXPLORER_LAYOUT||art==GameArt.EXPLORER_BADGE||art==GameArt.EXPLORER_TARGET_ART;}

    // A common static base for both target types, not a captured timer frame.
    static final class ExplorerTargetArt {
        static final class Layer {
            final float l,t,r,b;
            final Bitmap image;
            Layer(float l,float t,float r,float b,Bitmap image){this.l=l;this.t=t;this.r=r;this.b=b;this.image=image;}
            static Layer decode(ByteBuffer data){
                if(data.remaining()<24)return null;
                float l=data.getFloat(),t=data.getFloat(),r=data.getFloat(),b=data.getFloat();
                int w=data.getInt(),h=data.getInt();
                if(!Float.isFinite(l)||!Float.isFinite(t)||!Float.isFinite(r)||!Float.isFinite(b)||
                   l<0||t<0||r>1||b>1||r<=l||b<=t||w<1||w>256||h<1||h>256||data.remaining()<w*h*4)return null;
                byte[] rgba=new byte[w*h*4];data.get(rgba);
                int[] argb=rgbaToArgb(w,h,true,rgba);if(argb==null)return null;
                return new Layer(l,t,r,b,Bitmap.createBitmap(argb,w,h,Bitmap.Config.ARGB_8888));
            }
        }
        final int viewportWidth,viewportHeight;
        final float width,height;
        final Layer backdrop,center,radial;
        final int origin;
        final boolean clockwise,hasAnchor,canRotate;
        final float anchorX,anchorY;
        private ExplorerTargetArt(int vw,int vh,float w,float h,Layer a,Layer b,Layer timer,int origin,boolean clockwise,boolean hasAnchor,float ax,float ay,boolean canRotate){
            viewportWidth=vw;viewportHeight=vh;width=w;height=h;backdrop=a;center=b;
            radial=timer;this.origin=origin;this.clockwise=clockwise;
            this.hasAnchor=hasAnchor;anchorX=ax;anchorY=ay;this.canRotate=canRotate;
        }
        float startAngle(){return 90f-90f*origin;}
        float sweepAngle(float fraction){return (clockwise?360f:-360f)*Math.max(0,Math.min(1,fraction));}
        static ExplorerTargetArt decode(int vw,int vh,ByteBuffer data){
            if(vw<1||vh<1||vw>16384||vh>16384||data.remaining()<12)return null;
            float w=data.getFloat(),h=data.getFloat();int count=data.getInt();
            if((count!=2&&count!=3)||!Float.isFinite(w)||!Float.isFinite(h)||w<1||h<1||w>512||h>512||w>vw*.4f||h>vh*.4f)return null;
            try{
                Layer a=Layer.decode(data);if(a==null)return null;
                Layer b=Layer.decode(data);if(b==null||
                    Math.min(a.l,b.l)>.001f||Math.min(a.t,b.t)>.001f||Math.max(a.r,b.r)<.999f||Math.max(a.b,b.b)<.999f)return null;
                Layer timer=null;int origin=0,direction=0;
                if(count==3){
                    if(data.remaining()<8)return null;
                    origin=data.getInt();direction=data.getInt();timer=Layer.decode(data);
                    if(origin<0||origin>3||(direction!=0&&direction!=1)||timer==null)return null;
                    float rw=(timer.r-timer.l)*w,rh=(timer.b-timer.t)*h;
                    if(rw<1||rh<1||Math.abs(rw-rh)>.25f)return null;
                }
                boolean anchor=false,rotation=false;float ax=0,ay=0;
                if(data.hasRemaining()){
                    if(data.remaining()!=16||data.getInt()!=0x314f4547)return null;
                    ax=data.getFloat();ay=data.getFloat();int flags=data.getInt();
                    if(!Float.isFinite(ax)||!Float.isFinite(ay)||ax<-1||ax>2||ay<-1||ay>2||flags<0||flags>1)return null;
                    anchor=true;rotation=flags==1;
                }
                return new ExplorerTargetArt(vw,vh,w,h,a,b,timer,origin,direction==1,anchor,ax,ay,rotation);
            }catch(RuntimeException|OutOfMemoryError unavailable){return null;}
        }
        boolean matches(int w,int h){return viewportWidth==w&&viewportHeight==h&&!backdrop.image.isRecycled()&&!center.image.isRecycled()&&(radial==null||!radial.image.isRecycled());}
    }

    private PgsAssetManager() {}

    private static ArtRequest requestFor(GameArt art,String identity){
        if(nativeKey(art,identity)==null)return null;
        try{
            int kind,id=0,flags=0;String name="";
            switch(art){
                case ITEM:kind=1;id=Integer.parseInt(identity);if(id>100000)return null;break;
                case SPECIES_BASE:kind=2;id=Integer.parseInt(identity);break;
                case TYPE:{
                    String[] p=identity.split("-",-1);if(p.length!=2)return null;
                    kind=3;id=Integer.parseInt(p[0]);flags=Integer.parseInt(p[1]);
                    if(id<1||id>18||flags<0||flags>3||!identity.equals(id+"-"+flags))return null;break;
                }
                case EGG:case INCUBATOR:
                    kind=art==GameArt.EGG?4:5;id=Integer.parseInt(identity);
                    if(id<1||id>100||!identity.equals(Integer.toString(id)))return null;break;
                case BUDDY:
                    if(identity.equals("best"))kind=7;
                    else if(identity.startsWith("emotion-")){kind=6;id=Integer.parseInt(identity.substring(8));if(id<0||id>100||!identity.equals("emotion-"+id))return null;}
                    else if(identity.startsWith("souvenir-")){kind=8;id=Integer.parseInt(identity.substring(9));if(id<1||id>100000||!identity.equals("souvenir-"+id))return null;}
                    else return null;break;
                case GYM:
                    if(!identity.startsWith("badge-"))return null;
                    kind=9;id=Integer.parseInt(identity.substring(6));if(id<0||id>4||!identity.equals("badge-"+id))return null;break;
                case REWARD:kind=10;name=identity;if(name.length()>96)return null;break;
                case MEDAL:{
                    int split=identity.indexOf('-');if(split<1)return null;
                    kind=11;id=Integer.parseInt(identity.substring(0,split));name=identity.substring(split+1);
                    if(id<0||id>4||name.isEmpty()||name.length()>96||!identity.equals(id+"-"+name))return null;break;
                }
                case EFFECT_FRAME:kind=12;id=Integer.parseInt(identity);
                    if(id<1||id>100000||!identity.equals(Integer.toString(id)))return null;break;
                case RAID:
                    if(!identity.startsWith("egg-"))return null;
                    kind=13;id=Integer.parseInt(identity.substring(4));
                    if(id<1||id>100000||!identity.equals("egg-"+id))return null;break;
                case EXPLORER_DEVICE:if(!identity.equals("map-device"))return null;kind=14;name="37d25b9bd408745ed91fcecaa87e51c0";break;
                case EXPLORER_BACKGROUND:
                    if(!identity.equals("map-on")&&!identity.equals("map-off"))return null;
                    kind=15;flags=identity.equals("map-on")?1:0;break;
                case EXPLORER_LAYOUT:if(!identity.equals("map-layout"))return null;kind=16;break;
                case EXPLORER_BADGE:kind=17;flags=badgeState(identity);if(flags<0)return null;break;
                case EXPLORER_TARGET_ART:if(!identity.equals("soft-marker-base"))return null;kind=18;break;
                // No guessed identities for form, team, map or 3D thumbnails.
                default:return null;
            }
            return new ArtRequest(art,identity,kind,id,flags,name);
        }catch(RuntimeException invalid){return null;}
    }

    private static boolean explorerArt(GameArt art){
        return art==GameArt.EXPLORER_DEVICE||art==GameArt.EXPLORER_BACKGROUND||hudScoped(art);
    }
    static long artworkRetryDelay(GameArt art){return explorerArt(art)?EXPLORER_RETRY_NS:RETRY_NS;}
    private static synchronized void noteExplorerFailure(NativeSession session,ArtRequest req,int code){
        if(!explorerArt(req.art)||session==null||session!=nativeSession||
           (hudScoped(req.art)&&req.hudGeneration!=explorerHudGeneration))return;
        if(code==0)explorerFailures.remove(req.key);else explorerFailures.put(req.key,code);
    }
    private static String explorerReadState(GameArt art,String identity,boolean ready){
        if(ready)return "OK";
        Integer failure=explorerFailures.get(nativeKey(art,identity));
        return failure==null?"--":"D"+failure;
    }
    static synchronized String explorerDiagnostic(){
        String bridge=bridgeEnabled?(startedEpoch!=0&&startedEpoch==bridgeEpoch?"OK":"--"):"OFF";
        return "Explorer: bridge="+bridge+
            " / icon="+explorerReadState(GameArt.EXPLORER_DEVICE,"map-device",CACHE.get(nativeKey(GameArt.EXPLORER_DEVICE,"map-device"))!=null)+
            " / bg-off="+explorerReadState(GameArt.EXPLORER_BACKGROUND,"map-off",CACHE.get(nativeKey(GameArt.EXPLORER_BACKGROUND,"map-off"))!=null)+
            " / bg-on="+explorerReadState(GameArt.EXPLORER_BACKGROUND,"map-on",CACHE.get(nativeKey(GameArt.EXPLORER_BACKGROUND,"map-on"))!=null)+
            " / layout="+explorerReadState(GameArt.EXPLORER_LAYOUT,"map-layout",explorerLayout!=null);
    }
    private static void offer(GameArt art,String identity){
        if(!bridgeEnabled||nativeSession==null||(hudScoped(art)&&!explorerHudVisible))return;
        ArtRequest req=requestFor(art,identity);if(req==null)return;
        long now=System.nanoTime();Long until=retry.get(req.key);
        if(until!=null&&now-until<0)return;
        if(pending.containsKey(req.key)||(inFlight!=null&&inFlight.key.equals(req.key)))return;
        if(pending.size()<MAX_PENDING)pending.put(req.key,req);
    }
    private static void cooldown(ArtRequest req,long duration){
        retry.remove(req.key);retry.put(req.key,System.nanoTime()+duration);
        while(retry.size()>256)retry.remove(retry.keySet().iterator().next());
    }

    /** Called from the production transport worker, never from a view. */
    static synchronized void startNativeBridge(){
        if(bridgeEnabled||(bridgeRetryAfterNs!=0&&System.nanoTime()-bridgeRetryAfterNs<0))return;
        bridgeRetryAfterNs=0;bridgeEnabled=true;resetNativeBridge();
    }
    static synchronized void resetNativeBridge(){
        if(!bridgeEnabled)return;
        pending.clear();retry.clear();inFlight=null;flightDeadline=0;
        if(++bridgeEpoch<=0)bridgeEpoch=1;
        beginNativeSession();
    }
    static void stopNativeBridge(){
        final long previous;
        synchronized(PgsAssetManager.class){
            previous=startedEpoch;startedEpoch=0;bridgeEnabled=false;
            pending.clear();retry.clear();inFlight=null;flightDeadline=0;
            endNativeSession(nativeSession);
        }
        if(previous!=0)try{nativeArtworkReset(previous);}catch(RuntimeException|LinkageError ignored){}
    }
    private static void deferNativeBridge(){
        synchronized(PgsAssetManager.class){bridgeRetryAfterNs=System.nanoTime()+EXPLORER_RETRY_NS;}
        stopNativeBridge();
    }
    static void pumpNativeBridge(){
        long epoch,previous;NativeSession session;ArtRequest flight;
        synchronized(PgsAssetManager.class){
            if(!bridgeEnabled)return;
            epoch=bridgeEpoch;previous=startedEpoch;session=nativeSession;flight=inFlight;
        }
        try{
            if(previous!=epoch){
                if(previous!=0)nativeArtworkReset(previous);
                if(!nativeArtworkStart(epoch)){deferNativeBridge();return;}
                synchronized(PgsAssetManager.class){
                    if(bridgeEpoch!=epoch||!bridgeEnabled){nativeArtworkReset(epoch);return;}
                    startedEpoch=epoch;
                }
            }
            if(flight!=null){
                byte[] packet=nativeArtworkPoll(epoch);
                synchronized(PgsAssetManager.class){
                    if(bridgeEpoch!=epoch||!bridgeEnabled||inFlight!=flight)return;
                    if(packet==null){
                        if(System.nanoTime()-flightDeadline<0)return;
                        // Lost/unavailable worker: discard the old mailbox epoch.
                        noteExplorerFailure(session,flight,91);
                        if(!hudScoped(flight.art)||flight.hudGeneration==explorerHudGeneration)cooldown(flight,artworkRetryDelay(flight.art));
                        inFlight=null;flightDeadline=0;
                        if(++bridgeEpoch<=0)bridgeEpoch=1;
                        return;
                    }
                    inFlight=null;flightDeadline=0;
                }
                boolean ok=acceptPacket(session,flight,packet);
                synchronized(PgsAssetManager.class){
                    if(bridgeEpoch==epoch&&bridgeEnabled&&(!hudScoped(flight.art)||flight.hudGeneration==explorerHudGeneration))cooldown(flight,ok?2_000_000_000L:artworkRetryDelay(flight.art));
                }
                return;
            }
            ArtRequest req;
            synchronized(PgsAssetManager.class){
                if(bridgeEpoch!=epoch||!bridgeEnabled||pending.isEmpty())return;
                req=pending.values().iterator().next();pending.remove(req.key);
                if(CACHE.get(req.key)!=null)return;
                Long until=retry.get(req.key);
                if(until!=null&&System.nanoTime()-until<0)return;
                inFlight=req;flightDeadline=System.nanoTime()+5_000_000_000L;
            }
            boolean accepted=nativeArtworkSubmit(epoch,req.kind,req.id,req.flags,req.name);
            synchronized(PgsAssetManager.class){
                if(bridgeEpoch!=epoch||!bridgeEnabled)return;
                if(!accepted&&inFlight==req){inFlight=null;flightDeadline=0;noteExplorerFailure(session,req,92);if(!hudScoped(req.art)||req.hudGeneration==explorerHudGeneration)cooldown(req,artworkRetryDelay(req.art));}
            }
        }catch(RuntimeException|LinkageError|OutOfMemoryError unavailable){
            // Optional visual provider, not a gameplay transport failure. Retry with a bounded delay.
            deferNativeBridge();
        }
    }
    private static boolean acceptPacket(NativeSession session,ArtRequest req,byte[] packet){
        noteExplorerFailure(session,req,90);
        boolean ok=decodePacket(session,req,packet);
        if(ok)noteExplorerFailure(session,req,0);
        return ok;
    }
    private static boolean explorerFailureStage(GameArt art,int code){
        if(!explorerArt(art)||code<1)return false;
        if(code<=16)return true;
        if(art==GameArt.EXPLORER_DEVICE)return code<=23;
        return (art==GameArt.EXPLORER_BACKGROUND||art==GameArt.EXPLORER_LAYOUT||art==GameArt.EXPLORER_BADGE)&&code>=24&&code<=29;
    }
    private static boolean decodePacket(NativeSession session,ArtRequest req,byte[] packet){
        if(packet.length<NATIVE_HEADER||packet.length>MAX_NATIVE_BYTES+NATIVE_HEADER+MAX_NATIVE_NAME)return false;
        ByteBuffer b=ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN);
        if(b.getInt()!=0x32524150||b.getInt()!=req.kind||b.getInt()!=req.id||b.getInt()!=req.flags)return false;
        int w=b.getInt(),h=b.getInt(),nameSize=b.getInt();
        if(nameSize<0||nameSize>MAX_NATIVE_NAME||nameSize!=req.name.length()||b.remaining()<nameSize)return false;
        for(int i=0;i<nameSize;i++)if((b.get()&255)!=req.name.charAt(i))return false;
        // A zero-width, payload-free frame is an unavailable result, never pixels.
        // The native worker uses its height slot for a bounded failure stage only on Explorer routes.
        if(w==0&&explorerFailureStage(req.art,h)&&!b.hasRemaining()){
            noteExplorerFailure(session,req,h);return false;
        }
        if(req.art==GameArt.EXPLORER_TARGET_ART){
            ExplorerTargetArt marker=ExplorerTargetArt.decode(w,h,b);
            synchronized(PgsAssetManager.class){
                if(session==null||session!=nativeSession||marker==null||!explorerHudVisible||req.hudGeneration!=explorerHudGeneration)return false;
                // Keep a coherent snapshot, never mix geometry from unrelated
                // captures or discard a verified optional layer on a static reply.
                ExplorerTargetArt previous=explorerTargetArt;
                if(previous==null||!previous.matches(w,h)||
                   ((previous.radial==null||marker.radial!=null)&&(!previous.hasAnchor||marker.hasAnchor)&&(!previous.canRotate||marker.canRotate))){
                    explorerTargetArt=marker;nativeRevision++;
                }
                return true;
            }
        }
        if(req.art==GameArt.EXPLORER_LAYOUT){
            ExplorerLayout layout=ExplorerLayout.decode(w,h,b,System.nanoTime());
            synchronized(PgsAssetManager.class){
                if(session==null||session!=nativeSession||layout==null||!explorerHudVisible||req.hudGeneration!=explorerHudGeneration)return false;
                explorerLayout=layout;return true;
            }
        }
        if(req.art==GameArt.EXPLORER_BADGE){
            ExplorerBadge badge=ExplorerBadge.decode(w,h,b);
            synchronized(PgsAssetManager.class){
                if(session==null||session!=nativeSession||badge==null||!explorerHudVisible||
                   req.hudGeneration!=explorerHudGeneration||req.flags<0||req.flags>2)return false;
                explorerBadges[req.flags]=badge;nativeRevision++;return true;
            }
        }
        if(w<1||h<1||w>MAX_NATIVE_EDGE||h>MAX_NATIVE_EDGE||b.remaining()!=w*h*4)return false;
        byte[] rgba=new byte[b.remaining()];b.get(rgba);
        // A completely transparent device sprite is not evidence of visible art.
        if(req.art==GameArt.EXPLORER_DEVICE){
            boolean visible=false;
            for(int i=3;i<rgba.length;i+=4)if(rgba[i]!=0){visible=true;break;}
            if(!visible){noteExplorerFailure(session,req,30);return false;}
        }
        return publishNativePixels(session,req.art,req.identity,w,h,true,rgba);
    }
    private static native boolean nativeArtworkStart(long epoch);
    private static native boolean nativeArtworkSubmit(long epoch,int kind,int id,int flags,String name);
    private static native byte[] nativeArtworkPoll(long epoch);
    private static native void nativeArtworkReset(long epoch);
    private static native boolean nativeExplorerHandoff(long epoch,boolean wanted,int w,int h,float l,float t,float r,float b,boolean pulse);
    private static native boolean nativeExplorerOutcome(long epoch,long serial,long sampled,String text,int kind,boolean success);
    static synchronized boolean explorerOutcome(long serial,long sampled,String text,int kind,boolean success){
        if(!bridgeEnabled||!explorerHudVisible||startedEpoch==0||startedEpoch!=bridgeEpoch||serial<=0||sampled<=0||(kind!=1&&kind!=2)||text==null||text.isEmpty()||text.length()>120)return false;
        try{return nativeExplorerOutcome(startedEpoch,serial,sampled,text,kind,success);}
        catch(RuntimeException|LinkageError unavailable){return false;}
    }
    // Only a tiny synchronized intent/ack exchange, never a Unity call from UI.
    static synchronized boolean explorerHandoff(ExplorerLayout layout){return explorerHandoff(layout,false);}
    static synchronized boolean explorerHandoff(ExplorerLayout layout,boolean pulse){
        if(!bridgeEnabled||startedEpoch==0||startedEpoch!=bridgeEpoch)return false;
        boolean wanted=layout!=null&&explorerHudVisible;
        try{return nativeExplorerHandoff(startedEpoch,wanted,wanted?layout.width:0,wanted?layout.height:0,
            wanted?layout.left:0,wanted?layout.top:0,wanted?layout.right:0,wanted?layout.bottom:0,wanted&&pulse);}
        catch(RuntimeException|LinkageError unavailable){return false;}
    }

    /** The trusted adapter owns the token and must end it on version/session change. */
    static synchronized NativeSession beginNativeSession() {
        clearNative();
        nativeSession = new NativeSession();
        nativeRevision++;
        return nativeSession;
    }

    static synchronized void endNativeSession(NativeSession session) {
        if (session == null || session != nativeSession) return;
        nativeSession = null;
        clearNative();
        nativeRevision++;
    }

    private static void clearNative() {
        explorerFailures.clear();
        explorerLayout=null;explorerTargetArt=null;explorerHudGeneration++;java.util.Arrays.fill(explorerBadges,null);
        for (String key : CACHE.snapshot().keySet())
            if (key.startsWith(NATIVE_PREFIX)) CACHE.remove(key);
    }

    static synchronized long nativeRevision() { return nativeRevision; }

    private static String nativeKey(GameArt kind, String identity) {
        if (kind == null || identity == null || identity.length() > 128 ||
            !identity.matches("[A-Za-z0-9_-]+")) return null;
        if (kind == GameArt.EXPLORER_DEVICE && !"map-device".equals(identity)) return null;
        if (kind == GameArt.EXPLORER_LAYOUT && !"map-layout".equals(identity)) return null;
        if (kind == GameArt.EXPLORER_BADGE && badgeState(identity)<0) return null;
        if (kind == GameArt.EXPLORER_TARGET_ART && !"soft-marker-base".equals(identity)) return null;
        if (kind == GameArt.EXPLORER_BACKGROUND && !"map-on".equals(identity) && !"map-off".equals(identity)) return null;
        if (kind == GameArt.ITEM || kind == GameArt.SPECIES_BASE) {
            try {
                int id = Integer.parseInt(identity);
                if (id <= 0 || !Integer.toString(id).equals(identity) ||
                    (kind == GameArt.SPECIES_BASE && id > MAX_DEX)) return null;
            } catch (NumberFormatException invalid) { return null; }
        }
        return NATIVE_PREFIX + kind.name() + ":" + identity;
    }

    /**
     * Accept only exact identities and bounded, immutable ARGB pixel snapshots.
     * The adapter must never recycle a published bitmap or reuse the token for
     * another game version/session. Nothing is persisted or sent over the network.
     */
    static synchronized boolean publishNativeArt(NativeSession session, GameArt kind,
                                                 String identity, Bitmap bitmap) {
        String key = nativeKey(kind, identity);
        if (session == null || session != nativeSession || hudScoped(kind) || key == null || bitmap == null ||
            bitmap.isRecycled() || bitmap.isMutable() || bitmap.getConfig() != Bitmap.Config.ARGB_8888 ||
            bitmap.getWidth() < 1 || bitmap.getHeight() < 1 ||
            bitmap.getWidth() > MAX_NATIVE_EDGE || bitmap.getHeight() > MAX_NATIVE_EDGE ||
            bitmap.getAllocationByteCount() > MAX_NATIVE_BYTES) return false;
        Bitmap previous = CACHE.get(key);
        if (previous != bitmap) {
            CACHE.put(key, bitmap);
            nativeRevision++;
        }
        return true;
    }

    /**
     * Boundary for the owner-thread native adapter. Accepts only a cropped,
     * unrotated RGBA8888 snapshot with straight alpha (no atlas or Unity pointer).
     * The caller must validate the sprite/texture identity and readability on
     * the game owner thread; conversion runs outside the cache lock.
     */
    static boolean publishNativePixels(NativeSession session, GameArt kind, String identity,
                                       int width, int height, boolean bottomUp, byte[] rgba) {
        synchronized (PgsAssetManager.class) {
            if (session == null || session != nativeSession || nativeKey(kind, identity) == null) return false;
        }
        int[] argb = rgbaToArgb(width, height, bottomUp, rgba);
        if (argb == null) return false;
        try {
            Bitmap bitmap = Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888);
            // A reset during conversion invalidates this publication.
            return publishNativeArt(session, kind, identity, bitmap);
        } catch (RuntimeException | OutOfMemoryError unavailable) { return false; }
    }

    static int[] rgbaToArgb(int width, int height, boolean bottomUp, byte[] rgba) {
        if (width < 1 || height < 1 || width > MAX_NATIVE_EDGE || height > MAX_NATIVE_EDGE ||
            rgba == null || rgba.length != width * height * 4 || rgba.length > MAX_NATIVE_BYTES) return null;
        int[] out;
        try { out = new int[width * height]; } catch (OutOfMemoryError unavailable) { return null; }
        for (int y=0; y<height; y++) {
            int sourceY = bottomUp ? height-1-y : y;
            for (int x=0; x<width; x++) {
                int p=(sourceY*width+x)*4;
                int alpha=rgba[p+3]&255;
                out[y*width+x] = alpha==0 ? 0 : (alpha<<24)|((rgba[p]&255)<<16)|((rgba[p+1]&255)<<8)|(rgba[p+2]&255);
            }
        }
        return out;
    }

    /** Never blocks on Unity, downloads, reflection or a game RPC. */
    static synchronized Bitmap nativeArt(GameArt kind, String identity) {
        if (nativeSession == null || hudScoped(kind)) return null;
        String key = nativeKey(kind, identity);
        if (key == null) return null;
        Bitmap bitmap = CACHE.get(key);
        if(bitmap==null||bitmap.isRecycled()){offer(kind,identity);return null;}
        return bitmap;
    }

    private static Bitmap prefer(Bitmap nativeBitmap, Context context, String fallback, int sample) {
        return nativeBitmap != null ? nativeBitmap : decode(context, fallback, sample);
    }

    static String berryPath(int id) {
        switch (id) {
            case 701: case 703: case 705: case 706:
                return "pgs/map-icons/berry-" + id + ".png";
            // The packaged artwork predates the current Silver Pinap item ID.
            case 708: return "pgs/map-icons/berry-707.png";
            default: return null;
        }
    }

    static Bitmap berry(Context context, int id) {
        return berryPath(id) == null ? null : item(context, id);
    }

    /** Only exact item IDs with verified fallback artwork; never guess from a label. */
    static Bitmap item(Context context, int id) {
        if (id <= 0) return null;
        String fallback = id == 1401 ? "pgs/map-icons/auto-raid.png" : berryPath(id);
        return prefer(nativeArt(GameArt.ITEM, Integer.toString(id)), context, fallback, 1);
    }

    static Bitmap species(Context context, int dexId) {
        if (dexId < 1 || dexId > MAX_DEX) return null;
        // Base-species artwork only. Do not use this to assert form, gender or shiny.
        return prefer(nativeArt(GameArt.SPECIES_BASE, Integer.toString(dexId)), context,
            "pgs/feed-icons/pokemon/" + dexId + ".png", 1);
    }

    // Typed entry points use actual game identity, not a translated label.
    static Bitmap type(int id,boolean bordered,boolean noBackground){
        return nativeArt(GameArt.TYPE,id+"-"+((bordered?1:0)|(noBackground?2:0)));
    }
    static Bitmap egg(int km,boolean incubated){return nativeArt(incubated?GameArt.INCUBATOR:GameArt.EGG,Integer.toString(km));}
    static Bitmap buddyEmotion(int id){return nativeArt(GameArt.BUDDY,"emotion-"+id);}
    static Bitmap bestBuddy(){return nativeArt(GameArt.BUDDY,"best");}
    static Bitmap souvenir(int id){return nativeArt(GameArt.BUDDY,"souvenir-"+id);}
    static Bitmap gymBadge(int rank){return nativeArt(GameArt.GYM,"badge-"+rank);}
    static Bitmap medal(String key,int rank){return key==null?null:nativeArt(GameArt.MEDAL,rank+"-"+key);}
    static Bitmap questIcon(String key){return nativeArt(GameArt.REWARD,key);}
    static Bitmap effectBanner(int move){return nativeArt(GameArt.EFFECT_FRAME,Integer.toString(move));}
    /** Raw RaidLevel from the verified local game snapshot, never a feed star count. */
    static Bitmap raidEgg(int raidLevel){return raidLevel<=0?null:nativeArt(GameArt.RAID,"egg-"+raidLevel);}

    /** Borrowed, exact native Explorer Gadget map sprite only; not a gameplay state. */
    static Bitmap explorerMapDevice(){return nativeArt(GameArt.EXPLORER_DEVICE,"map-device");}
    static Bitmap explorerMapBackground(boolean on){return nativeArt(GameArt.EXPLORER_BACKGROUND,on?"map-on":"map-off");}
    static synchronized void setExplorerHudVisible(boolean visible){
        if(!visible)explorerHandoff(null);
        if(explorerHudVisible==visible)return;
        explorerHudVisible=visible;explorerHudGeneration++;explorerLayout=null;explorerTargetArt=null;
        String targetKey=nativeKey(GameArt.EXPLORER_TARGET_ART,"soft-marker-base");pending.remove(targetKey);retry.remove(targetKey);
        java.util.Arrays.fill(explorerBadges,null);
        String key=nativeKey(GameArt.EXPLORER_LAYOUT,"map-layout");
        pending.remove(key);retry.remove(key);
        for(int i=0;i<3;i++){String badgeKey=nativeKey(GameArt.EXPLORER_BADGE,badgeIdentity(i));pending.remove(badgeKey);retry.remove(badgeKey);}
        // Never let a packet submitted before a menu transition become the
        // new map's geometry. The shared in-flight worker drains normally.
    }
    static synchronized ExplorerLayout explorerMapLayout(int width,int height){
        if(nativeSession==null||!explorerHudVisible||width<1||height<1)return null;
        long now=System.nanoTime();ExplorerLayout v=explorerLayout;
        if(v==null||!v.fresh(width,height,now)||now-v.received>=LAYOUT_REFRESH_NS)offer(GameArt.EXPLORER_LAYOUT,"map-layout");
        return v!=null&&v.fresh(width,height,now)?v:null;
    }

    // At most three immutable snapshots (256x256 each), scoped to the current HUD.
    static synchronized ExplorerBadge explorerMapBadge(int state,int width,int height){
        String identity=badgeIdentity(state);
        if(nativeSession==null||!explorerHudVisible||identity==null||width<1||height<1)return null;
        ExplorerBadge badge=explorerBadges[state];
        if(badge!=null&&badge.matches(width,height))return badge;
        offer(GameArt.EXPLORER_BADGE,identity);return null;
    }

    static synchronized ExplorerTargetArt explorerTargetArt(int width,int height){
        if(nativeSession==null||!explorerHudVisible||width<1||height<1)return null;
        if(explorerTargetArt!=null&&explorerTargetArt.matches(width,height)){
            if(explorerTargetArt.radial==null||!explorerTargetArt.hasAnchor||!explorerTargetArt.canRotate)offer(GameArt.EXPLORER_TARGET_ART,"soft-marker-base");
            return explorerTargetArt;
        }
        offer(GameArt.EXPLORER_TARGET_ART,"soft-marker-base");return null;
    }

    /** Even if no artwork ever arrives, visible controls can retry after queue pressure/cooldown. */
    static boolean refreshDue(long previousRevision,long currentRevision,long nextRefresh,long now){
        return previousRevision!=currentRevision||now-nextRefresh>=0;
    }

    /** Only existing game-art identities, never arbitrary PGS/custom filenames. */
    static Bitmap gameMapIcon(Context context, String name) {
        if (name == null) return null;
        GameArt kind;
        switch (name) {
            case "stop.png": kind = GameArt.MAP_OBJECT; break;
            case "gym.png": kind = GameArt.GYM; break;
            case "team-blue.png": case "team-red.png": case "team-yellow.png":
                kind = GameArt.TEAM; break;
            case "raid-normal.png": case "raid-rare.png": case "raid-legendary.png":
            case "raid-primal.png": case "raid-ultra.png": case "raid-shadow.png":
            case "raid-active.png": case "raid-mega-active.png": case "raid-primal-active.png":
            case "raid-shadow-active.png": kind = GameArt.RAID; break;
            default: return mapIcon(context, name);
        }
        return prefer(nativeArt(kind, name.substring(0, name.length()-4)), context,
            "pgs/map-icons/" + name, 1);
    }

    /** PGS-owned/personalized art and explicitly retained packaged art. */
    static Bitmap mapIcon(Context context, String name) {
        return mapIcon(context, name, 1);
    }

    static Bitmap mapIcon(Context context, String name, int sample) {
        if (name == null || !name.matches("[A-Za-z0-9_-]+\\.png")) return null;
        return decode(context, "pgs/map-icons/" + name, sample);
    }

    private static synchronized Bitmap decode(Context context, String path, int sample) {
        if (context == null || path == null || sample < 1 || sample > 16) return null;
        // The process may initialize its Root payload after an earlier APK asset lookup.
        final String source = PgAssets.rooted() ? "root:" : "apk:";
        final String key = source + sample + ":" + path;
        Bitmap cached = CACHE.get(key);
        if (cached != null) return cached == MISSING ? null : cached;
        Bitmap bitmap = null;
        try (InputStream in = PgAssets.open(context, path)) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            options.inSampleSize = sample;
            bitmap = BitmapFactory.decodeStream(in, null, options);
        } catch (Exception ignored) {
            // An unavailable resource must not change any menu or gameplay action.
        }
        CACHE.put(key, bitmap != null ? bitmap : MISSING);
        return bitmap;
    }
}
