"""Compile both real battle controllers with the existing host boundary shells."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools

ROOT = Path(__file__).resolve().parents[1]
HERE = ROOT / "test"

class BattleSessionGateJavaTests(unittest.TestCase):
    def test_concurrent_admission(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory(prefix="pgs-battle-session-") as directory:
            work = Path(directory)
            sources = []
            for original in sorted((HERE / "auto_raid_stubs").rglob("*.java")):
                if original.name == "AutoMax.java":
                    continue
                source = original.read_text(encoding="utf-8")
                if original.name == "Control.java":
                    anchor = "public static boolean automationPlanning() { return planning; }"
                    self.assertIn(anchor, source)
                    source = source.replace(anchor, """public static volatile java.util.concurrent.CyclicBarrier preflight;
    public static boolean automationPlanning() {
        java.util.concurrent.CyclicBarrier barrier=preflight;
        if(barrier!=null)try{barrier.await(5,java.util.concurrent.TimeUnit.SECONDS);}
        catch(Exception e){throw new AssertionError(e);}
        return planning;
    }
    public static void autoMaxTravel(long received,long serial,double lat,double lon) {
        AutoMax.travel(received,serial,lat,lon);
    }""")
                if original.name == "JSONObject.java":
                    anchor = "    public int optInt("
                    self.assertIn(anchor, source)
                    source = source.replace(anchor, "    public boolean has(String key){return values.containsKey(key);}\n"+anchor)
                target = work / original.relative_to(HERE / "auto_raid_stubs")
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text(source, encoding="utf-8")
                sources.append(target)
            i18n = work / "dev/pgs/I18n.java"
            i18n.write_text("package dev.pgs; public final class I18n {public static String t(String s){return s;}public static String format(String s,Object... a){return String.format(java.util.Locale.US,s,a);}}", encoding="utf-8")
            sources.append(i18n)
            sources += [ROOT / "src/dev/pgs" / name for name in (
                "AutoRaid.java","AutoRaidPreferences.java","AutoMax.java","AutoMaxPreferences.java","MotionEngine.java")]
            sources.append(HERE / "BattleSessionGateTest.java")
            result = subprocess.run([str(compiler),"-encoding","UTF-8","-d",directory,*map(str,sources)],
                                    capture_output=True,text=True,timeout=60)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result = subprocess.run([str(runtime),"-ea","-cp",directory,"dev.pgs.BattleSessionGateTest"],
                                    capture_output=True,text=True,timeout=60)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            self.assertIn("PASS BattleSessionGate:",result.stdout)
