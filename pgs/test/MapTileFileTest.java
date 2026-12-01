package dev.pgs;
import java.io.*;
import java.nio.file.*;
import java.util.Arrays;
import java.util.concurrent.*;
final class MapTileFileTest {
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("pgs-tile-");
        try{
            File target=dir.resolve("tile.png").toFile();
            byte[] old={1,2,3}, next={4,5,6};
            MapTileFile.replace(target,old,32);
            check(Arrays.equals(Files.readAllBytes(target.toPath()),old),"first write");
            try{MapTileFile.replace(target,new byte[33],32);throw new AssertionError("oversized write accepted");}
            catch(IOException expected){}
            check(Arrays.equals(Files.readAllBytes(target.toPath()),old),"old tile preserved after rejected write");
            MapTileFile.replace(target,next,32);
            check(Arrays.equals(Files.readAllBytes(target.toPath()),next),"replacement");
            ExecutorService pool=Executors.newFixedThreadPool(2);
            try{
                Future<?> one=pool.submit(()->{for(int i=0;i<20;i++)MapTileFile.replace(target,old,32);return null;});
                Future<?> two=pool.submit(()->{for(int i=0;i<20;i++)MapTileFile.replace(target,next,32);return null;});
                one.get();two.get();
            }finally{pool.shutdownNow();}
            byte[] result=Files.readAllBytes(target.toPath());
            check(Arrays.equals(result,old)||Arrays.equals(result,next),"concurrent replacement is a whole tile");
            File blocked=dir.resolve("blocked.png").toFile();
            check(blocked.mkdir(),"create blocked destination");
            Files.write(blocked.toPath().resolve("keep"),old);
            try{MapTileFile.replace(blocked,next,32);throw new AssertionError("directory replaced");}
            catch(IOException expected){}
            check(Arrays.equals(Files.readAllBytes(blocked.toPath().resolve("keep")),old),"failed move preserves destination");
            File[] parts=dir.toFile().listFiles((d,n)->n.endsWith(".part"));
            check(parts!=null&&parts.length==0,"temporary files cleaned");
            System.out.println("PASS MapTileFile");
        }finally{
            try(java.util.stream.Stream<Path> files=Files.walk(dir)){
                for(Path path:(Iterable<Path>)files.sorted(java.util.Comparator.reverseOrder())::iterator)Files.deleteIfExists(path);
            }
        }
    }
}
