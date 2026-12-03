package dev.pgs;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** Lightweight cartography, not MapLibre Native: render MVT geometry in the existing tile pipeline.
 * Only visible tiles are requested. Source geometry, not an enlarged bitmap, is overzoomed at z15-19.
 * Separate, bounded raw cache; no added images, SDK, JS, account data or native libraries. */
final class MapVectorTileRenderer {
    private static final long TTL=24L*60*60*1000,DISK_LIMIT=16L*1024*1024;
    private static final int MEMORY_LIMIT=6*1024*1024,MAX_FILES=128;
    private final File directory;
    private final boolean dark;
    private final LinkedHashMap<String,MapVectorData.Tile> memory=new LinkedHashMap<>(8,.75f,true);
    private int memoryBytes;
    private volatile boolean closed;
    MapVectorTileRenderer(File directory,boolean dark){this.directory=directory;this.dark=dark;}
    void close(){closed=true;}
    private void checkOpen()throws IOException{if(closed||Thread.currentThread().isInterrupted())throw new IOException("Map closed");}
    private static byte[] bounded(InputStream in,int limit)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] b=new byte[8192];int n;
        while((n=in.read(b))!=-1){
            if(Thread.currentThread().isInterrupted()||n>limit-out.size())throw new IOException("Vector tile limit");
            out.write(b,0,n);
        }
        return out.toByteArray();
    }
    // Serialized by source address to avoid fetching the same parent tile for concurrent overzoom children.
    private synchronized MapVectorData.Tile data(MapVectorData.Address a)throws IOException{
        checkOpen();String key=a.key();
        MapVectorData.Tile tile=memory.get(key);
        if(tile!=null)return tile;
        File file=new File(directory,key+".pbf");
        if(file.isFile()&&System.currentTimeMillis()-file.lastModified()<TTL){
            try(InputStream in=new FileInputStream(file)){tile=MapVectorData.decode(bounded(in,MapVectorData.MAX_BYTES));}
            catch(IOException invalid){file.delete();}
        }
        if(tile==null){
            byte[] bytes=download(a);
            tile=MapVectorData.decode(bytes);
            checkOpen();
            if(bytes.length>0)try{
                if(directory.isDirectory()||directory.mkdirs()){
                    MapTileFile.replace(file,bytes,MapVectorData.MAX_BYTES);trim();
                }
            }catch(IOException|SecurityException ignored){}
        }
        int weight=tile.weight();
        if(weight<=MEMORY_LIMIT){
            memory.put(key,tile);memoryBytes+=weight;
            Iterator<Map.Entry<String,MapVectorData.Tile>> it=memory.entrySet().iterator();
            while((memoryBytes>MEMORY_LIMIT||memory.size()>8)&&it.hasNext()){
                memoryBytes-=it.next().getValue().weight();it.remove();
            }
        }
        return tile;
    }
    private byte[] download(MapVectorData.Address a)throws IOException{
        checkOpen();
        URL url=new URL("https://tiles.openfreemap.org/planet/latest/"+a.z+"/"+a.x+"/"+a.y+".pbf");
        HttpURLConnection connection=(HttpURLConnection)url.openConnection();
        try{
            connection.setConnectTimeout(8000);connection.setReadTimeout(8000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent","PGS/0.1 (+https://github.com/LucianoToscano/PGS)");
            connection.setRequestProperty("Accept","application/x-protobuf,application/vnd.mapbox-vector-tile,application/octet-stream");
            connection.setRequestProperty("Accept-Encoding","gzip");
            if(connection.getResponseCode()!=200)throw new IOException("Vector tile HTTP "+connection.getResponseCode());
            String mime=connection.getContentType();
            if(mime==null||!mime.toLowerCase(Locale.ROOT).matches(".*(protobuf|vector-tile|octet-stream|pbf).*"))throw new IOException("Invalid vector content type");
            byte[] bytes;try(InputStream in=connection.getInputStream()){bytes=bounded(in,MapVectorData.MAX_BYTES);}
            if(bytes.length>=2&&(bytes[0]&255)==31&&(bytes[1]&255)==139){
                try(InputStream in=new GZIPInputStream(new ByteArrayInputStream(bytes))){bytes=bounded(in,MapVectorData.MAX_BYTES);}
            }
            checkOpen();return bytes;
        }finally{connection.disconnect();}
    }
    private void trim(){
        File[] files=directory.listFiles((dir,name)->name.matches("[0-9]+-[0-9]+-[0-9]+\\.pbf"));
        if(files==null)return;
        Arrays.sort(files,Comparator.comparingLong(File::lastModified));
        long bytes=0;for(File f:files)bytes+=f.length();int count=files.length;
        for(File f:files){if(bytes<=DISK_LIMIT&&count<=MAX_FILES)break;long n=f.length();if(f.delete()){bytes-=n;count--;}}
        File[] partial=directory.listFiles((dir,name)->name.endsWith(".part"));
        if(partial!=null)for(File f:partial)if(System.currentTimeMillis()-f.lastModified()>TTL)f.delete();
    }
    Bitmap render(MapTileSource.Tile placement)throws IOException{
        MapVectorData.Address address=new MapVectorData.Address(placement.zoom,placement.x,placement.y);
        MapVectorData.Tile tile=data(address);checkOpen();
        if(tile.features.isEmpty())throw new IOException("Vector tile has no supported geometry");
        Bitmap bitmap=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888);
        try{
            Canvas canvas=new Canvas(bitmap);canvas.drawColor(MapVectorStyle.background(dark));
            Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
            // Layer order is deterministic; holes retain MVT winding, all geometry is clipped to the tile.
            for(int pass=0;pass<MapVectorStyle.PASS_COUNT;pass++){
                checkOpen();
                for(MapVectorData.Feature f:tile.features){
                    int order=MapVectorStyle.order(f,placement.zoom);
                    if(!MapVectorStyle.paintInPass(order,pass)||!visible(f,address))continue;
                    drawGeometry(canvas,paint,f,address,placement.zoom,order,pass);
                }
            }
            labels(canvas,paint,tile,address,placement.zoom);
            checkOpen();return bitmap;
        }catch(IOException|RuntimeException|Error failure){bitmap.recycle();throw failure;}
    }
    private static boolean visible(MapVectorData.Feature f,MapVectorData.Address a){
        return a.pixel(f.minX,f.extent,a.childX)<264&&a.pixel(f.maxX,f.extent,a.childX)>-8&&
               a.pixel(f.minY,f.extent,a.childY)<264&&a.pixel(f.maxY,f.extent,a.childY)>-8;
    }
    private void drawGeometry(Canvas canvas,Paint paint,MapVectorData.Feature f,MapVectorData.Address a,int zoom,int order,int pass){
        Path path=new Path();path.setFillType(Path.FillType.WINDING);
        for(int p=0;p<f.parts.length;p++){
            int start=f.parts[p],end=p+1<f.parts.length?f.parts[p+1]:f.xy.length/2;
            for(int i=start;i<end;i++){
                float x=a.pixel(f.xy[2*i],f.extent,a.childX),y=a.pixel(f.xy[2*i+1],f.extent,a.childY);
                if(i==start)path.moveTo(x,y);else path.lineTo(x,y);
            }
            if(f.type==3)path.close();
        }
        paint.setStyle(f.type==3?Paint.Style.FILL:Paint.Style.STROKE);
        paint.setColor(MapVectorStyle.ink(f,order,pass,dark));
        paint.setStrokeWidth(MapVectorStyle.width(order,pass,zoom));
        canvas.drawPath(path,paint);
    }
    private void labels(Canvas canvas,Paint paint,MapVectorData.Tile tile,MapVectorData.Address a,int zoom)throws IOException{
        List<RectF> occupied=new ArrayList<>();
        paint.setTextAlign(Paint.Align.CENTER);
        for(String layer:new String[]{"place","water_name","transportation_name"}){
            if(layer.equals("transportation_name")&&zoom<13||layer.equals("water_name")&&zoom<9)continue;
            for(MapVectorData.Feature f:tile.features){
                if(occupied.size()>=40)return;
                if(!f.layer.equals(layer)||f.name.isEmpty()||!visible(f,a)||(layer.equals("place")&&f.rank>30))continue;
                checkOpen();
                String name=f.name.replaceAll("[\\p{Cc}\\p{Cf}]"," ").trim();
                if(name.isEmpty()||name.length()>60)continue;
                int n=f.xy.length/2;float x=0,y=0;boolean found=false;
                if(f.type==1){x=a.pixel(f.xy[0],f.extent,a.childX);y=a.pixel(f.xy[1],f.extent,a.childY);found=true;}
                else if(f.type==2){
                    float longest=0;
                    for(int p=0;p<f.parts.length;p++){
                        int start=f.parts[p],end=p+1<f.parts.length?f.parts[p+1]:n;
                        for(int i=start+1;i<end;i++){
                            float ax=a.pixel(f.xy[2*i-2],f.extent,a.childX),ay=a.pixel(f.xy[2*i-1],f.extent,a.childY);
                            float bx=a.pixel(f.xy[2*i],f.extent,a.childX),by=a.pixel(f.xy[2*i+1],f.extent,a.childY);
                            float mx=(ax+bx)/2,my=(ay+by)/2,len=(float)Math.hypot(ax-bx,ay-by);
                            if(mx>=8&&mx<=248&&my>=8&&my<=248&&len>longest){x=mx;y=my;longest=len;found=true;}
                        }
                    }
                }
                if(!found)continue;
                paint.setTextSize(MapVectorStyle.labelSize(layer,zoom));paint.setFakeBoldText(layer.equals("place"));
                float w=paint.measureText(name)/2+3;RectF box=new RectF(x-w,y-paint.getTextSize()-2,x+w,y+4);
                if(box.left<2||box.right>254||box.top<2||box.bottom>254)continue;
                boolean overlap=false;for(RectF prev:occupied)if(RectF.intersects(prev,box)){overlap=true;break;}
                if(overlap)continue;occupied.add(box);
                paint.setStrokeWidth(2.5f);paint.setStyle(Paint.Style.STROKE);paint.setColor(MapVectorStyle.halo(dark));canvas.drawText(name,x,y,paint);
                paint.setStyle(Paint.Style.FILL);paint.setColor(MapVectorStyle.label(dark));canvas.drawText(name,x,y,paint);
            }
        }
    }
}
