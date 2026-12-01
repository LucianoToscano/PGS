package dev.pgs;

public class CoordinateInputCheck {
    public static void main(String[] args) {
        double[] plain = CoordinateInput.parse("42.647372, 23.337947");
        assert plain[0] == 42.647372 && plain[1] == 23.337947;

        double[] parens = CoordinateInput.parse("(-23.550520, -46.633308)");
        assert parens[0] == -23.550520 && parens[1] == -46.633308;

        double[] geo = CoordinateInput.parse("geo:0,0?q=35.689487,139.691706(Shinjuku)");
        assert geo[0] == 35.689487 && geo[1] == 139.691706;
        assert "geo".equals(CoordinateInput.sourceKind("geo:35.689487,139.691706"));

        // Google Maps pin (!3d/!4d) must win over @ camera viewport
        double[] gPin = CoordinateInput.parse(
            "https://www.google.com/maps/place/Spot/@35.680000,139.690000,15z/data=!3m1!4b1!4m5!3m4!1s0x0:0x0!8m2!3d35.689487!4d139.691706");
        assert gPin[0] == 35.689487 && gPin[1] == 139.691706;
        assert "google_maps".equals(CoordinateInput.sourceKind("https://www.google.com/maps?q=10,20"));

        double[] osm = CoordinateInput.parse("https://www.openstreetmap.org/#map=17/48.858370/2.294481");
        assert osm[0] == 48.858370 && osm[1] == 2.294481;
        assert "osm".equals(CoordinateInput.sourceKind("https://www.openstreetmap.org/?mlat=48.85837&mlon=2.294481"));

        double[] waze = CoordinateInput.parse("https://waze.com/ul?ll=-5.794478,-35.211000&navigate=yes");
        assert waze[0] == -5.794478 && waze[1] == -35.211000;
        assert "waze".equals(CoordinateInput.sourceKind("https://waze.com/ul?ll=-5.794478,-35.211000"));

        assert CoordinateInput.shortLink("https://maps.app.goo.gl/AbCdEf12345");
        assert CoordinateInput.find("https://maps.app.goo.gl/AbCdEf12345") == null;
        assert CoordinateInput.find("https://example.invalid/?q=10,20") == null;
        assert CoordinateInput.find("https://www.google.com.example.invalid/maps?q=10,20") == null;
        assert CoordinateInput.find("https://www.google.com@evil.invalid/maps?q=10,20") == null;
        assert CoordinateInput.containsLink("https://example.invalid/?private=abc");
        assert CoordinateInput.containsLink("geo:bad");
        assert CoordinateInput.shortLink("https://www.waze.com/ul/abc");
        assert CoordinateInput.find("Central Park") == null;
        assert CoordinateInput.find("10 Downing Street, London") == null;
    }
}
