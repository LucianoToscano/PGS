"""Isolated host JVM checks for PGS #517."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools

ROOT = Path(__file__).resolve().parents[1]

class CalendarMonthWindowTests(unittest.TestCase):
    def test_contract(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory() as work:
            fixture = Path(work) / 'CalendarMonthWindowTest.java'
            fixture.write_text("package dev.pgs;\nimport java.util.*;\npublic final class CalendarMonthWindowTest {\n    static void check(boolean b) { if(!b) throw new AssertionError(); }\n    static long date(TimeZone zone,int year,int month,int day,int hour) {\n        Calendar c=new GregorianCalendar(zone); c.clear(); c.set(year,month-1,day,hour,0,0); return c.getTimeInMillis();\n    }\n    public static void main(String[] args) {\n        TimeZone utc=TimeZone.getTimeZone(\"UTC\"), ny=TimeZone.getTimeZone(\"America/New_York\");\n        long start=date(utc,2028,2,1,0), now=date(utc,2028,2,29,12), late=date(utc,2028,2,28,0);\n        CalendarMonthWindow full=CalendarMonthWindow.at(now,utc,start,now);\n        check(full.startMs==start && full.coveredMs==28L*86400000+12L*3600000 && !full.partial);\n        CalendarMonthWindow partial=CalendarMonthWindow.at(now,utc,late,now);\n        check(partial.coveredMs==36L*3600000 && partial.partial);\n        check(CalendarMonthWindow.at(now,utc,0,now).coveredMs==0);\n        check(CalendarMonthWindow.at(now,utc,late,now+1).coveredMs==0);\n        check(CalendarMonthWindow.at(now,utc,now,late).coveredMs==0);\n        long march=date(ny,2028,3,31,0), marchStart=date(ny,2028,3,1,0);\n        CalendarMonthWindow dst=CalendarMonthWindow.at(march,ny,marchStart,march);\n        check(dst.startMs==marchStart && dst.coveredMs==30L*86400000-3600000);\n        long jan=date(utc,2029,1,2,0);\n        check(CalendarMonthWindow.at(jan,utc,start,jan).startMs==date(utc,2029,1,1,0));\n        CalendarMonthWindow.Accumulator acc=new CalendarMonthWindow.Accumulator();\n        double[] first={100,10,20,30,4,2,500}, next={140,12,24,33,5,3,560};\n        check(acc.record(start,utc,first)); check(acc.record(late,utc,next));\n        check(acc.changes(now,utc)[0]==40 && acc.changes(now,utc)[6]==60);\n        check(acc.coveredMs(now,utc)==late-start && acc.dustObserved());\n        CalendarMonthWindow.Accumulator restored=new CalendarMonthWindow.Accumulator();\n        restored.load(acc.save(),now,utc);\n        check(restored.changes(now,utc)[1]==2 && restored.coveredMs(now,utc)==late-start);\n        double[] unknown={150,13,25,34,5,3,-1}; check(restored.record(now,utc,unknown));\n        check(!restored.dustObserved() && restored.changes(now,utc)[0]==50);\n        check(restored.changes(march,utc)==null && restored.changes(now,ny)==null);\n        check(restored.record(march,utc,next)); check(restored.changes(march,utc)[0]==0);\n        check(restored.record(march-1000,utc,next)); check(restored.coveredMs(march,utc)==0);\n        restored.load(acc.save(),start,utc); check(restored.changes(start,utc)==null);\n        restored.load(acc.save()+\";bad\",now,utc); check(restored.changes(now,utc)==null);\n        restored.load(acc.save(),now,ny); check(restored.changes(now,ny)==null);\n    }\n}\n", encoding='utf-8')
            source = ROOT / 'src/dev/pgs/CalendarMonthWindow.java'
            result = subprocess.run([str(compiler), '-encoding', 'UTF-8', '-d', work, str(source), str(fixture)], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([str(runtime), '-cp', work, 'dev.pgs.CalendarMonthWindowTest'], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
