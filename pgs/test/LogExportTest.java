package dev.pgs;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import java.nio.file.Files;
import java.util.concurrent.*;
import org.json.JSONObject;

public final class LogExportTest {
    public static void main(String[] args)throws Exception {
        Properties settings=new Properties();
        settings.setProperty("smartCatchEnabled","true");
        settings.setProperty("escaped","quotes\" and newline\nUnicode \u2603");
        byte[] json=LogExport.settingsJson(settings,9.5);
        String line=new String(json,StandardCharsets.UTF_8);
        if(line.contains("\n")||line.contains("\r"))throw new AssertionError("Not single line");
        JSONObject parsed=new JSONObject(line);
        if(!"PGS diagnostic settings".equals(parsed.getString("format")))throw new AssertionError("PGS export format");
        if(!parsed.getJSONObject("settings").getString("escaped").equals(settings.getProperty("escaped")))throw new AssertionError("JSON escaping");
        if(parsed.getDouble("speedKmh")!=9.5)throw new AssertionError("Speed");
        byte[] log=new byte[25000];new Random(42).nextBytes(log);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        LogExport.bundle(new ByteArrayInputStream(log),"session.txt",json,bytes);
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            for(String name:new String[]{"session.txt","settings.json"}) {
                ZipEntry entry=zip.getNextEntry();
                if(entry==null||!name.equals(entry.getName()))throw new AssertionError("Entry name");
                ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] buffer=new byte[1024];int n;
                while((n=zip.read(buffer))!=-1)data.write(buffer,0,n);
                if(!Arrays.equals(data.toByteArray(),name.endsWith(".txt")?log:json))throw new AssertionError("Archive content");
            }
            if(zip.getNextEntry()!=null)throw new AssertionError("Unexpected entry");
        }
        testVerification();
        testAtomicReplacement();
        testPickedLog();
        System.out.println("PASS compact JSON, ZIP round trip, read-back failures and atomic replacement");
    }

    @FunctionalInterface interface Action { void run() throws Exception; }
    private static void fails(Action action) throws Exception {
        try { action.run(); } catch(IOException expected) { return; }
        throw new AssertionError("Expected I/O failure");
    }
    private static void check(boolean value,String description) {
        if(!value) throw new AssertionError(description);
    }
    private static void testVerification() throws Exception {
        byte[] payload="backup \u2603".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream output=new ByteArrayOutputStream();
        check(LogExport.writeVerified(()->output,()->new ByteArrayInputStream(output.toByteArray()),out->out.write(payload))==payload.length,"Exact read-back");
        fails(()->LogExport.writeVerified(ByteArrayOutputStream::new,()->new ByteArrayInputStream(Arrays.copyOf(payload,payload.length-1)),out->out.write(payload)));
        byte[] changed=payload.clone();changed[0]^=1;
        fails(()->LogExport.writeVerified(ByteArrayOutputStream::new,()->new ByteArrayInputStream(changed),out->out.write(payload)));
        fails(()->LogExport.writeVerified(ByteArrayOutputStream::new,()->new ByteArrayInputStream(Arrays.copyOf(payload,payload.length+1)),out->out.write(payload)));
        fails(()->LogExport.writeVerified(()->null,()->new ByteArrayInputStream(payload),out->out.write(payload)));
        fails(()->LogExport.writeVerified(ByteArrayOutputStream::new,()->null,out->out.write(payload)));
        fails(()->LogExport.writeVerified(ByteArrayOutputStream::new,()->new InputStream(){
            public int read()throws IOException{throw new IOException("read");}
        },out->out.write(payload)));
        fails(()->LogExport.writeVerified(()->new ByteArrayOutputStream(){
            public void close()throws IOException{throw new IOException("close");}
        },()->new ByteArrayInputStream(payload),out->out.write(payload)));
        fails(()->LogExport.writeVerified(ByteArrayOutputStream::new,()->new ByteArrayInputStream(payload){
            public void close()throws IOException{throw new IOException("read close");}
        },out->out.write(payload)));
        fails(()->LogExport.writeVerified(ByteArrayOutputStream::new,()->new InputStream(){
            public int read(){return 0;}
            public int read(byte[] bytes,int offset,int length){return 0;}
        },out->out.write(payload)));
        check(LogExport.writeVerified(ByteArrayOutputStream::new,()->new ByteArrayInputStream(new byte[0]),out->{})==0,"Empty file");
    }
    private static void testPickedLog() throws Exception {
        File dir=Files.createTempDirectory("pgs-log-pick-").toFile().getCanonicalFile();
        File other=Files.createTempDirectory("pgs-log-other-").toFile().getCanonicalFile();
        File picked=new File(dir,"previous.txt"),current=new File(dir,"current.txt"),stray=new File(other,"previous.txt"),nonLog=new File(dir,"settings.json");
        try {
            for(File file:new File[]{picked,current,stray,nonLog})Files.write(file.toPath(),new byte[]{1});
            check(picked.equals(LogExport.pending(picked,current)),"Selected run survives recreation");
            check(LogExport.pending(null,current)==null,"Missing selection must not export a different run");
            check(LogExport.pending(picked,null)==null,"Unknown log folder must not export");
            check(LogExport.pending(stray,current)==null,"Reject selection outside log folder");
            check(LogExport.pending(nonLog,current)==null,"Reject non-log selection");
            check(LogExport.pending(dir,current)==null,"Reject directory");
            Files.delete(picked.toPath());
            check(LogExport.pending(picked,current)==null,"Pruned selection must not export another run");
        } finally {
            for(File file:new File[]{picked,current,stray,nonLog,dir,other})Files.deleteIfExists(file.toPath());
        }
    }
    private static void testAtomicReplacement() throws Exception {
        File dir=Files.createTempDirectory("export-test-").toFile();
        File dest=new File(dir,"backup.json");
        byte[] old={1,2,3}, fresh={4,5,6};
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            Files.write(dest.toPath(),old);
            fails(()->LogExport.writeAtomic(dest,out->{out.write(fresh);throw new IOException("write");}));
            check(Arrays.equals(old,Files.readAllBytes(dest.toPath())),"Previous export lost");
            check(dir.list().length==1,"Failed staging left a temp file");
            // Simulate same-size corruption of the staged bytes before the actual verification.
            fails(()->LogExport.writeAtomic(dest,out->{
                out.write(fresh);out.flush();
                File[] stages=dir.listFiles((d,name)->name.startsWith("export-")&&name.endsWith(".tmp"));
                check(stages!=null&&stages.length==1,"Expected one unique stage");
                Files.write(stages[0].toPath(),new byte[]{9,9,9});
            }));
            check(Arrays.equals(old,Files.readAllBytes(dest.toPath())),"Previous export lost on read-back mismatch");
            check(dir.list().length==1,"Corrupt stage left a temp file");
            check(LogExport.writeAtomic(dest,out->out.write(fresh))==fresh.length,"Atomic replacement count");
            check(Arrays.equals(fresh,Files.readAllBytes(dest.toPath())),"Replacement bytes");
            Future<Long> one=pool.submit(()->LogExport.writeAtomic(dest,out->out.write(old)));
            Future<Long> two=pool.submit(()->LogExport.writeAtomic(dest,out->out.write(fresh)));
            check(one.get()==old.length && two.get()==fresh.length,"Concurrent writes");
            byte[] result=Files.readAllBytes(dest.toPath());
            check(Arrays.equals(result,old)||Arrays.equals(result,fresh),"Mixed concurrent output");
            check(dir.list().length==1,"Unexpected temporary files");
        } finally {
            pool.shutdownNow();
            File[] children=dir.listFiles();if(children!=null)for(File child:children)Files.deleteIfExists(child.toPath());
            Files.deleteIfExists(dir.toPath());
        }
    }
}
