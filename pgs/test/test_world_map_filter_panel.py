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
        self.assertIn("layout.addView(searchRow);", self.source)
        self.assertIn('button(ui, I18n.t("Filters"))', self.source)
        self.assertIn("filters.setMinHeight(dp(activity, 48));", self.source)

    def test_collapsed_by_default_and_can_reopen(self):
        self.assertIn("layers.setVisibility(View.GONE);", self.source)
        start = self.source.index("filters.setOnClickListener(v -> {")
        end = self.source.index("        });", start)
        action = self.source[start:end]
        self.assertIn("layers.getVisibility() != View.VISIBLE", action)
        self.assertIn("layers.setVisibility(open ? View.VISIBLE : View.GONE);", action)
        self.assertIn('I18n.t(open ? "Close" : "Filters")', action)
        self.assertIn("filters.setSelected(open);", action)
        # Opening/collapsing must not alter layer selections, refresh, or move.
        for forbidden in ("setChecked", "setPoiLayer", "refreshPois", "preferences.edit",
                          "onDestination", "onRoute", "select(", "teleport", "walk."):
            self.assertNotIn(forbidden, action)

    def test_existing_account_settings_and_status_are_preserved(self):
        self.assertIn('AccountProfiles.preferences(activity,"pgs-map")', self.source)
        self.assertIn('String[] names={"Stops","Gyms","Raids"};', self.source)
        self.assertIn("preferences.getBoolean(names[i],false)", self.source)
        self.assertIn("preferences.edit().putBoolean(key,on).apply()", self.source)
        self.assertIn("layout.addView(coverage);map.setPoiStatus(coverage);", self.source)
        self.assertNotIn("layers.addView(coverage)", self.source)

    def test_responsive_layout_excludes_hidden_children(self):
        self.assertIn("if (child == map || child.getVisibility() == View.GONE) continue;", self.source)


if __name__ == "__main__":
    unittest.main()
