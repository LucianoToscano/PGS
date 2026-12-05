"""Host fixture for the actual artwork resolver; no game data or network."""
from pathlib import Path
import subprocess
import tempfile
import unittest

from test_control_java import java_tools

ROOT = Path(__file__).resolve().parents[1]


class AssetManagerJavaTests(unittest.TestCase):
    def test_explorer_legacy_toggle_removed(self):
        pad = (ROOT/'src/dev/pgs/Pad.java').read_text(encoding='utf-8')
        toggle = pad.split('class VgpToggle extends View', 1)[1].split('class VgpBadge extends View', 1)[0]
        self.assertNotIn('drawRoundRect', toggle)
        self.assertNotIn('vgpActivity', pad)
        self.assertIn('explorerMapDevice()', toggle)
        self.assertNotIn('VGP+ !', toggle)
        self.assertNotIn('drawText(', toggle)
        self.assertIn('return hasNativeSlot() && super.dispatchTouchEvent(event)', toggle)
        self.assertIn('OverlayDrag.attach(overlays,vgpToggle,"vgp")', pad)
        for name in ('vgp-connected.png', 'vgp-disconnected.png'):
            self.assertNotIn(name, pad)
            self.assertFalse((ROOT/'assets/map-icons'/name).exists())
            self.assertNotIn(name, (ROOT/'assets/map-icons/provenance.json').read_text(encoding='utf-8'))

    def test_asset_identity_cache_and_fallback(self):
        compiler, runtime = java_tools()
        fixtures = {
            "android/content/Context.java": """package android.content;
public class Context {}""",
            "android/graphics/Bitmap.java": """package android.graphics;
public class Bitmap {
  public enum Config { ALPHA_8, ARGB_8888 }
  private final int width,height; private final Config config; private final boolean mutable;
  private boolean recycled;
  public Bitmap() { this(16,16,Config.ARGB_8888,false); }
  public Bitmap(int w,int h,Config c,boolean m) { width=w;height=h;config=c;mutable=m; }
  public static Bitmap createBitmap(int w,int h,Config c) { return new Bitmap(w,h,c,true); }
  public static Bitmap createBitmap(int[] colors,int w,int h,Config c) { return new Bitmap(w,h,c,false); }
  public int getAllocationByteCount() { return width*height*4; }
  public int getWidth() { return width; }
  public int getHeight() { return height; }
  public boolean isMutable() { return mutable; }
  public boolean isRecycled() { return recycled; }
  public Config getConfig() { return config; }
  public void recycle() { recycled=true; }
}""",
            "android/graphics/BitmapFactory.java": """package android.graphics;
import java.io.InputStream;
public class BitmapFactory {
  public static class Options { public Bitmap.Config inPreferredConfig; public int inSampleSize; }
  public static Bitmap decodeStream(InputStream in,Object padding,Options opts) { return new Bitmap(); }
}""",
            "android/util/LruCache.java": """package android.util;
import java.util.LinkedHashMap;
public class LruCache<K,V> {
  private final LinkedHashMap<K,V> map = new LinkedHashMap<>(16,0.75f,true);
  private final int max; private int size;
  public LruCache(int max) { this.max=max; }
  protected int sizeOf(K key,V value) { return 1; }
  public V get(K key) { return map.get(key); }
  public java.util.Map<K,V> snapshot() { return new LinkedHashMap<>(map); }
  public V remove(K key) { V old=map.remove(key); if(old!=null)size-=sizeOf(key,old); return old; }
  public V put(K key,V value) {
    V old=map.put(key,value); size+=sizeOf(key,value);
    if(old!=null)size-=sizeOf(key,old);
    while(size>max){
      K first=map.keySet().iterator().next();
      size-=sizeOf(first,map.remove(first));
    }
    return old;
  }
}""",
            "dev/pgs/PgAssets.java": """package dev.pgs;
import android.content.Context;
import java.io.*;
public class PgAssets {
  static boolean root; static int opens; static String last;
  public static boolean rooted(){ return root; }
  public static InputStream open(Context context,String path)throws IOException {
    opens++; last=path;
    if(path.endsWith("missing.png"))throw new FileNotFoundException(path);
    return new ByteArrayInputStream(new byte[]{1});
  }
}""",
            "dev/pgs/AssetManagerTest.java": """package dev.pgs;
import android.content.Context;
import android.graphics.Bitmap;
public class AssetManagerTest {
  static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
  public static void main(String[] args) throws Exception {
    Context c=new Context();
    check(PgsAssetManager.berryPath(708).endsWith("berry-707.png"),"Silver Pinap mapping");
    check(PgsAssetManager.berryPath(707)==null,"Do not reinterpret unrelated item ID");
    check(PgsAssetManager.item(c,1)==null,"Unverified item retains fallback");
    check(PgsAssetManager.item(c,1402)==null,"Do not substitute a free ticket for a premium pass");
    check(PgsAssetManager.species(c,0)==null && PgsAssetManager.species(c,1026)==null,"Bounded species");
    check(PgsAssetManager.mapIcon(c,"../unknown.png")==null,"Reject path traversal");
    check(PgAssets.opens==0,"Invalid identities never load");
    Bitmap b=PgsAssetManager.berry(c,701);
    check(b!=null && PgsAssetManager.item(c,701)==b,"Share berry and item");
    check(PgsAssetManager.mapIcon(c,"berry-701.png")==b && PgAssets.opens==1,"Share map art");
    check(PgsAssetManager.mapIcon(c,"berry-701.png",8)!=b,"Keep sample sizes separate");
    check(PgsAssetManager.item(c,1401)==PgsAssetManager.mapIcon(c,"auto-raid.png"),"Exact free raid ticket");
    check(PgsAssetManager.mapIcon(c,"missing.png")==null,"Missing stays missing");
    int opens=PgAssets.opens;
    check(PgsAssetManager.mapIcon(c,"missing.png")==null && PgAssets.opens==opens,"Negative cache");
    PgAssets.root=true;
    check(PgsAssetManager.berry(c,701)!=b,"Separate Root and APK sources");
    check(PgsAssetManager.species(c,25)!=null && PgAssets.last.endsWith("/25.png"),"Exact dex key");
    for(int i=0;i<1600;i++)PgsAssetManager.mapIcon(c,"fixture-"+i+".png");
    opens=PgAssets.opens;
    PgsAssetManager.berry(c,701);
    check(PgAssets.opens==opens+1,"Bounded cache evicts old entry");
    Bitmap stock=PgsAssetManager.berry(c,701);
    Bitmap custom=PgsAssetManager.mapIcon(c,"routes.png");
    long revision=PgsAssetManager.nativeRevision();
    PgsAssetManager.NativeSession session=PgsAssetManager.beginNativeSession();
    check(PgsAssetManager.nativeRevision()>revision,"Session change invalidates UI");
    Bitmap real=new Bitmap();
    check(!PgsAssetManager.publishNativeArt(null,PgsAssetManager.GameArt.ITEM,"701",real),"Reject missing session");
    check(!PgsAssetManager.publishNativeArt(session,PgsAssetManager.GameArt.ITEM,"0701",real),"Reject noncanonical ID");
    check(!PgsAssetManager.publishNativeArt(session,PgsAssetManager.GameArt.ITEM,"0",real),"Reject zero ID");
    check(!PgsAssetManager.publishNativeArt(session,PgsAssetManager.GameArt.ITEM,"../701",real),"Reject unsafe identity");
    check(!PgsAssetManager.publishNativeArt(session,PgsAssetManager.GameArt.ITEM,"701",Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888)),"Reject mutable pixels");
    check(!PgsAssetManager.publishNativeArt(session,PgsAssetManager.GameArt.ITEM,"701",new Bitmap(513,16,Bitmap.Config.ARGB_8888,false)),"Bound dimensions");
    check(!PgsAssetManager.publishNativeArt(session,PgsAssetManager.GameArt.ITEM,"701",new Bitmap(16,16,Bitmap.Config.ALPHA_8,false)),"Require RGBA artwork");
    Bitmap recycled=new Bitmap();recycled.recycle();
    check(!PgsAssetManager.publishNativeArt(session,PgsAssetManager.GameArt.ITEM,"701",recycled),"Reject recycled art");
    check(PgsAssetManager.publishNativeArt(session,PgsAssetManager.GameArt.ITEM,"701",real),"Accept exact immutable artwork");
    check(PgsAssetManager.item(c,701)==real && PgsAssetManager.berry(c,701)==real,"Native item takes precedence");
    check(PgsAssetManager.mapIcon(c,"berry-701.png")==stock,"Packaged artwork remains separate");
    Bitmap ball=new Bitmap();
    check(PgsAssetManager.publishNativeArt(session,PgsAssetManager.GameArt.ITEM,"1",ball),"Accept item without packaged fallback");
    check(PgsAssetManager.item(c,1)==ball,"Native ball needs no PNG");
    byte[] rgba={(byte)255,0,0,(byte)255, 0,(byte)255,0,(byte)128, 1,2,3,0, 0,0,(byte)255,(byte)255};
    int[] top=PgsAssetManager.rgbaToArgb(2,2,false,rgba), flipped=PgsAssetManager.rgbaToArgb(2,2,true,rgba);
    check(top[0]==0xffff0000 && top[1]==0x8000ff00 && top[2]==0 && top[3]==0xff0000ff,"RGBA and alpha");
    check(flipped[0]==0 && flipped[1]==0xff0000ff && flipped[2]==0xffff0000 && flipped[3]==0x8000ff00,"Unity row orientation");
    check(PgsAssetManager.rgbaToArgb(2,2,false,new byte[15])==null,"Reject truncated image");
    check(PgsAssetManager.rgbaToArgb(Integer.MAX_VALUE,2,false,rgba)==null,"Reject oversized image");
    check(PgsAssetManager.publishNativePixels(session,PgsAssetManager.GameArt.ITEM,"2",2,2,true,rgba),"Publish pixels without a packaged asset");
    check(PgsAssetManager.item(c,2)!=null,"Pixel snapshot available to item renderer");
    check(PgsAssetManager.publishNativeArt(session,PgsAssetManager.GameArt.SPECIES_VARIANT,"25-form-1",real),"Separate exact variant");
    check(PgsAssetManager.species(c,25)!=real,"Variant never substitutes base species");
    Bitmap gym=new Bitmap();
    check(PgsAssetManager.publishNativeArt(session,PgsAssetManager.GameArt.GYM,"gym",gym),"Accept verified gym art");
    check(PgsAssetManager.gameMapIcon(c,"gym.png")==gym,"Game map icon prefers native");
    check(PgsAssetManager.publishNativeArt(session,PgsAssetManager.GameArt.MAP_OBJECT,"routes",real),"Publish game artwork");
    check(PgsAssetManager.gameMapIcon(c,"routes.png")==custom,"PGS/custom route icon remains protected");
    PgsAssetManager.NativeSession next=PgsAssetManager.beginNativeSession();
    check(PgsAssetManager.berry(c,701)==stock && PgsAssetManager.item(c,1)==null,"No stale native art after session change");
    check(!PgsAssetManager.publishNativeArt(session,PgsAssetManager.GameArt.ITEM,"701",real),"Reject late result");
    check(!PgsAssetManager.publishNativePixels(session,PgsAssetManager.GameArt.ITEM,"2",2,2,true,rgba),"Reject late pixel result");
    PgsAssetManager.endNativeSession(session);
    check(PgsAssetManager.publishNativeArt(next,PgsAssetManager.GameArt.ITEM,"701",real),"Old session cannot end current session");
    java.lang.reflect.Method request=PgsAssetManager.class.getDeclaredMethod("requestFor",PgsAssetManager.GameArt.class,String.class);
    request.setAccessible(true);
    Object req=request.invoke(null,PgsAssetManager.GameArt.ITEM,"2");
    check(req!=null,"Native item route");
    check(request.invoke(null,PgsAssetManager.GameArt.TYPE,"18-3")!=null,"Exact type style");
    check(request.invoke(null,PgsAssetManager.GameArt.TYPE,"19-3")==null,"Invalid type");
    check(request.invoke(null,PgsAssetManager.GameArt.BUDDY,"emotion-4")!=null,"Emotion route");
    check(request.invoke(null,PgsAssetManager.GameArt.SPECIES_VARIANT,"25-form-1")==null,"No guessed variants");
    java.lang.reflect.Method accept=PgsAssetManager.class.getDeclaredMethod("acceptPacket",PgsAssetManager.NativeSession.class,req.getClass(),byte[].class);
    accept.setAccessible(true);
    byte[] packet=java.nio.ByteBuffer.allocate(32).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        .putInt(0x32524150).putInt(1).putInt(2).putInt(0).putInt(1).putInt(1).putInt(0)
        .put(new byte[]{1,2,3,(byte)255}).array();
    check((Boolean)accept.invoke(null,next,req,packet),"Native packet reaches exact item");
    check(PgsAssetManager.item(c,2)!=null,"Native packet rendered");
    check(!(Boolean)accept.invoke(null,session,req,packet),"Stale epoch rejected");
    packet[8]=3;
    check(!(Boolean)accept.invoke(null,next,req,packet),"Wrong item rejected");
    check(!(Boolean)accept.invoke(null,next,req,new byte[23]),"Truncated header rejected");
    Object named=request.invoke(null,PgsAssetManager.GameArt.REWARD,"Quest_A");
    Object wrongNamed=request.invoke(null,PgsAssetManager.GameArt.REWARD,"Quest_B");
    byte[] namedPacket=java.nio.ByteBuffer.allocate(28+7+4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        .putInt(0x32524150).putInt(10).putInt(0).putInt(0).putInt(1).putInt(1).putInt(7)
        .put("Quest_A".getBytes(java.nio.charset.StandardCharsets.US_ASCII)).put(new byte[]{1,2,3,(byte)255}).array();
    check((Boolean)accept.invoke(null,next,named,namedPacket),"Named native sprite");
    check(!(Boolean)accept.invoke(null,next,wrongNamed,namedPacket),"No cross-name sprite substitution");
    namedPacket[24]=(byte)127;
    check(!(Boolean)accept.invoke(null,next,named,namedPacket),"Bad name length rejected");
    check(request.invoke(null,PgsAssetManager.GameArt.RAID,"egg-5")!=null,"Local raid egg enum");
    check(request.invoke(null,PgsAssetManager.GameArt.RAID,"egg-05")==null,"Noncanonical raid level");
    check(request.invoke(null,PgsAssetManager.GameArt.RAID,"raid-active")==null,"No guessed active raid");
    check(PgsAssetManager.refreshDue(3,4,1000,0),"Immediate revision refresh");
    check(!PgsAssetManager.refreshDue(3,3,1000,999),"Throttle repeated artwork requests");
    check(PgsAssetManager.refreshDue(3,3,1000,1000),"Retry even without successful publication");
    check(PgsAssetManager.artworkRetryDelay(PgsAssetManager.GameArt.ITEM)==60_000_000_000L,"Ordinary retry unchanged");
    check(PgsAssetManager.artworkRetryDelay(PgsAssetManager.GameArt.EXPLORER_DEVICE)==5_000_000_000L,"Explorer device retry bounded");
    check(PgsAssetManager.artworkRetryDelay(PgsAssetManager.GameArt.EXPLORER_BACKGROUND)==5_000_000_000L,"Explorer background retry bounded");
    Object device=request.invoke(null,PgsAssetManager.GameArt.EXPLORER_DEVICE,"map-device");
    byte[] guid="37d25b9bd408745ed91fcecaa87e51c0".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    byte[] unreadable=java.nio.ByteBuffer.allocate(28+guid.length).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        .putInt(0x32524150).putInt(14).putInt(0).putInt(0).putInt(0).putInt(10).putInt(guid.length).put(guid).array();
    check(!(Boolean)accept.invoke(null,next,device,unreadable),"Failure frame cannot publish pixels");
    check(PgsAssetManager.explorerDiagnostic().contains("icon=D10"),"Specific failure stage retained");
    unreadable[20]=19;
    check(!(Boolean)accept.invoke(null,next,device,unreadable),"Generic binding unavailable cannot publish pixels");
    check(PgsAssetManager.explorerDiagnostic().contains("icon=D19"),"Direct loader binding stage retained");
    for(int stage=21;stage<=23;stage++){
      unreadable[20]=(byte)stage;
      check(!(Boolean)accept.invoke(null,next,device,unreadable),"Unavailable original address cannot publish pixels");
      check(PgsAssetManager.explorerDiagnostic().contains("icon=D"+stage),"Address failure stage retained");
    }
    unreadable[20]=24;
    check(!(Boolean)accept.invoke(null,next,device,unreadable),"Invalid device failure code rejected");
    check(PgsAssetManager.explorerDiagnostic().contains("icon=D90"),"Invalid stage reported as invalid frame");
    unreadable[20]=10;
    check(!(Boolean)accept.invoke(null,session,device,unreadable),"Stale failure rejected");
    check(PgsAssetManager.explorerDiagnostic().contains("icon=D90"),"Stale failure cannot replace current diagnostic");
    byte[] devicePacket=java.nio.ByteBuffer.allocate(32+guid.length).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        .putInt(0x32524150).putInt(14).putInt(0).putInt(0).putInt(1).putInt(1).putInt(guid.length).put(guid)
        .put(new byte[]{1,2,3,(byte)255}).array();
    byte[] wrongGuid=devicePacket.clone();wrongGuid[28]=(byte)'0';
    check(!(Boolean)accept.invoke(null,next,device,wrongGuid),"Different original asset GUID rejected");
    byte[] transparent=devicePacket.clone();transparent[transparent.length-1]=0;
    check(!(Boolean)accept.invoke(null,next,device,transparent),"Transparent device frame is not success");
    check(PgsAssetManager.explorerDiagnostic().contains("icon=D30"),"Transparent frame diagnostic");
    check((Boolean)accept.invoke(null,next,device,devicePacket),"Verified device pixels accepted");
    check(PgsAssetManager.explorerDiagnostic().contains("icon=OK"),"Successful receipt replaces failure");
    PgsAssetManager.setExplorerHudVisible(true);
    Object geometry=request.invoke(null,PgsAssetManager.GameArt.EXPLORER_LAYOUT,"map-layout");
    check(geometry!=null&&request.invoke(null,PgsAssetManager.GameArt.EXPLORER_LAYOUT,"guess")==null,"Exact native layout route");
    for(int stage=24;stage<=29;stage++){
      byte[] discovery=java.nio.ByteBuffer.allocate(28).order(java.nio.ByteOrder.LITTLE_ENDIAN)
          .putInt(0x32524150).putInt(16).putInt(0).putInt(0).putInt(0).putInt(stage).putInt(0).array();
      check(!(Boolean)accept.invoke(null,next,geometry,discovery),"Discovery failure cannot publish layout");
      check(PgsAssetManager.explorerDiagnostic().contains("layout=D"+stage),"Discovery stage retained");
    }
    byte[] layoutPacket=java.nio.ByteBuffer.allocate(60).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        .putInt(0x32524150).putInt(16).putInt(0).putInt(0).putInt(740).putInt(1536).putInt(0)
        .putFloat(640).putFloat(120).putFloat(712).putFloat(192)
        .putFloat(649).putFloat(127).putFloat(703).putFloat(184).array();
    check(!((Boolean)accept.invoke(null,session,geometry,layoutPacket)),"Reject stale layout session");
    check((Boolean)accept.invoke(null,next,geometry,layoutPacket),"Decode typed geometry");
    PgsAssetManager.ExplorerLayout layout=PgsAssetManager.explorerMapLayout(740,1536);
    check(layout!=null&&layout.boxWidth()==72&&layout.iconLeft-layout.left==9,"Native proportions");
    check(PgsAssetManager.explorerMapLayout(1536,740)==null,"Reject changed viewport");
    check(!layout.fresh(740,1536,layout.received+8_000_000_000L),"Reject expired geometry");
    PgsAssetManager.setExplorerHudVisible(false);
    check(PgsAssetManager.explorerMapLayout(740,1536)==null,"Hide invalidates geometry immediately");
    check(!(Boolean)accept.invoke(null,next,geometry,layoutPacket),"Reject packet while HUD hidden");
    PgsAssetManager.setExplorerHudVisible(true);
    check(!(Boolean)accept.invoke(null,next,geometry,layoutPacket),"Reject late packet from prior HUD");
    geometry=request.invoke(null,PgsAssetManager.GameArt.EXPLORER_LAYOUT,"map-layout");
    check((Boolean)accept.invoke(null,next,geometry,layoutPacket),"New map requires new layout measurement");
    check(!(Boolean)accept.invoke(null,next,geometry,java.util.Arrays.copyOf(layoutPacket,59)),"Reject truncated geometry");
    java.nio.ByteBuffer.wrap(layoutPacket).order(java.nio.ByteOrder.LITTLE_ENDIAN).putFloat(44,Float.NaN);
    check(!(Boolean)accept.invoke(null,next,geometry,layoutPacket),"Reject NaN geometry");
    check(!PgsAssetManager.publishNativeArt(next,PgsAssetManager.GameArt.EXPLORER_LAYOUT,"map-layout",real),"Geometry is never artwork");
    Object pause=request.invoke(null,PgsAssetManager.GameArt.EXPLORER_BADGE,"pause");
    Object on=request.invoke(null,PgsAssetManager.GameArt.EXPLORER_BADGE,"on");
    check(pause!=null&&on!=null&&request.invoke(null,PgsAssetManager.GameArt.EXPLORER_BADGE,"guess")==null,"Exact badge keys");
    byte[] badgePacket=java.nio.ByteBuffer.allocate(56).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        .putInt(0x32524150).putInt(17).putInt(0).putInt(2).putInt(1).putInt(1).putInt(0)
        .putInt(740).putInt(1536).putFloat(.8f).putFloat(.7f).putFloat(1.15f).putFloat(1.05f)
        .put(new byte[]{1,2,3,(byte)255}).array();
    check((Boolean)accept.invoke(null,next,pause,badgePacket),"Read exact native pause snapshot");
    check(!(Boolean)accept.invoke(null,next,on,badgePacket),"Cannot substitute pause artwork for on");
    PgsAssetManager.ExplorerBadge badge=PgsAssetManager.explorerMapBadge(2,740,1536);
    check(badge!=null&&badge.right>1&&badge.image.getWidth()==1,"Badge can extend past button");
    check(PgsAssetManager.explorerMapBadge(1,740,1536)==null&&PgsAssetManager.explorerMapBadge(2,1536,740)==null,"State and viewport isolation");
    check(!PgsAssetManager.publishNativeArt(next,PgsAssetManager.GameArt.EXPLORER_BADGE,"pause",real),"Badge requires measured geometry");
    check(!(Boolean)accept.invoke(null,next,pause,java.util.Arrays.copyOf(badgePacket,55)),"Reject truncated badge");
    PgsAssetManager.setExplorerHudVisible(false);
    PgsAssetManager.setExplorerHudVisible(true);
    check(PgsAssetManager.explorerMapBadge(2,740,1536)==null,"Clear old HUD badge");
    check(!(Boolean)accept.invoke(null,next,pause,badgePacket),"Reject previous HUD badge packet");
    pause=request.invoke(null,PgsAssetManager.GameArt.EXPLORER_BADGE,"pause");
    check((Boolean)accept.invoke(null,next,pause,badgePacket),"New HUD exact badge");
    java.nio.ByteBuffer.wrap(badgePacket).order(java.nio.ByteOrder.LITTLE_ENDIAN).putFloat(36,Float.NaN);
    check(!(Boolean)accept.invoke(null,next,pause,badgePacket),"Reject invalid badge placement");
    Object marker=request.invoke(null,PgsAssetManager.GameArt.EXPLORER_TARGET_ART,"soft-marker-base");
    check(marker!=null&&request.invoke(null,PgsAssetManager.GameArt.EXPLORER_TARGET_ART,"guess")==null,"Exact target graphic key");
    byte[] markerPacket=java.nio.ByteBuffer.allocate(96).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        .putInt(0x32524150).putInt(18).putInt(0).putInt(0).putInt(740).putInt(1536).putInt(0)
        .putFloat(80).putFloat(90).putInt(2)
        .putFloat(0).putFloat(0).putFloat(1).putFloat(.9f).putInt(1).putInt(1).put(new byte[]{1,2,3,(byte)255})
        .putFloat(.2f).putFloat(.1f).putFloat(.8f).putFloat(1).putInt(1).putInt(1).put(new byte[]{4,5,6,(byte)255}).array();
    check((Boolean)accept.invoke(null,next,marker,markerPacket),"Read two original base layers");
    PgsAssetManager.ExplorerTargetArt target=PgsAssetManager.explorerTargetArt(740,1536);
    check(target!=null&&target.width==80&&target.height==90&&target.center.b==1&&target.radial==null,"Native target dimensions and layer order");
    byte[] timed=java.nio.ByteBuffer.allocate(132).order(java.nio.ByteOrder.LITTLE_ENDIAN).put(markerPacket)
        .putInt(1).putInt(1)
        .putFloat(.125f).putFloat(0).putFloat(.875f).putFloat(60f/90f).putInt(1).putInt(1).put(new byte[]{7,8,9,(byte)255}).array();
    java.nio.ByteBuffer.wrap(timed).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(36,3);
    check((Boolean)accept.invoke(null,next,marker,timed),"Read optional original Radial360 sprite");
    PgsAssetManager.ExplorerTargetArt radial=PgsAssetManager.explorerTargetArt(740,1536);
    check(radial.radial!=null&&radial.startAngle()==0&&radial.sweepAngle(.25f)==90,"Measured fill origin and direction");
    java.nio.ByteBuffer.wrap(timed).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(96,4);
    check(!(Boolean)accept.invoke(null,next,marker,timed),"Reject unsupported fill origin");
    java.nio.ByteBuffer.wrap(timed).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(96,1).putInt(100,2);
    check(!(Boolean)accept.invoke(null,next,marker,timed),"Reject unsupported fill direction");
    java.nio.ByteBuffer.wrap(timed).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(100,0);
    check((Boolean)accept.invoke(null,next,marker,timed),"Counter-clockwise native timer");
    check(PgsAssetManager.explorerTargetArt(740,1536).sweepAngle(.5f)==-180,"Counter-clockwise sweep");
    check(!(Boolean)accept.invoke(null,next,marker,java.util.Arrays.copyOf(timed,131)),"Reject truncated radial");
    check((Boolean)accept.invoke(null,next,marker,markerPacket)&&PgsAssetManager.explorerTargetArt(740,1536).radial!=null,"Static refresh preserves verified optional layer");
    byte[] anchored=java.nio.ByteBuffer.allocate(148).order(java.nio.ByteOrder.LITTLE_ENDIAN).put(timed)
        .putInt(0x314f4547).putFloat(.5f).putFloat(1.2f).putInt(1).array();
    check((Boolean)accept.invoke(null,next,marker,anchored),"Read measured native pivot");
    PgsAssetManager.ExplorerTargetArt measured=PgsAssetManager.explorerTargetArt(740,1536);
    check(measured.hasAnchor&&measured.canRotate&&measured.anchorX==.5f&&measured.anchorY==1.2f,"Preserve exact external pivot");
    java.nio.ByteBuffer.wrap(anchored).order(java.nio.ByteOrder.LITTLE_ENDIAN).putFloat(140,Float.NaN);
    check(!(Boolean)accept.invoke(null,next,marker,anchored),"Reject invalid anchor");
    java.nio.ByteBuffer.wrap(anchored).order(java.nio.ByteOrder.LITTLE_ENDIAN).putFloat(140,1.2f).putInt(144,2);
    check(!(Boolean)accept.invoke(null,next,marker,anchored),"Reject unknown rotation flag");
    check((Boolean)accept.invoke(null,next,marker,markerPacket)&&PgsAssetManager.explorerTargetArt(740,1536).canRotate,"Keep coherent verified geometry");
    check(PgsAssetManager.explorerTargetArt(1536,740)==null,"Reject different viewport");
    check(!(Boolean)accept.invoke(null,next,marker,java.util.Arrays.copyOf(markerPacket,95)),"Reject truncated marker packet");
    check(!PgsAssetManager.publishNativeArt(next,PgsAssetManager.GameArt.EXPLORER_TARGET_ART,"soft-marker-base",real),"Marker requires both layers");
    java.nio.ByteBuffer.wrap(markerPacket).order(java.nio.ByteOrder.LITTLE_ENDIAN).putFloat(40,Float.NaN);
    check(!(Boolean)accept.invoke(null,next,marker,markerPacket),"Reject invalid bounds");
    java.nio.ByteBuffer.wrap(markerPacket).order(java.nio.ByteOrder.LITTLE_ENDIAN).putFloat(40,0);
    PgsAssetManager.setExplorerHudVisible(false);PgsAssetManager.setExplorerHudVisible(true);
    check(PgsAssetManager.explorerTargetArt(740,1536)==null,"Clear old map marker art");
    check(!(Boolean)accept.invoke(null,next,marker,markerPacket),"Reject late map marker art");
    marker=request.invoke(null,PgsAssetManager.GameArt.EXPLORER_TARGET_ART,"soft-marker-base");
    check((Boolean)accept.invoke(null,next,marker,markerPacket),"New map marker art");
    PgsAssetManager.endNativeSession(next);
    check(PgsAssetManager.explorerTargetArt(740,1536)==null,"Clear marker art on session end");
    check(PgsAssetManager.explorerMapBadge(2,740,1536)==null,"Clear badge on session end");
    check(PgsAssetManager.explorerMapLayout(740,1536)==null,"Clear geometry on session end");
    check(PgsAssetManager.berry(c,701)==stock,"Fallback on native shutdown");
  }
}""",
        }
        with tempfile.TemporaryDirectory(prefix="pgs-asset-test-") as directory:
            work = Path(directory)
            sources = [ROOT / "src/dev/pgs/PgsAssetManager.java"]
            for relative, source in fixtures.items():
                target = work / relative
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text(source, encoding="utf-8")
                sources.append(target)
            result = subprocess.run([str(compiler), "-encoding", "UTF-8", "-d", str(work), *map(str, sources)], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([str(runtime), "-cp", str(work), "dev.pgs.AssetManagerTest"], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
