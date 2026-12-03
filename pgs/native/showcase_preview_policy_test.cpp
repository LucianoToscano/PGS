#include "showcase_preview_policy.h"
#include <cassert>
#include <limits>
using namespace pgs_showcase_preview;
int main() {
    Row a{1, 20, 3, {}}, b{2, 10, 1, {}}, c{3, 30, 2, {}};
    a.score[0]=8; a.score[1]=10; b.score[0]=8; c.score[1]=9;
    auto p=build({a,b,c},1,true,true);
    assert(p.valid && p.tags[0]==std::vector<uint64_t>{2});
    assert(p.tags[1]==std::vector<uint64_t>{1});
    assert(p.keep_veto(1,true) && p.keep_veto(2,true));
    assert(!p.keep_veto(3,true) && p.keep_veto(3,false) && p.keep_veto(99,true));
    auto dual=build({a,b,c},2,true,true);
    assert(dual.protected_ids.size()==3 && dual.tags[0].size()==2);
    for (auto bad : {build({a,a},1,true,true), build({a},0,true,true),
                     build({a},1,false,true), build({a},1,true,false)}) {
        assert(!bad.valid && bad.tags[0].empty() && bad.keep_veto(1,true));
    }
    a.score[0]=std::numeric_limits<double>::infinity();
    assert(!build({a},1,true,true).valid);
    a.score[0]=8; a.mask=7;
    assert(!build({a},1,true,true).valid);
}
