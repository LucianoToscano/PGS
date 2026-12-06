package dev.pgs;
import java.util.Map;
public class PgsCaptureCheck {
    static Map<String,Object> build(boolean catches, boolean position, boolean virtual, String kind, double lat) {
        return PgsLiveShareCapture.build(catches,position,virtual,"1234567890abcdef",123,54,0,0,false,15,11,13,431,0.49985844,kind,"WildPokemon",lat,20,"");
    }
    static Map<String,Object> buildEncounter(boolean encounters, boolean position, boolean virtual, String kind, String source, double lat) {
        return PgsLiveShareCapture.buildEncounter(encounters,position,virtual,"1234567890abcdef",123,54,0,0,false,15,11,13,431,0.49985844,kind,source,"987654321",lat,20);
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
        Map<String,Object> withId=PgsLiveShareCapture.build(true,true,true,"1234567890abcdef",123,54,0,0,false,15,11,13,431,0.49985844,"wild","WildPokemon",10,20,"424242");
        assert withId.get("encounter_id").equals("424242");
        assert build(true,true,true,"wild",10).get("encounter_id")==null;

        assert buildEncounter(false,true,true,"wild","shiny-scan",10)==null;
        assert buildEncounter(true,true,false,"wild","shiny-scan",10)==null;
        assert buildEncounter(true,true,true,"raid","wild",10)==null;
        assert buildEncounter(true,true,true,"wild","manual",10)==null;
        Map<String,Object> enc=buildEncounter(true,true,true,"wild","shiny-scan",10);
        assert enc.get("type").equals("encounter") && enc.get("kind").equals("wild") && enc.get("source").equals("shiny-scan");
        assert enc.get("encounter_id").equals("987654321");
        assert enc.get("lat").equals(10.0);
        Map<String,Object> noIv=PgsLiveShareCapture.buildEncounter(true,false,true,"1234567890abcdef",123,54,0,0,false,null,null,null,null,null,"lure","vgp","",Double.NaN,Double.NaN);
        assert noIv.get("iv")==null && noIv.get("cp")==null && noIv.get("level")==null && !noIv.containsKey("lat");
        assert noIv.get("kind").equals("lure");
        assert !PgsLiveShareCapture.validEncounterSource("manual");
        assert PgsLiveShareCapture.validEncounterSource("shundo");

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
        String encLine = PgsLiveShareCapture.formatEncounterLine(25,"Pikachu",true,15,15,15,500,20.0,"wild","shiny-scan",true,false);
        assert encLine.contains("#025 Pikachu ★") && encLine.contains("100.0% (15/15/15)") && encLine.contains("shiny-scan") && encLine.contains("pin");
        String encUnknown = PgsLiveShareCapture.formatEncounterLine(25,"Pikachu",false,-1,-1,-1,-1,-1,"lure","vgp",false,false);
        assert encUnknown.contains("IV ?") && !encUnknown.contains("CP") && !encUnknown.contains("Lv ");
    }
}
