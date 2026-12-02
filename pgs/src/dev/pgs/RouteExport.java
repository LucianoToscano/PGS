package dev.pgs;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

/** Explicit, local export of one immutable route. No account identifiers, history or device metadata. */
final class RouteExport {
    private RouteExport(){}
    enum Format {
        GPX(".gpx","application/gpx+xml"),CSV(".csv","text/csv"),
        JSON(".json","application/json"),TEXT(".txt","text/plain");
        final String extension,mime;
        Format(String extension,String mime){this.extension=extension;this.mime=mime;}
    }
    static byte[] encode(GpxRoute route,Format format)throws IOException{
        if(route==null||format==null)throw new IOException("Missing route or export format.");
        cancelled();
        if(format==Format.GPX)return GpxCodec.encode(route);
        StringBuilder out=new StringBuilder();
        if(format==Format.CSV)out.append("index,latitude,longitude\r\n");
        if(format==Format.JSON){
            out.append("{\"version\":1,\"name\":");quote(out,route.name);out.append(",\"points\":[");
        }
        double[][] points=route.points();
        for(int i=0;i<points.length;i++){
            cancelled();
            String lat=decimal(points[i][0]),lon=decimal(points[i][1]);
            if(format==Format.JSON){
                if(i>0)out.append(',');
                out.append('[').append(lat).append(',').append(lon).append(']');
            }else if(format==Format.CSV)out.append(i+1).append(',').append(lat).append(',').append(lon).append("\r\n");
            else out.append(lat).append(',').append(lon).append('\n');
            if(out.length()>GpxCodec.MAX_BYTES)throw new IOException("Route export exceeds the size limit.");
        }
        if(format==Format.JSON)out.append("]}\n");
        byte[] encoded=out.toString().getBytes(StandardCharsets.UTF_8);
        if(encoded.length>GpxCodec.MAX_BYTES)throw new IOException("Route export exceeds the size limit.");
        cancelled();
        return encoded;
    }
    private static String decimal(double value){
        // Locale-independent decimal, no scientific notation. Preserve signed zero as well.
        if(value==0)return Double.toString(value);
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
    private static void quote(StringBuilder out,String value){
        out.append('"');
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            if(c=='"'||c=='\\')out.append('\\').append(c);
            else if(c<32||c>126){
                out.append("\\u");
                for(int shift=12;shift>=0;shift-=4)out.append("0123456789abcdef".charAt((c>>shift)&15));
            }else out.append(c);
        }
        out.append('"');
    }
    private static void cancelled()throws InterruptedIOException{
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Route export cancelled.");
    }
}
