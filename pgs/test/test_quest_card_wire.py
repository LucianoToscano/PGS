"""Static integration checks; the host fixture does not execute Android/Unity."""
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
NATIVE=ROOT/"native"
class QuestCardWire(unittest.TestCase):
    def test_reward_binding_and_abi(self):
        s=(NATIVE/"quest_card.cpp").read_text()
        for token in ('"AssociatedQuest"','"Reward"','"get_HasPokemonId"','"get_PokemonEncounter"','"get_PokemonId"','class_get_declaring_type','type_is_byref','orig(self,data,info)','PGS_GAME_QUEST_CARD_CPP_REWARD_DO_UPDATE_FINGERPRINT'):
            self.assertIn(token,s)
        for token in ('reveal_by_species','QuestSeed','QuestDistributionTemplateId','hook_reset_data','get_Item','SetParent','new_object'):
            self.assertNotIn(token,s)
    def test_stock_sprite_and_cleanup(self):
        s=(NATIVE/"quest_card.cpp").read_text()
        for token in ('current==mark','"hiddenPokemonRoot"','"missingSpriteQuestionMark"','set_ref(image,"set_sprite",sprite)','restore(c)','free_handle(c.request)','session!=active_session','forget(self)'):
            self.assertIn(token,s)
        self.assertNotIn('set_active(grass',s)
        host=(NATIVE/"encounter_host.cpp").read_text()
        self.assertIn('pgs_quest_card_tick(os_tid, &g_md)',host)
        self.assertIn('pgs_quest_card_stop(',host)
        self.assertIn('quest_card.cpp',(NATIVE/"CMakeLists.txt").read_text())
if __name__=="__main__": unittest.main()
