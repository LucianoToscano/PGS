package dev.pgs;
import java.util.Map;
public class PgsCaptureCheck {
    static Map<String,Object> build(boolean catches, boolean position, boolean virtual, String kind, double lat) {
        return PgsLiveShareCapture.build(catches,position,virtual,"1234567890abcdef",123,54,0,0,false,15,11,13,431,0.49985844,kind,"WildPokemon",lat,20);
    }
    public static void main(String[] args) {
        assert build(false,true,true,"wild",10)==null;
        assert build(true,true,false,"wild",10)==null;
        assert build(true,true,true,"gbl",10)==null;
        assert !build(true,false,true,"wild",10).containsKey("lat");
        assert !build(true,true,true,"wild",Double.NaN).containsKey("lat");
        Map<String,Object> event=build(true,true,true,"encounter",10);
        assert event.get("kind").equals("wild") && event.get("level").equals(14.0);
        assert event.get("lat").equals(10.0);
    }
}
