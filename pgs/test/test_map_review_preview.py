"""Verify the independent preview boundary; physical Android review is separate."""
from pathlib import Path
import unittest

ROOT=Path(__file__).resolve().parents[1]

class MapReviewPreviewTests(unittest.TestCase):
    def test_review_entry_is_isolated(self):
        entry=(ROOT/"src/dev/pgs/MapReviewPreview.java").read_text(encoding="utf-8")
        preview=(ROOT/"src/dev/pgs/PreviewActivity.java").read_text(encoding="utf-8")
        dialog=(ROOT/"src/dev/pgs/WorldMapDialog.java").read_text(encoding="utf-8")
        self.assertIn('"dev.pgs.preview".equals(name)||"dev.pgs.vector.preview".equals(name)',entry)
        self.assertIn('if(!allowed(owner))throw new IllegalArgumentException("Preview only")',entry)
        self.assertIn('if(MapReviewPreview.allowed(this))',preview)
        self.assertIn('MapReviewPreview.open(this,night)',preview)
        self.assertIn('if(!MapReviewPreview.allowed(activity)||demo==null||!demo.demo())',dialog)
        self.assertIn('.putBoolean("lightweightVector",true)',entry)
        self.assertIn('return false;',entry)
        self.assertIn('public boolean demo(){return true;}',entry)
        self.assertNotIn("NativeRuntimeTransport",entry)
        self.assertNotIn("LocationManager",entry)
        self.assertNotIn("BootstrapProvider",entry)

    def test_native_sdk_stays_restricted(self):
        seam=(ROOT/"src/dev/pgs/MapBackdrop.java").read_text(encoding="utf-8")
        self.assertIn('"dev.pgs.vector.preview".equals(context.getPackageName())',seam)
        self.assertIn('if(!previewAllowed(owner))return null;',seam)
