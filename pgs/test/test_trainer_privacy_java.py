"""Pure policy and structural scope tests for visual privacy; not proof of game coverage."""
import subprocess
import tempfile
import unittest
from pathlib import Path
from test_control_java import java_tools

ROOT=Path(__file__).resolve().parents[1]

class TrainerPrivacyTests(unittest.TestCase):
    def test_policy(self):
        compiler,runtime=java_tools()
        with tempfile.TemporaryDirectory() as work:
            fixture=Path(work)/"PrivacyFixture.java"
            fixture.write_text("""package dev.pgs;
import java.util.*;
public class PrivacyFixture {
    static void check(boolean yes){if(!yes)throw new AssertionError("privacy policy");}
    public static void main(String[] args){
        check(!TrainerPrivacyPolicy.defaults().privateMode());
        check(TrainerPrivacyPolicy.recover().display("RealName",0).isEmpty());
        check(TrainerPrivacyPolicy.recover().display("RealName",1).equals("1"));
        TrainerPrivacyPolicy.State hidden=new TrainerPrivacyPolicy.State(1,"Alias",true,true);
        check(hidden.display("RealName",0).isEmpty()&&hidden.display("RealName",2).equals("2"));
        check(hidden.config(true).equals("P1|1|1|Alias"));
        check(TrainerPrivacyPolicy.read(hidden.properties()).display("RealName",0).isEmpty());
        for(String invalid:new String[]{""," ","abc|def","bad\\nname","bad  name"," trailing","trailing ","*****","é","1234567890123456789012345"})
            check(!TrainerPrivacyPolicy.validAlias(invalid));
        for(String valid:new String[]{"a","Alias-1","My name","PGS_Treinador1234","123456789012345678901234"})
            check(TrainerPrivacyPolicy.validAlias(valid));
        String random=TrainerPrivacyPolicy.generate(new Random(0));check(random.matches("PGS_Treinador[0-9]{4}"));
        TrainerPrivacyPolicy.State s=new TrainerPrivacyPolicy.State(2,"My alias",true,true);
        check(s.display("Secret",2).equals("My alias · 2"));
        check(!s.display("Secret",2).contains("Secret"));
        check(s.config(true).equals("P1|2|1|My alias")&&s.config(false).equals("P1|3|1|My alias"));
        check(TrainerPrivacyPolicy.read(s.properties()).config(true).equals(s.config(true)));
        check(TrainerPrivacyPolicy.read(new Properties()).mode==1);
        check(new TrainerPrivacyPolicy.State(0,"a",true,true).config(true).equals("P1|0|1|a"));
    }
}
""",encoding="utf-8")
            result=subprocess.run([str(compiler),"-encoding","UTF-8","-d",work,str(ROOT/"src/dev/pgs/TrainerPrivacyPolicy.java"),str(fixture)],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)
            result=subprocess.run([str(runtime),"-cp",work,"dev.pgs.PrivacyFixture"],capture_output=True,text=True,timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)

    def test_display_only(self):
        accounts=(ROOT/"src/dev/pgs/AccountsDialog.java").read_text(encoding="utf-8")
        control=(ROOT/"src/dev/pgs/Control.java").read_text(encoding="utf-8")
        self.assertIn("privacy.display(names.get(id)",accounts)
        block=accounts.split("Runnable filter=",1)[1].split("search.addTextChangedListener",1)[0]
        self.assertIn("if(Control.trainerPrivacy()!=privacy)return;",block)
        self.assertIn("String visible=display.apply(e.getKey())",block)
        self.assertIn("query.isEmpty()||visible.toLowerCase(Locale.ROOT).contains(query)",block)
        self.assertNotIn("names.get(",block)
        self.assertNotIn("store.get(",block)
        self.assertIn("TYPE_TEXT_FLAG_NO_SUGGESTIONS",accounts)
        self.assertIn("IME_FLAG_NO_PERSONALIZED_LEARNING",accounts)
        self.assertIn("IMPORTANT_FOR_AUTOFILL_NO",accounts)
        self.assertIn("names.put(profile.id,saved.label)",accounts)
        self.assertIn("accountRows.remove(profile.id)",accounts)
        self.assertIn("if(!privacy.privateMode())name.setText",accounts)
        self.assertIn("if(!privacy.privateMode())try{",accounts)
        self.assertIn("dismissChildren(children);dialog.dismiss()",accounts)
        self.assertIn("trainerPrivacy.config(AccountProfiles.statisticsAllowed())",control)
        self.assertIn('pgs-trainer-privacy-v1.properties',control)
        self.assertNotIn('trainerPrivacy',control.split("private static Properties settingsSnapshot()",1)[1].split("return p;",1)[0])

    def test_unity_privacy_is_bounded_and_probe_is_metadata_only(self):
        source=(ROOT/"native/trainer_privacy.cpp").read_text(encoding="utf-8")
        probe=source.split("void probe_streamer_metadata(){",1)[1].split("void *type_object(",1)[0]
        self.assertIn('get_IsActive',probe)
        self.assertIn('get_IsHiddenInfoPanelEnabled',probe)
        self.assertNotIn('invoke(',probe)
        self.assertNotIn('pgs_hook(',source)
        self.assertIn('if(editable_or_unknown(obj.get()))',source)
        self.assertIn('gchandle_new_weakref',source)
        self.assertIn('if(!current||!may_restore(*current,e.masked,true))',source)
        self.assertIn('if(!string.get())return std::nullopt;',source)
        self.assertIn('s.c_str(),static_cast<int32_t>(s.size())',source)
        menu=(ROOT/"src/dev/pgs/SettingsPanel.java").read_text(encoding="utf-8")
        self.assertIn('privacyText("Hide name (blank)","Ocultar nome (vazio)")',menu)
        self.assertIn('current.id!=identity)forget()',source)
        self.assertIn('PGS_TRANSPORT_TRAINER_PRIVACY_SLOT',source)
        self.assertNotIn('get_string(27',source)
