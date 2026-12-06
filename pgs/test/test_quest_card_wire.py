"""Static integration checks; the host fixture does not execute Android/Unity."""
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
NATIVE=ROOT/"native"
class QuestCardWire(unittest.TestCase):
    def test_reward_binding_and_abi(self):
        s=(NATIVE/"quest_card.cpp").read_text()
        for token in ('"AssociatedQuest"','"Reward"','pgs_quest_preview_read_card(owner,md,active_session,quest.get(),reward.get(),result)','type_is_byref','orig(self,data,info)'):
            self.assertIn(token,s)
        # 0.441.0 candidate: install() is a fail-closed stub (Quest Card bindings
        # excluded), so 'class_get_declaring_type' no longer appears in this file.
        # 0.441.0 candidate: quest_card_cpp has no upstream equivalent and its
        # 0.439.0 RVAs/fingerprints were NOT carried forward, so install() fails
        # closed instead of referencing profile bindings that do not exist.
        for token in ('PGS_GAME_QUEST_CARD_CPP_REWARD_DO_UPDATE_FINGERPRINT',
                      'PGS_GAME_QUEST_CARD_CPP_REWARD_DO_UPDATE_RVA'):
            self.assertNotIn(token,s)
        self.assertIn('Quest card bindings excluded from the 0.441.0 candidate profile',s)
        for token in ('reveal_by_species','QuestSeed','QuestDistributionTemplateId','hook_reset_data','BeginQuestEncounter','throw_ball'):
            self.assertNotIn(token,s)
    def test_stock_sprite_and_cleanup(self):
        s=(NATIVE/"quest_card.cpp").read_text()
        for token in ('"hiddenPokemonRoot"','new_preview_object(stock.transform)','"PGSQuestPreviewSprite"','set_ref(art.get(),"set_sprite",sprite)','hidden.a=0.f','restore(c)','free_handle(c.request)','session!=active_session','forget(self)'):
            self.assertIn(token,s)
        self.assertNotIn('set_active(grass_go',s)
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
    def test_no_added_text_or_mutation_of_original_labels(self):
        s=(NATIVE/"quest_card.cpp").read_text(encoding="utf-8")
        for token in ('show_label','PGSQuestPreviewLabel','itemName','set_text','UnityEngine.UI","Text','set_resizeTextForBestFit','iv_label(','c.label','c.name','c.ivs','name_for('):
            self.assertNotIn(token,s)
        for token in ('"set_preserveAspect"','"set_anchorMin"'):
            self.assertIn(token,s)
        # 0.441.0 candidate: install() is a fail-closed stub (Quest Card bindings
        # excluded), so '"Instantiate"' / '"Destroy"' no longer appear in this file.
        self.assertNotIn("reveal_by_species",s)
        self.assertIn('status("ready","Quest card: sprite displayed")',s)
    def test_reference_layout_and_exact_ivs(self):
        s=(NATIVE/"quest_card.cpp").read_text(encoding="utf-8")
        for token in ('fit_preview_icon(t)','"QuestPokemonEncounter"','same_id(id.get(),entry_id.get())','count!=1||!matched','slot.get()==reward','matches==1&&valid_species(candidate_species)','if(valid_ivs(candidate))out.ivs=candidate','species!=out.species','"individualAttack_"','"individualDefense_"','"individualStamina_"'):
            self.assertIn(token,s)
        self.assertNotIn("ivs_of(",s)
        self.assertIn("int species=species_field(pokemon.get());",s)
        self.assertIn('typename_of(under)=="System.Int32"',s)
        self.assertIn('fn<bool(*)(void*)>(exp("class_is_enum"))(k)',s)
        self.assertNotIn('field<int>(pokemon.get(),"pokemonId_","System.Int32")',s)
    def test_native_art_uses_egg_construction_without_stock_sprite_gate(self):
        s=(NATIVE/"quest_card.cpp").read_text(encoding="utf-8")
        for token in ('assignable(marker,"UnityEngine.UI","Image")','new_preview_object(stock.transform)','"gc_wbarrier_set_field"','hidden.a=0.f','set_color(marker,c.marker_before)','remove_clone(c.art)','reference_kind(kind,','Quest card: species not disclosed'):
            self.assertIn(token,s)
        stock=s.split("Stock find_stock(",1)[1].split("bool name_is(",1)[0]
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
    def test_background_grass_and_contained_sprite_only(self):
        s=(NATIVE/"quest_card.cpp").read_text(encoding="utf-8")
        for token in ('name_is(sprite,"ic_grass")','if(original_visible){remove_clone(c.grass);return;}','ensure_background_grass(stock,c)','remove_clone(c.grass)','fit_preview_icon(t)'):
            self.assertIn(token,s)
        grass=s.split("void ensure_background_grass(",1)[1].split("void order_preview_layers(",1)[0]
        order=s.split("void order_preview_layers(",1)[1].split("void fit_preview_icon(",1)[0]
        fit=s.split("void fit_preview_icon(",1)[1].split("void *new_preview_object(",1)[0]
        draw=s.split("void draw(Card &c)",1)[1].split("void fault(",1)[0]
        self.assertIn('call(call(clone.get(),"get_transform"),"SetAsFirstSibling")',grass)
        self.assertIn('call(t,"SetAsLastSibling");call(art.get(),"set_enabled",1,y)',draw)
        self.assertNotIn('call(t,"SetAsFirstSibling")',s)
        self.assertNotIn('ensure_foreground_grass',s)
        self.assertEqual(draw.count('order_preview_layers(stock,c)'),2)
        self.assertIn('if(art_index!=count-1)call(t,"SetAsLastSibling")',order)
        self.assertIn('const auto box=quest_icon_box()',fit)
        self.assertIn('set_vec2(t,"set_anchorMin",box.left,box.bottom)',fit)
        self.assertIn('set_vec2(t,"set_anchorMax",box.right,box.top)',fit)
        self.assertIn('float unit[3]={1.f,1.f,1.f}',fit)
        self.assertIn('set_vec2(t,"set_anchoredPosition",0,0)',fit)
        self.assertNotIn('kSpriteScale',s)
        self.assertNotIn('set_color(grass,',s)
        self.assertNotIn('set_active(grass_go',s)
        self.assertIn('return {0.11f,0.20f,0.89f,0.98f}',(NATIVE/"quest_card_policy.h").read_text())
    def test_card_context_expansion_does_not_expand_automation(self):
        s=(NATIVE/"quest_preview.cpp").read_text(encoding="utf-8")
        card=s.split("bool pgs_quest_preview_read_card(",1)[1].split("void pgs_quest_preview_tick",1)[0]
        self.assertIn('card_quest(quest_root.get())',card)
        self.assertIn('current_card_reward(reward_root.get())',card)
        self.assertNotIn("ChallengeQuest",card)
        self.assertIn("match.observe(reward,slot.get())",s)
        scan=s.split("void scan(",1)[1].split("}  // namespace",1)[0]
        self.assertIn("ChallengeQuest",scan)
        self.assertIn('if(!input.is_encounter||input.encounter!=READ||enabled()!=session)return false;',card)
if __name__=="__main__": unittest.main()
