"""Compile the actual native artwork worker without Android or a live game."""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

NATIVE = Path(__file__).resolve().parents[1] / 'native'
COMPILER = shutil.which('g++') or shutil.which('clang++')

FIXTURE = r'''
#include "native_artwork_policy.h"
#include "runtime_metadata.h"
#include "runtime_bootstrap.h"
#include <cassert>
#include <limits>
#include <iostream>
#include <unistd.h>
extern "C" const void *pgs_runtime_metadata_api(uint32_t){return nullptr;}
extern "C" const void *pgs_runtime_bootstrap_api(uint32_t){return nullptr;}

int main(){
    using namespace pgs_artwork;
    Crop c{};
    assert(crop({4,8,32,16},{0,0,32,16},64,64,c));
    assert(c.x==4&&c.y==8&&c.w==32&&c.h==16);
    assert(!crop({4,8,32,16},{0,0,33,16},64,64,c));
    assert(!crop({40,0,32,16},{0,0,32,16},64,64,c));
    assert(!crop({4.5f,0,32,16},{0,0,32,16},64,64,c));
    assert(!crop({0,0,513,2},{0,0,513,2},1024,1024,c));
    Color rgba[]={{1,0,0,1},{0,1,0,.5f},{1,1,1,0},{0,0,1,1}};
    uint8_t out[16]{};
    assert(pixels(rgba,4,out,sizeof(out)));
    assert(out[0]==255&&out[3]==255&&out[5]==255&&out[7]==128);
    assert(out[8]==0&&out[9]==0&&out[10]==0&&out[11]==0&&out[14]==255);
    assert(!pixels(rgba,4,out,15));
    rgba[1].r=std::numeric_limits<float>::quiet_NaN();
    assert(!pixels(rgba,4,out,sizeof(out)));
    assert(valid({ITEM,701,0,""})&&!valid({ITEM,0,0,""}));
    assert(valid({TYPE,18,3,""})&&!valid({TYPE,19,0,""})&&!valid({TYPE,1,4,""}));
    assert(valid({EGG_IN_INCUBATOR,12,0,""})&&valid({BEST_BUDDY,0,0,""}));
    assert(valid({QUEST_ICON,0,0,"Quest_Icon-1"})&&!valid({QUEST_ICON,0,0,"../icon"}));
    assert(valid({BADGE,4,0,"known_badge"})&&!valid({BADGE,5,0,"known_badge"}));
    assert(valid({RAID_EGG,5,0,""})&&!valid({RAID_EGG,0,0,""}));
    assert(!valid({RAID_EGG,5,1,""})&&!valid({RAID_EGG,5,0,"guess"}));
    assert(valid({EXPLORER_MAP_DEVICE,0,0,kExplorerDeviceGuid}));
    assert(std::string(kExplorerDeviceAddress)=="softsfida_device_map");
    int alias_checks=0;
    assert(choose_explorer_address([&](ExplorerAddress a){
        ++alias_checks;assert(a==ExplorerAddress::primary);return true;
    })==ExplorerAddress::primary&&alias_checks==1);
    alias_checks=0;
    assert(choose_explorer_address([&](ExplorerAddress a){
        ++alias_checks;return a==ExplorerAddress::guid;
    })==ExplorerAddress::guid&&alias_checks==2);
    assert(choose_explorer_address([](ExplorerAddress){return false;})==ExplorerAddress::unavailable);
    assert(!valid({EXPLORER_MAP_DEVICE,0,0,""})&&!valid({EXPLORER_MAP_DEVICE,0,0,"softsfida_device_map"}));
    assert(!valid({EXPLORER_MAP_DEVICE,0,0,"93ff76bc5ce504144a88b28571ce724c"}));
    assert(valid({EXPLORER_MAP_LAYOUT,0,0,""}));
    assert(valid({EXPLORER_TARGET_ART,0,0,""}));
    assert(!valid({EXPLORER_TARGET_ART,0,1,""})&&!valid({EXPLORER_TARGET_ART,1,0,""})&&!valid({EXPLORER_TARGET_ART,0,0,"guess"}));
    assert(valid_marker_box({100,100,200,220},740,1536));
    assert(!valid_marker_box({100,100,700,220},740,1536));
    assert(valid_marker_pair({0,0,1,.9f},{.2f,.1f,.8f,1}));
    assert(!valid_marker_pair({.1f,0,1,.9f},{.2f,.1f,.8f,1}));
    assert(!valid_marker_layer({0,0,2,1})&&!valid_marker_layer({.2f,0,.1f,1}));
    assert(!valid_marker_layer({0,0,std::numeric_limits<float>::quiet_NaN(),1}));
    assert(valid_outcome_text({'O','K'})&&valid_outcome_text({0x00e9,0xd83d,0xde00}));
    assert(!valid_outcome_text({})&&!valid_outcome_text({'<','b','>'})&&!valid_outcome_text({0xd800})&&!valid_outcome_text({0xdc00}));
    assert(!valid_outcome_text(std::vector<uint16_t>(121,'x')));
    assert(fresh_outcome(1000,400)&&!fresh_outcome(1000,399)&&!fresh_outcome(1000,1001));
    assert(outcome_detail_matches(7,7,1000,1250,1,1,true,true));
    assert(!outcome_detail_matches(7,8,1000,1050,1,1,true,true));
    assert(!outcome_detail_matches(0,0,1000,1050,1,1,true,true));
    assert(!outcome_detail_matches(7,7,1000,1251,1,1,true,true)&&!outcome_detail_matches(7,7,1000,999,1,1,true,true));
    assert(!outcome_detail_matches(7,7,1000,1050,1,2,true,true)&&!outcome_detail_matches(7,7,1000,1050,1,1,false,true));
    assert(current_visual_lease(1,2,2000,2,1500,1,2,1200,1000));
    assert(!current_visual_lease(1,2,2000,3,1500,1,2,1200,1000));
    assert(!current_visual_lease(1,2,2000,2,1200,1,2,1200,1000));
    assert(!current_visual_lease(1,2,2000,2,1900,1,3,1200,1000));
    assert(!current_visual_lease(1,2,2000,2,1900,2,2,1200,1000));
    assert(!current_visual_lease(1,2,2000,2,1900,1,2,1601,1000));
    int old_controller=1,old_group=2,new_group=3;
    assert(same_handoff_identity(&old_controller,&old_group,&old_controller,&old_group));
    assert(!same_handoff_identity(&old_controller,&old_group,&old_controller,&new_group));
    assert(!same_handoff_identity(&old_controller,&old_group,nullptr,&old_group));
    assert(valid_reward_xp(0)&&valid_reward_xp(150)&&!valid_reward_xp(-1)&&!valid_reward_xp(10000001));
    assert(bounded_score_sum({100,50,0},10000000)==150);
    assert(bounded_score_sum({},10000000)==-1);
    assert(bounded_score_sum({-1,100},10000000)==-1);
    assert(bounded_score_sum({10000000,1},10000000)==-1);
    assert(bounded_score_sum(std::vector<int32_t>(65,1),10000000)==-1);
    assert(capture_xp({100,50},25,0)==175);
    assert(capture_xp({100,50},25,25)==175); // no double-count of legacy bonus
    assert(capture_xp({100,50},0,25)==-1);
    assert(capture_xp({100,50},25,26)==-1);
    assert(capture_xp({10000000},1,0)==-1);
    assert(capture_dust({100,0,50},{100,0,20})==120);
    assert(capture_dust({100,0},{100,10})==-1);
    assert(capture_dust({100},{100,10})==-1);
    assert(capture_candy({3,2},0,0)==5);
    assert(capture_candy({3,2},1,0)==-1);
    CaptureRewardTotals capture_totals;
    assert(!has_capture_rewards(capture_totals));capture_totals.candy=3;assert(!has_capture_rewards(capture_totals));
    capture_totals.family=25;assert(has_capture_rewards(capture_totals));capture_totals.family=0;capture_totals.dust=100;assert(has_capture_rewards(capture_totals));
    std::vector<int32_t> available_items;
    assert(!add_reward_item_id(available_items,0)&&!add_reward_item_id(available_items,-1));
    assert(add_reward_item_id(available_items,1)&&add_reward_item_id(available_items,1301));
    assert(!add_reward_item_id(available_items,100001));
    assert(add_reward_item_id(available_items,1301)&&available_items.size()==2);
    assert(add_reward_item_id(available_items,1302)&&available_items.size()==3);
    int loot_a=1,loot_b=2,loot_c=3;
    assert(distinct_reward_sources(&loot_a,&loot_b,&loot_c));
    assert(distinct_reward_sources(nullptr,&loot_b,nullptr));
    assert(!distinct_reward_sources(&loot_a,&loot_a,&loot_c));
    assert(!distinct_reward_sources(&loot_a,&loot_b,&loot_a));
    assert(!distinct_reward_sources(nullptr,&loot_b,&loot_b));
    std::vector<RewardNotice> reward_rows;
    assert(!valid_reward_batch(reward_rows));
    assert(append_reward(reward_rows,{1,2,0}));
    assert(append_reward(reward_rows,{1,3,0})&&reward_rows.size()==1&&reward_rows[0].count==5);
    assert(append_reward(reward_rows,{1,2,1})&&reward_rows.size()==2);
    assert(append_reward(reward_rows,{2,1,2})&&reward_rows.size()==3);
    assert(!append_reward(reward_rows,{1,16,0})&&reward_rows[0].count==5);
    assert(!append_reward(reward_rows,{0,2,0})&&!append_reward(reward_rows,{1,0,0})&&!append_reward(reward_rows,{1,2,3}));
    assert(!valid_reward_batch({{1,2,0},{1,3,0}}));
    assert(!valid_reward_batch({{1,20,0},{2,20,1},{3,1,2}}));
    assert(valid_reward_batch(reward_rows));
    while(reward_rows.size()<kRewardRows)assert(append_reward(reward_rows,{int(reward_rows.size())+10,1,0}));
    assert(!append_reward(reward_rows,{99,1,0})&&reward_rows.size()==kRewardRows);
    SpecialSpinRewards special;
    assert(!has_special_spin_rewards(special));
    assert(valid_sticker_id({'s','t','i','c','k','e','r','_','1'}));
    assert(!valid_sticker_id({'h','t','t','p',':','/','/'})&&!valid_sticker_id(std::vector<uint16_t>(97,'a')));
    assert(append_sticker(special.stickers,{{'a'},2}));
    assert(append_sticker(special.stickers,{{'a'},3})&&special.stickers.size()==1&&special.stickers[0].count==5);
    assert(!append_sticker(special.stickers,{{'a'},16})&&special.stickers[0].count==5);
    assert(!valid_stickers({{{'a'},1},{{'a'},2}})&&has_special_spin_rewards(special));
    assert(append_sticker(special.stickers,{{'b'},1})&&append_sticker(special.stickers,{{'c'},1})&&append_sticker(special.stickers,{{'d'},1}));
    assert(!append_sticker(special.stickers,{{'e'},1}));
    assert(reward_egg_distance(27,25)==2&&reward_egg_distance(30,20)==10);
    assert(reward_egg_distance(20,20)==0&&reward_egg_distance(20,21)==0&&reward_egg_distance(60,0)==0);
    assert(reward_egg_distance(std::numeric_limits<double>::infinity(),0)==0);
    special={};special.egg_km=7;assert(has_special_spin_rewards(special));
    special={};special.gift=true;assert(has_special_spin_rewards(special));
    assert(valid_outcome_name({'P','i','k','a','c','h','u'})&&!valid_outcome_name({0x202e})&&!valid_outcome_name({'<','b','>'}));
    const std::vector<uint16_t> base={'O','K'}, name={'P','i','k','a'}, xp={'O','K',32,0xb7,32,'+','1','5','0',32,'X','P'};
    assert(outcome_text(base,{},150,true)==xp&&outcome_text(base,{},150,false)==base);
    assert(outcome_text(base,name,-1,true)==std::vector<uint16_t>({'O','K',32,0xb7,32,'P','i','k','a'}));
    assert(outcome_text(std::vector<uint16_t>(120,'a'),name,150,true).size()==120);
    assert(valid_toast_parameters(2,-20,1)&&!valid_toast_parameters(6,0,1)&&!valid_toast_parameters(2,0,0));
    assert(!explorer_outcome(1,1,1000,{'O','K'})); // no acknowledged native lease
    assert(valid_marker_anchor(.5f,1.f)&&valid_marker_anchor(.5f,1.4f));
    assert(!valid_marker_anchor(.5f,2.01f)&&!valid_marker_anchor(std::numeric_limits<float>::quiet_NaN(),0));
    float marker_y=0;
    assert(pokemon_marker_height(1,2,.5f,3,marker_y)&&marker_y==8.5f);
    assert(pokemon_marker_height(1,4,-.5f,2,marker_y)&&marker_y==8.f);
    assert(!pokemon_marker_height(1,2,0,0,marker_y));
    assert(!pokemon_marker_height(1,std::numeric_limits<float>::infinity(),0,1,marker_y));
    PgsExplorerTargetProjection pos{};
    assert(marker_direction(.25,.75,740,1536,pos)&&!pos.offscreen&&pos.x==.25&&pos.y==.75&&pos.angle==0);
    assert(marker_direction(1.1,.5,740,1536,pos)&&pos.offscreen&&pos.x==1&&std::fabs(pos.angle+90)<.001);
    assert(marker_direction(-.1,.5,740,1536,pos)&&pos.x==0&&std::fabs(pos.angle-90)<.001);
    assert(marker_direction(.5,1.1,740,1536,pos)&&pos.y==1&&pos.angle==0);
    assert(marker_direction(.5,-.1,740,1536,pos)&&pos.y==0&&std::fabs(std::fabs(pos.angle)-180)<.001);
    assert(!marker_direction(std::numeric_limits<double>::quiet_NaN(),0,740,1536,pos));
    assert(!marker_direction(.5,.5,0,1536,pos));
    assert(!pgs_native_explorer_marker_project(nullptr,false,&pos));
    assert(valid_marker_radial({0,0,1,1},80,80,0,1));
    assert(valid_marker_radial({.125f,0,.875f,60.f/90.f},80,90,3,0));
    assert(!valid_marker_radial({0,0,1,1},80,90,0,1));
    assert(!valid_marker_radial({0,0,1,1},80,80,4,1));
    assert(!valid_marker_radial({0,0,1,1},80,80,0,2));
    for(int s=0;s<3;s++)assert(valid({EXPLORER_MAP_BADGE,0,s,""}));
    assert(!valid({EXPLORER_MAP_BADGE,0,3,""})&&!valid({EXPLORER_MAP_BADGE,1,0,""})&&!valid({EXPLORER_MAP_BADGE,0,0,"guess"}));
    std::string pause_name="softSfida_PAUSE";
    std::vector<uint16_t> pause_identity(pause_name.begin(),pause_name.end());
    assert(explorer_badge_name(2,pause_identity.data(),pause_identity.size()));
    assert(!explorer_badge_name(1,pause_identity.data(),pause_identity.size()));
    assert(!explorer_badge_name(2,pause_identity.data(),pause_identity.size()-1));
    assert(!explorer_badge_name(3,pause_identity.data(),pause_identity.size()));
    assert(valid_badge_rect({.8f,.7f,1.15f,1.05f}));
    assert(!valid_badge_rect({0,0,1.1f,1})&&!valid_badge_rect({1,1,1,1}));
    assert(!valid_badge_rect({0,0,std::numeric_limits<float>::quiet_NaN(),1}));
    assert(!valid({EXPLORER_MAP_LAYOUT,1,0,""})&&!valid({EXPLORER_MAP_LAYOUT,0,1,""})&&!valid({EXPLORER_MAP_LAYOUT,0,0,"guess"}));
    ExplorerLayout layout{{640,120,712,192},{649,127,703,184}};
    assert(valid_explorer_layout(layout,740,1536));
    assert(valid_handoff_slot(layout.background,740,1536));
    assert(!valid_handoff_slot(layout.background,700,1536));
    assert(!valid_handoff_slot({0,0,700,100},740,1536));
    assert(same_handoff_slot(layout.background,{640.1f,120,712,192}));
    assert(!same_handoff_slot(layout.background,{641,120,712,192}));
    assert(available_group({1.f,true,true})&&!available_group({.5f,true,true}));
    assert(suppressed_group({0.f,false,false})&&!suppressed_group({0.f,true,false}));
    assert(restore_group(WRITE_INTERACTABLE,{1.f,false,true},true)==WRITE_INTERACTABLE);
    assert(restore_group(7,{0.f,false,false},false)==0);
    assert(restore_group(7,{.5f,false,true},true)==WRITE_INTERACTABLE);
    assert(restore_group(7,{0.f,false,false},true)==7);
    assert(!kPulsePrefabRuntimeValidated);
    assert(!pulse_allowed(true,true,true,false,kPulsePrefabRuntimeValidated));
    assert(pulse_allowed(true,true,true,false,true));
    assert(!pulse_allowed(true,false,true,false,true)&&!pulse_allowed(true,true,false,false,true)&&
           !pulse_allowed(true,true,true,true,true)&&!pulse_allowed(false,true,true,false,true)&&
           !pulse_allowed(true,true,true,false,false));
    assert(pulse_budget(2.f,128,0)&&!pulse_budget(2.f,128,1)&&!pulse_budget(2.f,4097,0));
    assert(!pulse_budget(std::numeric_limits<float>::quiet_NaN(),128,0));
    assert(!valid_explorer_layout(layout,700,1536));
    assert(!valid_explorer_layout(layout,740,0));
    auto wrong=layout;wrong.icon.l=630;assert(!valid_explorer_layout(wrong,740,1536));
    wrong=layout;wrong.icon.r=wrong.icon.l;assert(!valid_explorer_layout(wrong,740,1536));
    wrong=layout;wrong.background.l=0;assert(!valid_explorer_layout(wrong,740,1536));
    wrong=layout;wrong.icon.t=std::numeric_limits<float>::quiet_NaN();assert(!valid_explorer_layout(wrong,740,1536));
    assert(valid({EXPLORER_MAP_BACKGROUND,0,0,""})&&valid({EXPLORER_MAP_BACKGROUND,0,1,""}));
    assert(!valid({EXPLORER_MAP_BACKGROUND,1,0,""})&&!valid({EXPLORER_MAP_BACKGROUND,0,2,""})&&!valid({EXPLORER_MAP_BACKGROUND,0,0,"guess"}));
    Color active{1.f,1.f,1.f,.8f},inactive{.2f,.2f,.2f,.6f};
    assert(explorer_palette(active,inactive,active)&&explorer_palette(active,inactive,inactive));
    assert(!explorer_palette(inactive,active,active)&&!explorer_palette(active,inactive,{0,0,0,1}));
    Color white[]={{1,1,1,1},{1,1,1,.5f},{1,1,1,0}};
    uint8_t tinted[12]{};
    assert(pixels(white,3,tinted,sizeof(tinted),&active));
    assert(tinted[0]==255&&tinted[3]==204&&tinted[7]==102&&tinted[8]==0&&tinted[11]==0);
    assert(pixels(white,3,tinted,sizeof(tinted),&inactive));
    assert(tinted[0]==51&&tinted[1]==51&&tinted[2]==51&&tinted[3]==153&&tinted[7]==77&&tinted[11]==0);
    Color bad{1,1,1,std::numeric_limits<float>::quiet_NaN()};
    assert(!pixels(white,3,tinted,sizeof(tinted),&bad));
    assert(!valid({EXPLORER_MAP_DEVICE,1,0,kExplorerDeviceGuid})&&!valid({EXPLORER_MAP_DEVICE,0,1,kExplorerDeviceGuid})&&!valid({EXPLORER_MAP_DEVICE,0,0,"guess"}));
    std::string device_name="softsfida_device_map";
    std::vector<uint16_t> identity(device_name.begin(),device_name.end());
    assert(explorer_device_name(identity.data(),identity.size()));
    assert(!explorer_device_name(nullptr,identity.size())&&!explorer_device_name(identity.data(),identity.size()-1));
    identity[0]='S';assert(!explorer_device_name(identity.data(),identity.size()));
    assert(!start(0)&&start(1)&&start(1));
    assert(!explorer_handoff(2,true,740,1536,640,120,712,192));
    assert(!explorer_handoff(1,true,740,1536,640,120,712,192)); // no owner ack
    assert(!explorer_handoff(1,true,740,1536,640,120,712,192,true)); // pulse cannot bypass owner acknowledgement
    assert(!explorer_handoff(1,false,0,0,0,0,0,0));
    assert(!submit(2,{ITEM,701,0,""}));
    assert(submit(1,{ITEM,701,0,""}));
    assert(!submit(1,{ITEM,1,0,""}));
    std::vector<uint8_t> result;
    assert(!take(1,result));
    // Missing boot metadata must produce an ordinary unavailable frame, never invoke the game.
    pgs_native_artwork_tick(uint64_t(gettid()),reinterpret_cast<void*>(1));
    assert(take(1,result)&&result.size()==kHeader);
    assert(result[0]=='P'&&result[1]=='A'&&result[2]=='R'&&result[3]=='2');
    assert(result[4]==ITEM&&result[8]==(701&255)&&result[9]==(701>>8));
    assert(result[16]==0&&result[20]==0);
    assert(!take(1,result));
    assert(!submit(1,{EXPLORER_MAP_DEVICE,0,0,""}));
    assert(submit(1,{EXPLORER_MAP_DEVICE,0,0,kExplorerDeviceGuid}));
    bool explorer_error=false;
    for(int i=0;i<30&&!explorer_error;i++){
        usleep(10000);pgs_native_artwork_tick(uint64_t(gettid()),reinterpret_cast<void*>(1));
        explorer_error=take(1,result);
    }
    assert(explorer_error&&result.size()==kHeader+32&&result[4]==EXPLORER_MAP_DEVICE&&result[24]==32);
    assert(std::string(result.begin()+kHeader,result.end())==kExplorerDeviceGuid);
    assert(result[16]==0&&result[20]==1); // bootstrap unavailable, no invented pixels
    assert(submit(1,{ITEM,1,0,""}));
    assert(start(2));
    assert(!take(1,result)&&!submit(1,{ITEM,1,0,""}));
    assert(submit(2,{ITEM,701,0,""}));
    reset(1);
    assert(!submit(2,{ITEM,1,0,""}));
    reset(2);
    assert(!submit(2,{ITEM,1,0,""}));
    assert(start(3)&&submit(3,{ITEM,1,0,""}));
    pgs_native_artwork_stop(uint64_t(gettid()));
    assert(!submit(3,{ITEM,1,0,""}));
    std::cout<<"PASS native artwork: bounded crop, RGBA, typed keys, mailbox and fail-closed lifecycle\n";
}
'''

