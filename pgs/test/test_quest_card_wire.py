"""Static integration checks; the host fixture does not execute Android/Unity."""
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
NATIVE=ROOT/"native"
class QuestCardWire(unittest.TestCase):
    def test_reward_binding_and_abi(self):
        s=(NATIVE/"quest_card.cpp").read_text()
        for token in ('"AssociatedQuest"','"Reward"','pgs_quest_preview_read_card(owner,md,active_session,quest.get(),reward.get(),result)','class_get_declaring_type','type_is_byref','orig(self,data,info)','PGS_GAME_QUEST_CARD_CPP_REWARD_DO_UPDATE_FINGERPRINT'):
            self.assertIn(token,s)
        for token in ('reveal_by_species','QuestSeed','QuestDistributionTemplateId','hook_reset_data','BeginQuestEncounter','throw_ball'):
            self.assertNotIn(token,s)
    def test_stock_sprite_and_cleanup(self):
        s=(NATIVE/"quest_card.cpp").read_text()
        for token in ('"hiddenPokemonRoot"','new_preview_object(stock.transform)','"PGSQuestPreviewSprite"','set_ref(art.get(),"set_sprite",sprite)','hidden.a=0.f','restore(c)','free_handle(c.request)','session!=active_session','forget(self)'):
            self.assertIn(token,s)
        self.assertNotIn('set_active(grass',s)
        host=(NATIVE/"encounter_host.cpp").read_text()
        self.assertIn('pgs_quest_card_tick(os_tid, &g_md)',host)
        self.assertIn('pgs_quest_card_stop(',host)
        self.assertIn('quest_card.cpp',(NATIVE/"CMakeLists.txt").read_text())
    def test_setting_survives_dialog_dismiss(self):
        java=ROOT/"src/dev/pgs"
        research=(java/"ResearchSettings.java").read_text(encoding="utf-8")
        config=research.split("public static String config()",1)[1].split("static void resetPreview()",1)[0]
        self.assertNotIn("previewVisible",config)
        dismiss=research.split("DialogLifecycle.bind(activity, dialog, () -> {",1)[1].split("dialog.setOnShowListener",1)[0]
        self.assertNotIn("resetPreview()",dismiss)
        self.assertIn("previewData.reset()",dismiss)
        settings=(java/"SettingsPanel.java").read_text(encoding="utf-8")
        self.assertIn('switchRow(research, "Show reward Pokemon on research cards")',settings)
        self.assertIn("ResearchSettings.setPreview(checked)",settings)
    def test_label_is_clone_of_stock_font_in_reward_rect(self):
        s=(NATIVE/"quest_card.cpp").read_text(encoding="utf-8")
        for token in ('"PGSQuestPreviewLabel"','"Instantiate"','"set_resizeTextForBestFit"','"set_preserveAspect"','"set_anchorMin"','"Destroy"'):
            self.assertIn(token,s)
        self.assertNotIn('set_ref(source,"set_text"',s)
        self.assertNotIn("reveal_by_species",s)
    def test_reference_layout_and_exact_ivs(self):
        s=(NATIVE/"quest_card.cpp").read_text(encoding="utf-8")
        for token in ('"set_anchorMin",-0.20f,0.95f','"set_anchorMax",1.20f,1.50f','"QuestPokemonEncounter"','same_id(id.get(),entry_id.get())','count!=1||!matched','slot.get()==reward','matches==1&&valid_species(candidate_species)','if(valid_ivs(candidate))out.ivs=candidate','species!=out.species','"individualAttack_"','"individualDefense_"','"individualStamina_"','iv_label(c.ivs)'):
            self.assertIn(token,s)
        self.assertNotIn("ivs_of(",s)
    def test_native_art_uses_egg_construction_without_stock_sprite_gate(self):
        s=(NATIVE/"quest_card.cpp").read_text(encoding="utf-8")
        for token in ('assignable(marker,"UnityEngine.UI","Image")','new_preview_object(stock.transform)','"System.Type[]"','"SetParent"','"gc_wbarrier_set_field"','hidden.a=0.f','set_color(marker,c.marker_before)','remove_clone(c.art)','assignable(source,"UnityEngine.UI","Text")','reference_kind(kind,','Quest card: species not disclosed'):
            self.assertIn(token,s)
        stock=s.split("Stock find_stock(",1)[1].split("void *new_preview_object(",1)[0]
        self.assertNotIn("get_sprite",stock)
        self.assertNotIn("ic_grass",stock)
        self.assertNotIn('"AddressablesImage"',stock)
        self.assertNotIn('set_active(stock.root',s)
        self.assertNotIn('set_ref(stock.grass,"set_sprite"',s)
        control=(ROOT/"src/dev/pgs/Control.java").read_text(encoding="utf-8")
        self.assertIn('if("quest-card".equals(kind)){ResearchSettings.publishCardStatus(detail);return;}',control)
    def test_settings_only_not_duplicate_lists(self):
        s=(ROOT/"src/dev/pgs/ResearchSettings.java").read_text(encoding="utf-8")
        self.assertIn('body.addView(cardPreview(ui))',s)
        self.assertNotIn("limboPreview(",s)
        self.assertNotIn("refreshCards(",s)
        self.assertIn("nativeStatus.setText(cardStatus())",s)
        for token in ("preferences.setClaim(on)","preferences.setRemove(on)","preferences.setCatchEncounters(on)","preferences.tasks(query)"):
            self.assertIn(token,s)
    def test_same_reward_reader_and_diagnostic_length(self):
        card=(NATIVE/"quest_card.cpp").read_text(encoding="utf-8")
        reader=(NATIVE/"quest_preview.cpp").read_text(encoding="utf-8")
        self.assertNotIn('"get_PokemonEncounter"',card)
        self.assertNotIn('"get_PokemonId"',card)
        self.assertIn('read_reward(reward_root.get(),input,i18n.get(),name,&display)',reader)
        self.assertIn('read_reward(reward.get(),scratch.rewards.back(),i18n.get(),scratch.reward_names.back())',reader)
        self.assertIn('match.observe(reward,slot.get())',reader)
        self.assertIn('match.unique()',reader)
        self.assertIn('object_field(encounter.get(),"PokemonDisplay","Holoholo.Rpc.PokemonDisplayProto")',reader)
        self.assertIn('{"quest-card",uint32_t(sizeof("quest-card")-1)}',card)
        self.assertNotIn('{"quest-card",11}',card)
        self.assertIn('assignable(marker,"UnityEngine.UI","Image")',card)
        self.assertIn('new_preview_object(stock.transform)',card)
if __name__=="__main__": unittest.main()
