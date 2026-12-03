"""Structural regression for the collapsible world-map filter panel (Central #233)."""
from pathlib import Path
import unittest

SOURCE = Path(__file__).resolve().parents[1] / "src" / "dev" / "pgs" / "WorldMapDialog.java"


class WorldMapFilterPanelTest(unittest.TestCase):
    def setUp(self):
        self.source = SOURCE.read_text(encoding="utf-8")

    def test_filters_and_search_share_toolbar(self):
        self.assertIn("searchRow.addView(search,", self.source)
        self.assertIn("searchRow.addView(filters,", self.source)
        self.assertIn("top.addView(searchRow);", self.source)
        self.assertIn('button(ui, I18n.t("Filters"))', self.source)
        self.assertIn("filters.setMinHeight(dp(activity, 48));", self.source)

    def test_floating_search_and_checked_filter_capsules(self):
        self.assertIn("top.setBackgroundColor(Color.TRANSPARENT)", self.source)
        self.assertIn("stylePanel(advanced); stylePanel(bottom)", self.source)
        self.assertIn("search.setPadding(dp(ui,14),0,dp(ui,12),0)", self.source)
        self.assertIn("styleMapChip(toggle,title);", self.source)
        self.assertIn("chip.setButtonDrawable((android.graphics.drawable.Drawable)null);", self.source)
        self.assertIn("boolean checked=chip.isChecked()", self.source)
        self.assertIn("chip.setContentDescription(title)", self.source)
        self.assertIn("SettingsUi.shape(ui,fill,24,border)", self.source)
        self.assertIn("chips.setHorizontalScrollBarEnabled(false)", self.source)
        self.assertIn("chip.setMinWidth(dp(ui,48))", self.source)

    def test_collapsed_by_default_and_can_reopen(self):
        self.assertIn("advanced.setVisibility(View.GONE);", self.source)
        start = self.source.index("filters.setOnClickListener(v -> {")
        end = self.source.index("        });", start)
        action = self.source[start:end]
        self.assertIn("advanced.getVisibility() != View.VISIBLE", action)
        self.assertIn("advanced.setVisibility(open ? View.VISIBLE : View.GONE);", action)
        self.assertIn('I18n.t(open ? "Close" : "Filters")', action)
        self.assertIn('filters.setContentDescription(I18n.t("Filters") + (open ? " — " + I18n.t("Close") : ""));', action)
        self.assertIn("filters.setSelected(open);", action)
        # Opening/collapsing must not alter layer selections, refresh, or move.
        for forbidden in ("setChecked", "setPoiLayer", "refreshPois", "preferences.edit",
                          "onDestination", "onRoute", "select(", "teleport", "walk."):
            self.assertNotIn(forbidden, action)

    def test_existing_account_settings_and_status_are_preserved(self):
        self.assertIn('AccountProfiles.preferences(activity,"pgs-map")', self.source)
        self.assertIn('String[] names={"Stops","Gyms","Raids","Team GO Rocket"};', self.source)
        self.assertIn("preferences.getBoolean(names[i],false)", self.source)
        self.assertIn("preferences.edit().putBoolean(key,on).apply()", self.source)
        self.assertIn("bottom.addView(coverage); map.setPoiStatus(coverage);", self.source)
        self.assertNotIn("layers.addView(coverage)", self.source)

    def test_full_viewport_map_and_floating_overlay(self):
        self.assertIn("root.addView(map, new FrameLayout.LayoutParams(-1, -1));", self.source)
        self.assertIn("root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));", self.source)
        self.assertLess(self.source.index("root.addView(map,"), self.source.index("root.addView(overlay,"))
        self.assertNotIn("class ResponsiveLayout", self.source)
        self.assertIn("dialog.setView(root,0,0,0,0);", self.source)
        self.assertIn("MapTheme.fullScreen(dialog);", self.source)
        self.assertIn("close.setOnClickListener(v -> dialog.dismiss());", self.source)
        self.assertIn("map.zoom(1)", self.source)
        self.assertIn("map.zoom(-1)", self.source)
        self.assertIn("TeleportDialog.confirm(activity,map.latitude,map.longitude", self.source)
        self.assertIn("routes.toggleEditing()", self.source)
        self.assertIn("class CappedScroll extends ScrollView", self.source)
        self.assertIn("MapRasterPalette.matrix(MapTheme.dark())", self.source)
        self.assertIn('preferences.getBoolean("classicMapStyle",false)', self.source)
        self.assertIn("canvas.drawBitmap(bitmap, null, bounds, lightweightTiles!=null?vectorTilePaint:tilePaint)", self.source)
        self.assertIn("bounds,bitmapPaint);return true", self.source)
        self.assertIn("drawParent(canvas,tile,bounds,lightweightTiles,vectorTilePaint)", self.source)
        self.assertIn("poiLayer.draw(canvas)", self.source)


if __name__ == "__main__":
    unittest.main()
