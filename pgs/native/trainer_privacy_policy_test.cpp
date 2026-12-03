#include "trainer_privacy_policy.h"
#include <cassert>
#include <iostream>
using namespace pgs_privacy;
int main(){
    assert(!parse("P1|2|0|").valid);
    for(auto s:{"P1|02|1|A","P1|2|1|A|B","P1|2|1|bad  name","P1|2|1| bad","P1|4|0|Alias","E1|1","P1|2|9|A"})
        assert(!parse(s).valid);
    Config exact=parse("P1|1|0|Alias"),phrases=parse("P1|2|1|Local-Alias");
    assert(exact.valid&&exact.replacement.empty()&&phrases.valid);
    std::u16string out;
    assert(replace(u"Trainer",u"Trainer",exact,out)&&out.empty());
    Config hidden_phrases=parse("P1|1|1|Alias");
    assert(replace(u"Hi Trainer!",u"Trainer",hidden_phrases,out)&&out==u"Hi !");
    assert(replace(u"Trainer",u"Trainer",hidden_phrases,out)&&out.empty());
    assert(replace(u"Trainer / Trainer",u"Trainer",hidden_phrases,out)&&out==u" / ");
    assert(!replace(u"OtherTrainer TrainerX",u"Trainer",hidden_phrases,out));
    assert(!replace(u"",u"Trainer",exact,out));
    assert(!replace(u"Hi Trainer!",u"Trainer",exact,out));
    assert(replace(u"Hi Trainer! Trainer",u"Trainer",phrases,out)&&out==u"Hi Local-Alias! Local-Alias");
    assert(!replace(u"OtherTrainer TrainerX Trainer_1",u"Trainer",phrases,out));
    assert(replace(u"Olá, Treinador!",u"Treinador",phrases,out)&&out==u"Olá, Local-Alias!");
    assert(!replace(u"X",u"X",parse("P1|3|1|Alias"),out));
    assert(!replace(u"X",u"X",parse("P1|0|1|Alias"),out));
    assert(!replace(u"Hi A!",u"A",phrases,out));
    assert(!replace(std::u16string(max_text+1,u'a'),u"a",phrases,out));
    assert(may_restore(u"",u"",true));
    assert(!may_restore(u"Updated by game",u"",true));
    assert(!may_restore(u"",u"",false));
    assert(may_restore(u"Local-Alias",u"Local-Alias",true));
    std::cout<<"PASS: visual masking policy, bounded replacements, transport parse and conditional restoration\n";
}
