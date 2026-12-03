"""Isolated host JVM checks for PGS #507."""
from pathlib import Path
import subprocess
import tempfile
import unittest
from test_control_java import java_tools

ROOT = Path(__file__).resolve().parents[1]

class BackupPreviewCountsTests(unittest.TestCase):
    def test_contract(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory() as work:
            fixture = Path(work) / 'BackupPreviewCountsTest.java'
            fixture.write_text("package dev.pgs;\nimport java.util.*;\npublic final class BackupPreviewCountsTest {\n    static void check(boolean b) { if(!b) throw new AssertionError(); }\n    public static void main(String[] args) {\n        Map<String,Object> current=new HashMap<>(), incoming=new HashMap<>();\n        current.put(\"same\", true); current.put(\"change\", \"old\"); current.put(\"type\", 1);\n        current.put(\"keep\", \"untouched\");\n        incoming.put(\"same\", true); incoming.put(\"change\", \"new\"); incoming.put(\"add\", 2);\n        incoming.put(\"type\", \"1\"); incoming.put(\"secret\", \"synthetic\"); incoming.put(\"bad\", Double.NaN);\n        Set<String> allowed=new HashSet<>(Arrays.asList(\"same\",\"change\",\"add\",\"type\",\"keep\",\"bad\"));\n        Map<String,Object> before=new HashMap<>(current), source=new HashMap<>(incoming);\n        BackupPreviewCounts c=BackupPreviewCounts.compare(current,incoming,allowed);\n        check(c.added==1 && c.unchanged==1 && c.conflicts==1 && c.invalid==3);\n        check(before.equals(current) && source.equals(incoming));\n        BackupPreviewCounts empty=BackupPreviewCounts.compare(current,Collections.emptyMap(),allowed);\n        check(empty.added==0 && empty.conflicts==0 && empty.unchanged==0 && empty.invalid==0);\n        Map<String,Object> stored=new HashMap<>(), imported=new HashMap<>();\n        stored.put(\"same\",0.25f); stored.put(\"changed\",0.5f);\n        imported.put(\"same\",0.25d); imported.put(\"changed\",0.75d); imported.put(\"add\",0.125d);\n        imported.put(\"bad\",Double.NaN); imported.put(\"range\",1.1d);\n        Set<String> group=new HashSet<>(imported.keySet());\n        Map<String,Object> beforeStored=new HashMap<>(stored), beforeImported=new HashMap<>(imported);\n        BackupPreviewCounts f=BackupPreviewCounts.comparePreferenceGroup(stored,imported,group,true);\n        check(f.unchanged==1&&f.conflicts==1&&f.added==1&&f.invalid==2);\n        check(beforeStored.equals(stored)&&beforeImported.equals(imported));\n        stored.clear(); imported.clear(); stored.put(\"same\",2); imported.put(\"same\",2L);\n        imported.put(\"add\",3.0d); imported.put(\"bad\",3.1d); imported.put(\"range\",2147483648L);\n        BackupPreviewCounts i=BackupPreviewCounts.comparePreferenceGroup(stored,imported,group,false);\n        check(i.unchanged==1&&i.added==1&&i.conflicts==0&&i.invalid==2);\n        check(BackupPreviewCounts.compare(stored,imported,group).invalid==1);\n    }\n}\n", encoding='utf-8')
            source = ROOT / 'src/dev/pgs/BackupPreviewCounts.java'
            result = subprocess.run([str(compiler), '-encoding', 'UTF-8', '-d', work, str(source), str(fixture)], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([str(runtime), '-cp', work, 'dev.pgs.BackupPreviewCountsTest'], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
