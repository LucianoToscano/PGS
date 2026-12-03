"""Exercise the diagnostic hook callback on a JVM; real ART installation needs device testing."""
import subprocess
import tempfile
import unittest
from pathlib import Path

from test_control_java import java_tools

ROOT = Path(__file__).resolve().parents[1]

STUBS = {
    'dev/pgs/NativeJavaHooks.java': '''package dev.pgs;
import java.lang.reflect.Method;
final class NativeJavaHooks {
 static PermissionRequestTrace.Handler handler;
 static int installs;
 static boolean ready(){return true;}
 static Method hook(Method target,Object owner,Method callback){
  if(!target.getName().equals("requestPermissions") || !callback.getName().equals("invoke")) throw new AssertionError();
  handler=(PermissionRequestTrace.Handler) owner; installs++; return target;
 }
}
''',
    'android/app/Activity.java': '''package android.app;
public class Activity {
 public String[] received; public int code,calls; public RuntimeException failure;
 public final void requestPermissions(String[] permissions,int requestCode){received=permissions;code=requestCode;calls++;if(failure!=null)throw failure;}
}
''',
    'android/util/Log.java': '''package android.util;
public class Log {
 public static String last; public static int count; public static boolean fail;
 public static int i(String tag,String msg){if(fail)throw new RuntimeException("log failure");last=tag+":"+msg;count++;return 0;}
}
''',
}


class PermissionRequestTraceJavaTests(unittest.TestCase):
    def test_diagnostic_installation_failure_does_not_abort_startup(self):
        source=(ROOT/'src/dev/pgs/BootstrapProvider.java').read_text(encoding='utf-8')
        section=source.split("// Task 493 diagnostic branch only.",1)[1].split("// Host native core;",1)[0]
        self.assertIn("if(!PgAssets.rooted())",section)
        self.assertIn("try {",section)
        self.assertIn("catch(Throwable failure)",section)
        self.assertIn("PermissionRequestTrace.install()",section)
        self.assertNotIn("throw ",section)
        self.assertNotIn("requestPermissions(",section)

    def test_trace_forwards_original_request(self):
        compiler, runtime = java_tools()
        with tempfile.TemporaryDirectory(prefix='pgs-perm-trace-') as directory:
            work = Path(directory)
            sources = []
            for relative, content in STUBS.items():
                source = work / relative
                source.parent.mkdir(parents=True, exist_ok=True)
                source.write_text(content, encoding='utf-8')
                sources.append(source)
            sources.append(ROOT / 'src/dev/pgs/PermissionRequestTrace.java')
            sources.append(ROOT / 'test/PermissionRequestTraceTest.java')
            classes = work / 'classes'
            compiled = subprocess.run([str(compiler), '-encoding', 'UTF-8', '-d', str(classes),
                                       *map(str, sources)], capture_output=True, text=True, timeout=30)
            self.assertEqual(compiled.returncode, 0, compiled.stdout + compiled.stderr)
            tested = subprocess.run([str(runtime), '-cp', str(classes), 'dev.pgs.PermissionRequestTraceTest'],
                                    capture_output=True, text=True, timeout=15)
            self.assertEqual(tested.returncode, 0, tested.stdout + tested.stderr)
            self.assertIn('PASS permission trace', tested.stdout)


if __name__ == '__main__':
    unittest.main()
