import dev.pgs.GpxCodec;
import dev.pgs.GpxRoute;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/** Exercises the standard-SAX GPX codec: parsing shapes, security limits, and round-tripping. */
public final class GpxCodecTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static List<GpxRoute> read(String xml) throws IOException {
        return GpxCodec.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), "Fallback");
    }
    private static void rejects(String why, String xml) {
        try { read(xml); throw new AssertionError("Expected rejection: " + why); }
        catch (IOException expected) { }
    }
    private static boolean near(double a, double b) { return Math.abs(a - b) < 1e-9; }

    public static void main(String[] args) throws Exception {
        rejects("GPX root required","<html><wpt lat='1' lon='2'/></html>");
        String utf16="<?xml version='1.0' encoding='UTF-16'?><!DOCTYPE gpx [<!ENTITY x '1'>]><gpx><wpt lat='&x;' lon='2'/></gpx>";
        try { GpxCodec.read(new ByteArrayInputStream(utf16.getBytes(StandardCharsets.UTF_16)),"bad");throw new AssertionError("UTF16 DTD accepted"); }
        catch(IOException expected) {}

        rejects("foreign namespace", "<gpx xmlns='urn:foreign'><wpt lat='1' lon='2'/></gpx>");
        Thread.currentThread().interrupt();
        try {
            GpxCodec.read(new InputStream(){public int read(){throw new AssertionError("Read after cancellation");}}, "Cancel");
            throw new AssertionError("Cancellation ignored");
        } catch (java.io.InterruptedIOException expected) {} finally { Thread.interrupted(); }
        try {
            GpxCodec.read(new InputStream(){public int read(){Thread.currentThread().interrupt();return -1;}}, "Cancel");
            throw new AssertionError("EOF cancellation ignored");
        } catch (java.io.InterruptedIOException expected) {} finally { Thread.interrupted(); }
        check(read("<gpx><rte><name>\u00a0\u2003\u200b</name><rtept lat='1' lon='2'/></rte></gpx>").get(0).name.equals("Fallback"), "Invisible name uses fallback");
        String longName = "a".repeat(GpxRoute.NAME_LIMIT - 1) + "\uD83D\uDE80";
        check(read("<gpx><rte><name>" + longName + "</name><rtept lat='1' lon='2'/></rte></gpx>").get(0).name.equals("a".repeat(GpxRoute.NAME_LIMIT - 1)), "Name limit never splits surrogate pair");

        // --- Waypoint fallback, non-namespaced, order preserved (shape of the user sample) ---
        List<GpxRoute> wpt = read("<gpx version=\"1.1\"><wpt lat=\"41.1\" lon=\"2.1\"/>"
            + "<wpt lat=\"41.2\" lon=\"2.2\"/><wpt lat=\"41.3\" lon=\"2.3\"/></gpx>");
        check(wpt.size() == 1, "Top-level waypoints collapse into one route");
        check(wpt.get(0).name.equals("Fallback"), "Unnamed waypoint route uses the fallback name");
        double[][] p = wpt.get(0).points();
        check(p.length == 3 && near(p[0][0], 41.1) && near(p[2][1], 2.3), "Waypoint order is preserved");

        // --- Default-namespaced track with a name ---
        List<GpxRoute> trk = read("<gpx xmlns=\"http://www.topografix.com/GPX/1/1\" version=\"1.1\">"
            + "<trk><name>City loop</name><trkseg>"
            + "<trkpt lat=\"41.0\" lon=\"2.0\"></trkpt><trkpt lat=\"41.5\" lon=\"2.5\"></trkpt>"
            + "</trkseg></trk></gpx>");
        check(trk.size() == 1 && trk.get(0).name.equals("City loop"), "Namespaced track name parsed");
        check(trk.get(0).size() == 2, "Namespaced track points parsed");

        // --- Prefixed namespace is handled the same way ---
        List<GpxRoute> prefixed = read("<gpx:gpx xmlns:gpx=\"http://www.topografix.com/GPX/1/1\" version=\"1.1\">"
            + "<gpx:trk><gpx:name>Prefixed</gpx:name><gpx:trkseg>"
            + "<gpx:trkpt lat=\"1\" lon=\"2\"/><gpx:trkpt lat=\"3\" lon=\"4\"/>"
            + "</gpx:trkseg></gpx:trk></gpx:gpx>");
        check(prefixed.size() == 1 && prefixed.get(0).name.equals("Prefixed") && prefixed.get(0).size() == 2, "Prefixed namespace parsed");

        // --- Multiple tracks become separate routes, in document order ---
        List<GpxRoute> many = read("<gpx version=\"1.1\">"
            + "<trk><name>First</name><trkseg><trkpt lat=\"1\" lon=\"1\"/></trkseg></trk>"
            + "<trk><name>Second</name><trkseg><trkpt lat=\"2\" lon=\"2\"/></trkseg></trk></gpx>");
        check(many.size() == 2 && many.get(0).name.equals("First") && many.get(1).name.equals("Second"), "Tracks map to ordered separate routes");

        // --- Multiple segments split one track into several routes ---
        List<GpxRoute> split = read("<gpx version=\"1.1\"><trk><name>Trail</name>"
            + "<trkseg><trkpt lat=\"1\" lon=\"1\"/></trkseg>"
            + "<trkseg><trkpt lat=\"2\" lon=\"2\"/></trkseg></trk></gpx>");
        check(split.size() == 2, "Segments split a track into separate routes");
        check(split.get(0).name.contains("segment 1") && split.get(1).name.contains("segment 2"), "Split routes are numbered by segment");

        // Keep the segment number even when the source name reaches the name limit.
        StringBuilder segmentLimitName = new StringBuilder();
        for (int i = 0; i < GpxRoute.NAME_LIMIT; i++) segmentLimitName.append('A');
        String segmentXml = "<trkseg><trkpt lat='1' lon='1'/></trkseg>"
            + "<trkseg><trkpt lat='2' lon='2'/></trkseg>";
        List<GpxRoute> longSplit = read("<gpx><trk><name>" + segmentLimitName + "</name>" + segmentXml + "</trk></gpx>");
        check(longSplit.size() == 2, "Long names keep both segments");
        check(longSplit.get(0).name.endsWith(" (segment 1)") && longSplit.get(1).name.endsWith(" (segment 2)"),
            "Long names keep distinct segment numbers");
        check(longSplit.get(0).name.length() <= GpxRoute.NAME_LIMIT && longSplit.get(1).name.length() <= GpxRoute.NAME_LIMIT,
            "Numbered names respect the name limit");
        StringBuilder unicodePrefix = new StringBuilder();
        for (int i = 0; i < GpxRoute.NAME_LIMIT - " (segment 1)".length() - 1; i++) unicodePrefix.append('B');
        unicodePrefix.append("\uD83D\uDE80tail");
        List<GpxRoute> unicodeSplit = read("<gpx><trk><name>" + unicodePrefix + "</name>" + segmentXml + "</trk></gpx>");
        check(unicodeSplit.size() == 2 && unicodeSplit.get(0).name.endsWith(" (segment 1)"), "Unicode name keeps segment suffix");
        check(!Character.isSurrogate(unicodeSplit.get(0).name.charAt(unicodeSplit.get(0).name.indexOf(" (segment") - 1)),
            "Clipping before suffix never leaves a lone surrogate");

        // --- A real route is preferred over unrelated waypoints in the same file ---
        List<GpxRoute> mixed = read("<gpx version=\"1.1\">"
            + "<wpt lat=\"10\" lon=\"10\"/><wpt lat=\"11\" lon=\"11\"/>"
            + "<trk><name>Real</name><trkseg><trkpt lat=\"1\" lon=\"1\"/></trkseg></trk></gpx>");
        check(mixed.size() == 1 && mixed.get(0).name.equals("Real"), "Tracks win over unrelated waypoints");

        // --- Route (rte/rtept) parsing ---
        List<GpxRoute> rte = read("<gpx version=\"1.1\"><rte><name>Plan</name>"
            + "<rtept lat=\"5\" lon=\"6\"/><rtept lat=\"7\" lon=\"8\"/></rte></gpx>");
        check(rte.size() == 1 && rte.get(0).name.equals("Plan") && rte.get(0).size() == 2, "Route elements parsed");

        // --- Security: DOCTYPE / external entity (XXE) is rejected ---
        rejects("external-entity XXE", "<?xml version=\"1.0\"?><!DOCTYPE gpx [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>"
            + "<gpx version=\"1.1\"><trk><name>&xxe;</name><trkseg><trkpt lat=\"1\" lon=\"1\"/></trkseg></trk></gpx>");
        // --- Security: entity-expansion (billion laughs) is rejected along with the DOCTYPE ---
        rejects("entity expansion", "<?xml version=\"1.0\"?><!DOCTYPE gpx [<!ENTITY a \"aaaaaaaaaa\">"
            + "<!ENTITY b \"&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;\">]>"
            + "<gpx version=\"1.1\"><wpt lat=\"1\" lon=\"&b;\"/></gpx>");

        // --- Invalid or missing coordinates are rejected (never silently dropped) ---
        rejects("non-numeric latitude", "<gpx version=\"1.1\"><wpt lat=\"abc\" lon=\"2\"/></gpx>");
        rejects("latitude out of range", "<gpx version=\"1.1\"><wpt lat=\"200\" lon=\"2\"/></gpx>");
        rejects("infinite coordinate", "<gpx version=\"1.1\"><wpt lat=\"1e999\" lon=\"2\"/></gpx>");
        rejects("missing longitude", "<gpx version=\"1.1\"><wpt lat=\"1\"/></gpx>");
        rejects("malformed xml", "<gpx version=\"1.1\"><trk><trkseg><trkpt lat=\"1\" lon=\"1\">");

        // --- Limit: a route over MAX_POINTS is rejected, not truncated ---
        StringBuilder big = new StringBuilder("<gpx version=\"1.1\"><trk><trkseg>");
        for (int i = 0; i <= GpxCodec.MAX_POINTS; i++) big.append("<trkpt lat=\"1\" lon=\"1\"/>");
        big.append("</trkseg></trk></gpx>");
        rejects("over the point cap", big.toString());

        // --- Limit: input larger than MAX_BYTES is rejected before parsing ---
        try {
            GpxCodec.read(new ByteArrayInputStream(new byte[GpxCodec.MAX_BYTES + 1]), "Fallback");
            throw new AssertionError("Expected rejection: oversized input");
        } catch (IOException expected) { }

        // --- Preflight rejects invalid XML characters and oversized exports before writing. ---
        double[][] extreme = new double[GpxCodec.MAX_POINTS][2];
        for (double[] point : extreme) { point[0] = Double.MIN_VALUE; point[1] = -Double.MIN_VALUE; }
        for (GpxRoute invalid : new GpxRoute[]{
                new GpxRoute("Extremo", extreme),
                new GpxRoute("\uD800", new double[][]{{1, 2}}),
                new GpxRoute("\uFFFE", new double[][]{{1, 2}})}) {
            ByteArrayOutputStream untouched = new ByteArrayOutputStream();
            untouched.write(7);
            try { GpxCodec.encode(invalid); throw new AssertionError("Invalid preflight accepted"); }
            catch (IOException expected) { }
            try { GpxCodec.write(untouched, invalid); throw new AssertionError("Invalid export accepted"); }
            catch (IOException expected) { }
            check(untouched.size() == 1 && untouched.toByteArray()[0] == 7, "Invalid export leaves destination untouched");
        }

        // --- Round trip: write then read reproduces name and ordered points exactly ---
        double[][] points = {{41.384210, 2.179990}, {-41.5, -2.25}, {-0.0, 123.456789}};
        GpxRoute original = new GpxRoute("Trip & <friends>", points);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        GpxCodec.write(out, original);
        check(java.util.Arrays.equals(out.toByteArray(), GpxCodec.encode(original)), "Preflight and stream export match");
        GpxRoute unicode = new GpxRoute("Rota \uD83D\uDE80", points);
        check(GpxCodec.read(new ByteArrayInputStream(GpxCodec.encode(unicode)), "ignored").get(0).name.equals(unicode.name), "Supplementary Unicode round-trips");
        List<GpxRoute> back = GpxCodec.read(new ByteArrayInputStream(out.toByteArray()), "ignored");
        check(back.size() == 1, "Written GPX reads back as one route");
        check(back.get(0).name.equals("Trip & <friends>"), "Name escaping round-trips");
        double[][] r = back.get(0).points();
        check(r.length == points.length, "Round-trip point count matches");
        check(java.util.Arrays.deepEquals(points,r),"Exact numeric round trip, including signed zero");
        for (int i = 0; i < points.length; i++)
            check(r[i][0] == points[i][0] && r[i][1] == points[i][1], "Round-trip point " + i + " matches exactly");

        System.out.println("PASS: GpxCodec parsing, security limits and round-trip");

        // --- Optional: the user's real sample at the repository root ---
        if (args.length > 0 && args[0] != null && !args[0].isEmpty()) {
            Path sample = Paths.get(args[0]);
            if (Files.isRegularFile(sample)) {
                try (InputStream in = Files.newInputStream(sample)) {
                    List<GpxRoute> routes = GpxCodec.read(in, "Barcelona");
                    check(routes.size() == 1, "Sample waypoints collapse into a single route");
                    GpxRoute route = routes.get(0);
                    check(route.size() > 100 && route.size() <= GpxCodec.MAX_POINTS, "Sample point count is bounded");
                    double[][] s = route.points();
                    check(near(s[0][0], 41.384210) && near(s[0][1], 2.179990), "Sample first point preserved in order");
                    check(near(s[s.length - 1][0], 41.377620) && near(s[s.length - 1][1], 2.184080), "Sample last point preserved in order");
                    for (double[] q : s) check(Math.abs(q[0]) <= 90 && Math.abs(q[1]) <= 180, "Every sample coordinate is in range");
                }
                System.out.println("PASS: GpxCodec parses the Barcelona sample (" + Paths.get(args[0]) + ")");
            } else {
                System.out.println("SKIP: sample not found at " + sample);
            }
        }
    }
}
