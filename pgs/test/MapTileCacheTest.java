package dev.pgs;

import java.io.*;
import java.nio.file.*;
import android.graphics.Bitmap;

/** File/stream tests with narrow host bitmap and memory-cache shells; no network. */
public final class MapTileCacheTest {
    private static void check(boolean yes,String message) {
        if(!yes) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory("pgs-map-cache-");
        try {
            MapTileCache cache=new MapTileCache(dir.toFile());
            byte[] tile={1,2,3};
            cache.writeDisk("valid",tile);
            check(cache.readDisk("valid")!=null,"valid cache read");
            Bitmap shared=new Bitmap();
            cache.remember("shared",shared);
            check(new MapTileCache(dir.toFile()).memory("shared")==shared,"memory survives reopen");
            Thread.currentThread().interrupt();
            try {
                cache.readDisk("valid");
                throw new AssertionError("cancelled disk read succeeded");
            } catch(InterruptedIOException expected) {}
            finally { Thread.interrupted(); }
            check(Files.exists(dir.resolve("valid.png")),"cancel deleted valid tile");
            InputStream eof=new InputStream(){
                public int read(){Thread.currentThread().interrupt();return -1;}
            };
            try {
                MapTileCache.readBounded(eof);
                throw new AssertionError("interrupted EOF accepted");
            } catch(InterruptedIOException expected) {}
            finally { Thread.interrupted(); }
            for(int i=0;i<1024;i++) Files.write(dir.resolve("tile-"+i+".png"),tile);
            new MapTileCache(dir.toFile()).writeDisk("reopened-first",tile);
            check(dir.toFile().listFiles((d,n)->n.endsWith(".png")).length<=1024,"reopen exceeds ceiling");
            cache.trim();
            check(dir.toFile().listFiles((d,n)->n.endsWith(".png")).length<=1024,"trim ceiling");
            System.out.println("PASS MapTileCache: six checks");
        } finally {
            try(java.util.stream.Stream<Path> paths=Files.list(dir)) {
                for(Path p:(Iterable<Path>)paths::iterator) Files.deleteIfExists(p);
            }
            Files.deleteIfExists(dir);
        }
    }
}
