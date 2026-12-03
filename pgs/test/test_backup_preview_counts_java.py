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
            fixture.write_text("package dev.pgs;\nimport java.util.*;\npublic final class BackupPreviewCountsTest {\n    static void check(boolean b) { if(!b) throw new AssertionError(); }\n    public static void main(String[] args) {\n        Map<String,Object> current=new HashMap<>(), incoming=new HashMap<>();\n        current.put(\"same\", true); current.put(\"change\", \"old\"); current.put(\"type\", 1);\n        current.put(\"keep\", \"untouched\");\n        incoming.put(\"same\", true); incoming.put(\"change\", \"new\"); incoming.put(\"add\", 2);\n        incoming.put(\"type\", \"1\"); incoming.put(\"secret\", \"synthetic\"); incoming.put(\"bad\", Double.NaN);\n        Set<String> allowed=new HashSet<>(Arrays.asList(\"same\",\"change\",\"add\",\"type\",\"keep\",\"bad\"));\n        Map<String,Object> before=new HashMap<>(current), source=new HashMap<>(incoming);\n        BackupPreviewCounts c=BackupPreviewCounts.compare(current,incoming,allowed);\n        check(c.added==1 && c.unchanged==1 && c.conflicts==1 && c.invalid==3);\n        check(before.equals(current) && source.equals(incoming));\n        BackupPreviewCounts empty=BackupPreviewCounts.compare(current,Collections.emptyMap(),allowed);\n        check(empty.added==0 && empty.conflicts==0 && empty.unchanged==0 && empty.invalid==0);\n    }\n}\n", encoding='utf-8')
            source = ROOT / 'src/dev/pgs/BackupPreviewCounts.java'
            result = subprocess.run([str(compiler), '-encoding', 'UTF-8', '-d', work, str(source), str(fixture)], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run([str(runtime), '-cp', work, 'dev.pgs.BackupPreviewCountsTest'], capture_output=True, text=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
