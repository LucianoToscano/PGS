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
            fixture.write_text("package dev.pgs;\nimport java.util.*;\npublic final class CalendarMonthWindowTest {\n    static void check(boolean b) { if(!b) throw new AssertionError(); }\n    static long date(TimeZone zone,int year,int month,int day,int hour) {\n        Calendar c=new GregorianCalendar(zone); c.clear(); c.set(year,month-1,day,hour,0,0); return c.getTimeInMillis();\n    }\n    public static void main(String[] args) {\n        TimeZone utc=TimeZone.getTimeZone(\"UTC\"), ny=TimeZone.getTimeZone(\"America/New_York\");\n        long start=date(utc,2028,2,1,0), now=date(utc,2028,2,29,12), late=date(utc,2028,2,28,0);\n        CalendarMonthWindow full=CalendarMonthWindow.at(now,utc,start,now);\n        check(full.startMs==start && full.coveredMs==28L*86400000+12L*3600000 && !full.partial);\n        CalendarMonthWindow partial=CalendarMonthWindow.at(now,utc,late,now);\n        check(partial.coveredMs==36L*3600000 && partial.partial);\n        check(CalendarMonthWindow.at(now,utc,0,now).coveredMs==0);\n        check(CalendarMonthWindow.at(now,utc,late,now+1).coveredMs==0);\n        check(CalendarMonthWindow.at(now,utc,now,late).coveredMs==0);\n        long march=date(ny,2028,3,31,0), marchStart=date(ny,2028,3,1,0);\n        CalendarMonthWindow dst=CalendarMonthWindow.at(march,ny,marchStart,march);\n        check(dst.startMs==marchStart && dst.coveredMs==30L*86400000-3600000);\n        long jan=date(utc,2029,1,2,0);\n        check(CalendarMonthWindow.at(jan,utc,start,jan).startMs==date(utc,2029,1,1,0));\n    }\n}\n", encoding='utf-8')
            source = ROOT / 'src/dev/pgs/CalendarMonthWindow.java'
            result = subprocess.run([str(compiler), '-encoding', 'UTF-8', '-d', work, str(source), str(fixture)], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([str(runtime), '-cp', work, 'dev.pgs.CalendarMonthWindowTest'], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
