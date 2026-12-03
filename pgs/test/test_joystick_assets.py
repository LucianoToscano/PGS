"""Pin the supplied joystick PNGs and cover all asset packaging paths."""
import hashlib
from pathlib import Path
import shutil
import struct
import sys
import tempfile
import unittest
from unittest.mock import patch

PROJECT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT))
import build


class JoystickAssetTests(unittest.TestCase):
    def test_original_bytes_and_dimensions(self):
        expected = {
            'ui_pic_joystick_right_pad.png': (300, 300),
            'ui_pic_joystick_control_ball_mini.png': (50, 50),
            'ui_pic_joystick_arrow.png': (588, 588),
        }
        assets = build.joystick_assets()
        self.assertEqual(set(assets), {'pgs/joystick/' + name for name in expected} | {'pgs/joystick/NOTICE.txt'})
        for name, dimensions in expected.items():
            data = assets['pgs/joystick/' + name].read_bytes()
            self.assertEqual(data[:8], b'\x89PNG\r\n\x1a\n')
            self.assertEqual(struct.unpack('>II', data[16:24]), dimensions)
            self.assertEqual(hashlib.sha256(data).hexdigest(), build.JOYSTICK_ASSET_DIGESTS[name])

    def test_missing_or_changed_sprite_fails_packaging(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            shutil.copytree(PROJECT / 'assets/joystick', root / 'assets/joystick')
            target = root / 'assets/joystick/ui_pic_joystick_arrow.png'
            with patch.object(build, 'ROOT', root):
                self.assertEqual(len(build.joystick_assets()), 4)
                target.write_bytes(b'changed')
                with self.assertRaisesRegex(RuntimeError, 'original joystick sprite'):
                    build.joystick_assets()
                target.unlink()
                with self.assertRaisesRegex(RuntimeError, 'original joystick sprite'):
                    build.joystick_assets()

    def test_all_packagers_and_runtime_reader(self):
        for name in ('build.py', 'nonroot.py', 'rooted.py'):
            self.assertIn('joystick_assets().items()', (PROJECT / name).read_text(encoding='utf-8'), name)
        source = (PROJECT / 'src/dev/pgs/Pad.java').read_text(encoding='utf-8')
        for name in build.JOYSTICK_ASSET_DIGESTS:
            self.assertIn('loadJoystickSprite("' + name + '")', source)
        self.assertIn('PgAssets.open(getContext(), "pgs/joystick/" + name)', source)
        self.assertIn('canvas.rotate(angle,cx,cy)', source)
        self.assertIn('float knobRadius = radius * .36f;', source)
        self.assertIn('new LinearLayout.LayoutParams(dp(100), dp(100))', source)
        self.assertIn('paint.setColor(0x44000000)', source)
        self.assertIn('gripPaint.setColor(Color.WHITE)', source)
        self.assertEqual(source.count('canvas.drawRect(left, cy'), 2)
        self.assertIn('stick.setAlpha(1f)', source)
        self.assertIn('radius*1.23f', source)
        self.assertIn('lockState.onDownAt(e.getPointerId(0), rawDownX, rawDownY, e.getEventTime())', source)
        self.assertEqual(source.count('armCenterIfDue(e.getEventTime())'), 2)


if __name__ == '__main__':
    unittest.main()
