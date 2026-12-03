"""Regression guards for draft selection, safe configuration, and artwork updates.
Real Android touch/accessibility and visual acceptance are separate.
"""
from pathlib import Path
import unittest

SRC = Path(__file__).resolve().parents[1] / "src/dev/pgs"


class SpeciesPickerRegressionTests(unittest.TestCase):
    def test_protective_lists_can_be_prepared_without_starting_transfer(self):
        panel = (SRC / "SettingsPanel.java").read_text(encoding="utf-8")
        deps = panel.split("private void refreshDependencies(){", 1)[1].split("private static String sizeText", 1)[0]
        self.assertIn("SettingsUi.enabled(transferKeepList,true)", deps)
        self.assertIn("SettingsUi.enabled(evolveTransferList,true)", deps)
        self.assertIn("SettingsUi.enabled(evolveTransferStages,evolveOn)", deps)
        self.assertNotIn("Control.setAutoTransfer", deps)

    def test_row_and_checkbox_share_a_bounded_draft(self):
        source = (SRC / "PokemonSpeciesDialog.java").read_text(encoding="utf-8")
        self.assertIn("toggleSpecies((int)rowId)", source)
        self.assertIn("cb.setOnClickListener(v->{toggleSpecies(id);cb.setChecked(selected.contains(id));})", source)
        self.assertIn("if(closed||!shown.contains(id))return", source)
        self.assertIn("if(selected.size()>=max)", source)
        self.assertIn("save.accept(sb.toString())", source)
        self.assertIn('I18n.format("%1$s selected",', source)

    def test_artwork_retries_only_on_attached_rows(self):
        source = (SRC / "PokemonSpeciesDialog.java").read_text(encoding="utf-8")
        refresh = source.split("private final Runnable refreshArt=", 1)[1].split("Picker(Activity", 1)[0]
        self.assertIn("refreshDue(artRevision,revision,nextArtRefresh,now)", refresh)
        self.assertIn("refreshVisibleArtwork()", refresh)
        self.assertNotIn("notifyDataSetChanged", refresh)
        self.assertIn("artHandler.removeCallbacks(refreshArt)", source)
        self.assertIn("equals(child.getTag())", source)
