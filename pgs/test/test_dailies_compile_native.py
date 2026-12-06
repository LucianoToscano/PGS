"""Compile the production dailies translation unit with its real ABI headers."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]


class DailiesCompileTest(unittest.TestCase):
    @unittest.skipUnless(os.name == "posix" and shutil.which("g++"),
                         "requires Linux host C++ compiler")
    def test_production_translation_unit(self):
        with tempfile.TemporaryDirectory() as directory:
            stub = Path(directory) / "android"
            stub.mkdir()
            (stub / "log.h").write_text(
                "#pragma once\n#define ANDROID_LOG_INFO 4\n"
                "extern int __android_log_print(int, const char *, const char *, ...);\n",
                encoding="utf-8")
            result = subprocess.run(
                ["g++", "-std=c++17", "-fsyntax-only", "-I", directory,
                 str(ROOT / "native" / "dailies.cpp"), str(ROOT / "native" / "pokemon_dump.cpp")],
                capture_output=True, text=True, timeout=60)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
