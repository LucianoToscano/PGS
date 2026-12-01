package dev.pgs;

import java.net.URLDecoder;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Offline coordinate & map-URI extractor.
 *
 * <p>Accepts decimal {@code "lat, lon"} / {@code "lat lon"} pairs, {@code geo:} URIs, and explicit
 * {@code http(s)://} map links (Google Maps {@code !3d/!4d}, {@code @lat,lon}, {@code ?q=},
 * OpenStreetMap {@code mlat/mlon} & {@code #map=z/lat/lon}, Apple Maps, Waze) without performing
 * any network requests or following URL shorteners.
 */
final class CoordinateInput {
    private static final String DEC = "[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)";
    private static final Pattern NUM_TOKEN = Pattern.compile("^" + DEC + "$");
    private static final Pattern URL_IN_TEXT = Pattern.compile("(?i)https?://[^\\s<>\"']+");
    private static final Pattern GEO_IN_TEXT = Pattern.compile("(?i)\\bgeo:[^\\s<>\"']+");
    private static final Pattern GMAPS_PIN = Pattern.compile("!3d(" + DEC + ")!4d(" + DEC + ")");
    private static final Pattern GMAPS_AT = Pattern.compile("@(" + DEC + "),(" + DEC + ")(?:[,/]|$)");
    private static final Pattern GMAPS_PATH = Pattern.compile("/(?:search|place)/(" + DEC + "),\\+?(" + DEC + ")(?:[/ destination?&#]|$)");
    private static final Pattern OSM_HASH = Pattern.compile("#map=[0-9.]+/(" + DEC + ")/(" + DEC + ")");
    private static final Pattern LEADING_PAIR = Pattern.compile("^\\s*\\(?\\s*(" + DEC + ")\\s*[,\\s]\\s*(" + DEC + ")(?:$|\\s|\\)|\\(|,)");

    private CoordinateInput() {}

    static double[] parse(String input) {
        String text = input == null ? "" : input.trim();
        if (text.isEmpty()) throw new IllegalArgumentException("Enter latitude, longitude");

        Matcher geo = GEO_IN_TEXT.matcher(text);
        if (text.regionMatches(true, 0, "geo:", 0, 4) || geo.find()) {
            String uri = text.regionMatches(true, 0, "geo:", 0, 4) ? text : geo.group();
            double[] fromGeo = parseGeoUri(uri);
            if (fromGeo != null) return fromGeo;
            throw new IllegalArgumentException("Invalid geo: coordinate URI");
        }

        Matcher urlMatcher = URL_IN_TEXT.matcher(text);
        if (urlMatcher.find()) {
            String url = trimTrailingPunctuation(urlMatcher.group());
            double[] fromUrl = parseMapUrl(url);
            if (fromUrl != null) return fromUrl;
            if (isShortenedMapUrl(url)) {
                throw new IllegalArgumentException("Shortened map link has no coordinates; paste full URL or lat, lon");
            }
            throw new IllegalArgumentException("Map link does not contain explicit coordinates");
        }

        return parsePairStrict(text);
    }

    /** The coordinates in a search box entry, or null when the text is something else (a place name). */
    static double[] find(String input) {
        try { return parse(input); } catch (IllegalArgumentException notCoordinates) { return null; }
    }

    /** True when the input contains a known shortened map link that carries no offline coordinates. */
    static boolean shortLink(String input) {
        if (input == null) return false;
        Matcher m = URL_IN_TEXT.matcher(input.trim());
        if (!m.find()) return false;
        String url = trimTrailingPunctuation(m.group());
        return parseMapUrl(url) == null && isShortenedMapUrl(url);
    }

    /** Provenance tag for UI preview, or null when input does not resolve to offline coordinates. */
    static String sourceKind(String input) {
        if (find(input) == null) return null;
        String text = input.trim();
        if (text.regionMatches(true, 0, "geo:", 0, 4) || GEO_IN_TEXT.matcher(text).find()) return "geo";
        Matcher m = URL_IN_TEXT.matcher(text);
        if (m.find()) {
            return mapHostKind(trimTrailingPunctuation(m.group()));
        }
        return "coordinates";
    }

    private static double[] parsePairStrict(String text) {
        String body = text;
        if (body.length() >= 2 && body.charAt(0) == '(' && body.charAt(body.length() - 1) == ')') {
            body = body.substring(1, body.length() - 1).trim();
        }
        // "lat, lon" or, as copied from many maps and chats, "lat lon".
        String[] parts = body.indexOf(',') >= 0 ? body.split(",", -1) : body.split("\\s+", -1);
        if (parts.length != 2) throw new IllegalArgumentException("Enter latitude, longitude");
        double[] point = new double[2];
        for (int i = 0; i < 2; i++) {
            String value = parts[i].trim();
            if (!NUM_TOKEN.matcher(value).matches())
                throw new IllegalArgumentException("Enter numeric latitude, longitude");
            point[i] = Double.parseDouble(value);
        }
        return validated(point[0], point[1]);
    }

    private static double[] parseGeoUri(String uri) {
        String rest = uri.substring(4);
        int qIdx = rest.indexOf('?');
        String path = qIdx >= 0 ? rest.substring(0, qIdx) : rest;
        String query = qIdx >= 0 ? rest.substring(qIdx + 1) : "";
        int semi = path.indexOf(';');
        if (semi >= 0) path = path.substring(0, semi);

        double[] qCoords = extractQueryPair(query, "q");
        if (qCoords != null) return qCoords;

        String[] coords = decode(path).split(",", -1);
        if (coords.length < 2 || coords.length > 3) return null;
        return tryValidated(coords[0].trim(), coords[1].trim());
    }

    /** Recognize actual map-provider hosts; never infer a provider from arbitrary query text. */
    private static String mapHostKind(String url) {
        try {
            URI u=URI.create(url);String host=u.getHost(), path=u.getPath();
            if(host==null||u.getUserInfo()!=null)return null;
            host=host.toLowerCase(Locale.ROOT);
            if(host.equals("maps.apple.com"))return "apple_maps";
            if(host.equals("openstreetmap.org")||host.equals("www.openstreetmap.org")||host.equals("osm.org")||host.equals("www.osm.org"))return "osm";
            if(host.equals("waze.com")||host.equals("www.waze.com"))return "waze";
            if(host.matches("(?:maps\\.)?google\\.(?:com|[a-z]{2}|com\\.[a-z]{2}|co\\.[a-z]{2})")&&
                (host.startsWith("maps.")||path!=null&&path.startsWith("/maps")))return "google_maps";
            if(host.matches("www\\.google\\.(?:com|[a-z]{2}|com\\.[a-z]{2}|co\\.[a-z]{2})")&&path!=null&&path.startsWith("/maps"))return "google_maps";
        }catch(IllegalArgumentException ignored){}
        return null;
    }

    /** Any pasted URL or geo URI that could contain private parameters stays local. */
    static boolean containsLink(String input) {
        return input!=null&&(URL_IN_TEXT.matcher(input).find()||GEO_IN_TEXT.matcher(input).find());
    }

    private static double[] parseMapUrl(String url) {
        if(mapHostKind(url)==null)return null;
        // 1. Google Maps explicit place pin (!3d<lat>!4d<lon>) takes priority over @ camera viewport.
        Matcher pin = GMAPS_PIN.matcher(url);
        double[] lastPin = null;
        while (pin.find()) {
            double[] candidate = tryValidated(pin.group(1), pin.group(2));
            if (candidate != null) lastPin = candidate;
        }
        if (lastPin != null) return lastPin;

        // 2. Query string parameters (?ll=, ?q=, ?query=, ?destination=, ?daddr=, ?center=, ?mlat=&mlon=).
        int qStart = url.indexOf('?');
        if (qStart >= 0) {
            int hash = url.indexOf('#', qStart);
            String query = hash >= 0 ? url.substring(qStart + 1, hash) : url.substring(qStart + 1);
            for (String key : new String[]{"ll", "q", "query", "destination", "daddr", "sll", "center", "viewpoint", "latlng"}) {
                double[] pair = extractQueryPair(query, key);
                if (pair != null) return pair;
            }
            double[] mlatLon = extractSeparateLatLon(query, "mlat", "mlon");
            if (mlatLon != null) return mlatLon;
            double[] latLon = extractSeparateLatLon(query, "lat", "lon");
            if (latLon != null) return latLon;
            double[] latLng = extractSeparateLatLon(query, "lat", "lng");
            if (latLng != null) return latLng;
        }

        // 3. Path /search/<lat>,<lon> or /place/<lat>,<lon>.
        Matcher pathMatcher = GMAPS_PATH.matcher(decode(url));
        if (pathMatcher.find()) {
            double[] p = tryValidated(pathMatcher.group(1), pathMatcher.group(2));
            if (p != null) return p;
        }

        // 4. OpenStreetMap #map=zoom/lat/lon fragment.
        Matcher osm = OSM_HASH.matcher(url);
        if (osm.find()) {
            double[] p = tryValidated(osm.group(1), osm.group(2));
            if (p != null) return p;
        }

        // 5. Google Maps @lat,lon camera viewport.
        Matcher at = GMAPS_AT.matcher(decode(url));
        if (at.find()) {
            double[] p = tryValidated(at.group(1), at.group(2));
            if (p != null) return p;
        }
        return null;
    }

    private static double[] extractQueryPair(String query, String targetKey) {
        if (query == null || query.isEmpty()) return null;
        for (String param : query.split("&")) {
            int eq = param.indexOf('=');
            if (eq <= 0) continue;
            String key = decode(param.substring(0, eq)).toLowerCase(Locale.ROOT);
            if (!targetKey.equals(key)) continue;
            String val = decode(param.substring(eq + 1)).trim();
            Matcher m = LEADING_PAIR.matcher(val);
            if (m.find()) {
                double[] p = tryValidated(m.group(1), m.group(2));
                if (p != null) return p;
            }
        }
        return null;
    }

    private static double[] extractSeparateLatLon(String query, String latKey, String lonKey) {
        String latVal = null, lonVal = null;
        for (String param : query.split("&")) {
            int eq = param.indexOf('=');
            if (eq <= 0) continue;
            String key = decode(param.substring(0, eq)).toLowerCase(Locale.ROOT);
            String val = decode(param.substring(eq + 1)).trim();
            if (latKey.equals(key)) latVal = val;
            else if (lonKey.equals(key)) lonVal = val;
        }
        return (latVal != null && lonVal != null) ? tryValidated(latVal, lonVal) : null;
    }

    private static boolean isShortenedMapUrl(String url) {
        try {
            URI u=URI.create(url);
            String host=u.getHost(),path=u.getPath();
            if(host==null||u.getUserInfo()!=null)return false;
            host=host.toLowerCase(Locale.ROOT);
            return host.equals("maps.app.goo.gl")||
                (host.equals("goo.gl")&&path!=null&&path.startsWith("/maps/"))||
                ((host.equals("waze.com")||host.equals("www.waze.com"))&&path!=null&&(path.equals("/ul")||path.startsWith("/ul/")));
        }catch(IllegalArgumentException ignored){return false;}
    }

    private static String trimTrailingPunctuation(String url) {
        int end = url.length();
        while (end > 0) {
            char c = url.charAt(end - 1);
            if (c == '.' || c == ',' || c == ';' || c == ')' || c == ']') end--;
            else break;
        }
        return url.substring(0, end);
    }

    private static String decode(String raw) {
        try {
            return URLDecoder.decode(raw.replace("+", "%20"), StandardCharsets.UTF_8.name());
        } catch (Exception malformed) {
            return raw;
        }
    }

    private static double[] tryValidated(String latRaw, String lonRaw) {
        if (!NUM_TOKEN.matcher(latRaw).matches() || !NUM_TOKEN.matcher(lonRaw).matches()) return null;
        try {
            return validated(Double.parseDouble(latRaw), Double.parseDouble(lonRaw));
        } catch (IllegalArgumentException outOfRange) {
            return null;
        }
    }

    private static double[] validated(double lat, double lon) {
        if (!Double.isFinite(lat) || Math.abs(lat) > 90)
            throw new IllegalArgumentException("Latitude must be between -90 and 90");
        if (!Double.isFinite(lon) || Math.abs(lon) > 180)
            throw new IllegalArgumentException("Longitude must be between -180 and 180");
        return new double[]{lat, lon};
    }
}
