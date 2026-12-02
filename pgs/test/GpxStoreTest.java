import android.content.Context;
import dev.pgs.GpxRoute;
import dev.pgs.GpxStore;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.List;

/**
 * Drives the app-private GPX store against a temp directory through a minimal Context shell.
 * The shell only supplies getApplicationContext()/getFilesDir(); no Android behaviour is simulated.
 */
public final class GpxStoreTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        Context context = new Context(new File(args[0]));
        GpxStore store = new GpxStore(context);
        check(store.list().isEmpty(), "A fresh store lists nothing");

        GpxStore.Entry alpha = store.save(new GpxRoute("Alpha", new double[][]{{1, 1}, {2, 2}}));
        GpxStore.Entry bravo = store.save(new GpxRoute("Bravo", new double[][]{{3, 3}, {4, 4}, {5, 5}}));
        check(alpha.name.equals("Alpha") && alpha.count == 2, "Saved entry carries name and count");
        check(bravo.count == 3, "Second entry count");

        List<GpxStore.Entry> listed = store.list();
        check(listed.size() == 2, "Two routes listed");
        check(listed.get(0).name.equals("Alpha") && listed.get(1).name.equals("Bravo"), "Listing is sorted by name");

        GpxRoute loaded = store.load(alpha.id);
        check(loaded.name.equals("Alpha") && loaded.size() == 2, "Load preserves name and count");
        double[][] points = loaded.points();
        check(points[0][0] == 1.0 && points[1][0] == 2.0 && points[1][1] == 2.0, "Load preserves point order");

        // Name collisions (case-insensitive) are rejected rather than overwriting an existing route.
        try { store.save(new GpxRoute("alpha", new double[][]{{9, 9}})); throw new AssertionError("Collision was accepted"); }
        catch (IOException expected) { }
        check(store.list().size() == 2, "A rejected collision leaves the store unchanged");
        check(alpha.metadata!=null&&alpha.metadata.searchable().trim().isEmpty(),"Old route has empty metadata");
        GpxStore.Metadata meta=new GpxStore.Metadata("São Paulo","Brasil","Evento","Caminhada","Importação manual","2028-02-29");
        byte[] beforeMetadata=java.nio.file.Files.readAllBytes(new File(new File(context.getFilesDir(),"pgs-gpx-routes-v1"),alpha.id+".gpx").toPath());
        GpxStore.Entry organized=store.saveMetadata(alpha.id,meta);
        check(organized.metadata.city.equals("São Paulo")&&organized.metadata.event.equals("Evento"),"Unicode metadata");
        check(new GpxStore(context).list().get(0).metadata.source.equals("Importação manual"),"Metadata persists");
        check(java.util.Arrays.equals(beforeMetadata,java.nio.file.Files.readAllBytes(new File(new File(context.getFilesDir(),"pgs-gpx-routes-v1"),alpha.id+".gpx").toPath())),"Metadata does not rewrite GPX");
        check(!meta.expired(java.time.Instant.parse("2028-02-29T23:59:59Z").toEpochMilli())&&meta.expired(java.time.Instant.parse("2028-03-01T00:00:00Z").toEpochMilli()),"Inclusive UTC validity");
        for(String invalid:new String[]{"2027-02-29","2028-13-01","2028-1-01","bad","0000-01-01"}){
            try{new GpxStore.Metadata("","","","","",invalid);throw new AssertionError("Invalid date accepted");}catch(IllegalArgumentException expected){}
        }
        GpxStore.Entry renamed=store.rename(alpha.id,"Alpha novo");
        check(renamed.metadata.city.equals("São Paulo"),"Rename preserves metadata");
        check(renamed.id.equals(alpha.id)&&renamed.name.equals("Alpha novo")&&renamed.firstLatitude==1,"Rename retains identity and summary");
        check(store.load(alpha.id).points()[1][0]==2,"Rename preserves point order");
        try{store.rename(alpha.id,"Bravo");throw new AssertionError("Rename collision accepted");}catch(IOException expected){}
        check(store.load(alpha.id).name.equals("Alpha novo")&&store.load(bravo.id).name.equals("Bravo"),"Collision preserves both routes");
        store.rename(alpha.id,"Alpha");

        // Ids that could escape the store are rejected before touching the filesystem.
        for (String bad : new String[]{"../../etc/passwd", "..", "a/b", "....", "not-a-uuid", ""}) {
            try { store.load(bad); throw new AssertionError("Traversal id accepted: " + bad); }
            catch (IOException expected) { }
            try { store.delete(bad); throw new AssertionError("Traversal id accepted on delete: " + bad); }
            catch (IOException expected) { }
        }

        // Find the canonical store without duplicating its directory name.
        File directory = null;
        for (File dir : context.getFilesDir().listFiles())
            if (dir.isDirectory() && new File(dir, alpha.id + ".gpx").isFile()) directory = dir;
        check(directory != null, "Canonical directory found");
        String foreignId = "11111111-1111-1111-1111-111111111111";
        File foreign = new File(directory, foreignId + ".gpx");
        java.nio.file.Files.write(foreign.toPath(), ("<gpx><rte><rtept lat='1' lon='2'/></rte>"
            + "<rte><rtept lat='3' lon='4'/></rte></gpx>").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        check(store.list().size() == 2, "Foreign multi-route file not silently truncated");
        try { store.load(foreignId); throw new AssertionError("Multi-route file loaded"); } catch(IOException expected) {}
        check(foreign.isFile(), "Foreign file preserved");
        java.nio.file.Files.delete(foreign.toPath());
        String linkId = "22222222-2222-2222-2222-222222222222";
        File link = new File(directory, linkId + ".gpx");
        File target = new File(directory, bravo.id + ".gpx");
        boolean linked = false;
        try { java.nio.file.Files.createSymbolicLink(link.toPath(), target.toPath().toAbsolutePath()); linked = true; }
        catch (IOException | UnsupportedOperationException | SecurityException unavailable) { }
        if (linked) {
            check(store.list().size() == 2, "Even an internal symlink is excluded");
            try { store.load(linkId); throw new AssertionError("Link loaded"); } catch(IOException expected) {}
            try { store.delete(linkId); throw new AssertionError("Link deleted"); } catch(IOException expected) {}
            check(target.isFile(), "Link target preserved");
            java.nio.file.Files.delete(link.toPath());
        }

        File sidecar=new File(directory,alpha.id+".meta");
        java.nio.file.Files.write(sidecar.toPath(),"version=invalid".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        check(store.list().size()==2&&store.list().get(0).metadata==null,"Corrupt sidecar does not hide route");
        check(store.load(alpha.id).size()==2,"Corrupt metadata does not affect GPX");
        store.saveMetadata(alpha.id,meta);
        check(store.list().get(0).metadata.city.equals("São Paulo"),"Explicit metadata repair");
        // Delete removes the route and is idempotent on a missing id.
        store.delete(alpha.id);
        check(store.list().size() == 1, "Delete removes the route");
        check(!sidecar.exists(),"Delete removes metadata");
        store.delete(alpha.id);
        try { store.load(alpha.id); throw new AssertionError("Loaded a deleted route"); }
        catch (FileNotFoundException expected) { }

        // The store is bounded: once full, further saves are rejected (count, not silent drop).
        int toFill = GpxStore.MAX_FILES - store.list().size();
        for (int i = 0; i < toFill; i++) store.save(new GpxRoute("Fill " + i, new double[][]{{0, 0}, {1, 1}}));
        check(store.list().size() == GpxStore.MAX_FILES, "Store fills exactly to the limit");
        try { store.save(new GpxRoute("Overflow", new double[][]{{0, 0}})); throw new AssertionError("Saved beyond the limit"); }
        catch (IOException expected) { }
        check(store.list().size() == GpxStore.MAX_FILES, "A rejected overflow leaves the store at the limit");

        System.out.println("PASS: GpxStore save/list/load/delete, collisions, traversal and bounded count");
    }
}
