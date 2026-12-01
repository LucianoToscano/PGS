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

        double[] ok = PgsLiveShareCapture.verifiedEncounterCoordinates(-23.55052, -46.633308, -23.551, -46.634);
        assert ok != null && ok[0] == -23.55052 && ok[1] == -46.633308;
        assert PgsLiveShareCapture.verifiedEncounterCoordinates(Double.NaN, -46.633308, -23.551, -46.634) == null;
        assert PgsLiveShareCapture.verifiedEncounterCoordinates(35.6895, 139.6917, -23.551, -46.634) == null;
        assert PgsLiveShareCapture.verifiedEncounterCoordinates(0.0, 0.0, 0.001, 0.001) == null;

        assert "snipe".equals(PgsLiveShareCapture.activityOf(false,false,false,true,true,true,true,true));
        assert "snipe".equals(PgsLiveShareCapture.activityOf(true,true,true,true,true,true,true,true));
        assert "teleport".equals(PgsLiveShareCapture.activityOf(false,false,false,false,false,false,true,false));
        assert "walk".equals(PgsLiveShareCapture.activityOf(false,false,false,false,false,false,false,true));
        assert "idle".equals(PgsLiveShareCapture.activityOf(false,false,false,false,false,false,false,false));

        assert PgsLiveShareCapture.validAlias("");
        assert PgsLiveShareCapture.validAlias("PGS_Tester-01");
        assert !PgsLiveShareCapture.validAlias("user@example.com");
        assert PgsLiveShareCapture.ivPercent(15,15,15) == 100.0;
        String summary = PgsLiveShareCapture.formatCatchLine(25,"Pikachu",true,15,15,15,500,20.0,"wild",true);
        assert summary.contains("#025 Pikachu ★") && summary.contains("100.0% (15/15/15)") && summary.contains("Lv 20");
    }
}