@unittest.skipUnless(sys.platform.startswith('linux') and COMPILER, 'Requires Linux C++17')
class NativeArtworkTest(unittest.TestCase):
    def test_device_requests_exact_catalog_sprite_without_widget(self):
        source = (NATIVE / 'native_artwork.cpp').read_text(encoding='utf-8')
        resolver = source.split('void *explorer_sprite_request(', 1)[1].split('// Acquire individual requests', 1)[0]
        self.assertIn('IAddressablesService', resolver)
        self.assertNotIn('0x06000f2a', resolver)
        self.assertIn('token(m)==token(definition)', resolver)
        self.assertIn('"GetGenericArguments"', resolver)
        self.assertIn('param!=ret', resolver)
        self.assertIn('check(!definition);definition=m;', resolver)
        self.assertIn('"MakeGenericMethod"', resolver)
        self.assertIn('class_of("UnityEngine","Sprite")', resolver)
        self.assertIn('same_type(name_of(rt),kRequest)', resolver)
        self.assertIn('choose_explorer_address', resolver)
        self.assertIn('kExplorerDeviceAddress', resolver)
        self.assertIn('"IsAddressValid"', resolver)
        self.assertIn('check(choice!=ExplorerAddress::unavailable)', resolver)
        self.assertIn('void *args[]={choice==ExplorerAddress::primary?primary.get():guid.get(),nullptr}', resolver)
        self.assertIn('if(length!=1){stage(length==0?26:27);check(false);}', source)
        self.assertIn('Root view(explorer_button(true));', source)
        self.assertNotIn('explorer_button()', resolver)
        self.assertNotIn('get_CurrentIconSprite', resolver)
        self.assertIn('if(key.kind==EXPLORER_MAP_DEVICE)return explorer_sprite_request(md,key);', source)
        self.assertNotIn('if(work.key.kind==EXPLORER_MAP_DEVICE||work.key.kind==EXPLORER_MAP_BACKGROUND', source)
        self.assertIn('release_request();', source)

    def test_real_worker_and_policy(self):
        with tempfile.TemporaryDirectory(prefix='pgs-native-artwork-') as folder:
            root=Path(folder)
            fixture=root/'fixture.cpp'
            fixture.write_text(FIXTURE,encoding='utf-8')
            exe=root/'fixture'
            result=subprocess.run([COMPILER,'-std=c++17','-O2','-pthread','-I'+str(NATIVE),
                str(NATIVE/'native_artwork.cpp'),str(fixture),'-ldl','-o',str(exe)],
                capture_output=True,text=True,timeout=60)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result=subprocess.run([str(exe)],capture_output=True,text=True,timeout=20)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            self.assertIn('PASS native artwork:',result.stdout)

if __name__=='__main__':
    unittest.main()
