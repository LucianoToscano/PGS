#pragma once
#include <string>
#include <string_view>
#include <cstdint>

namespace pgs_privacy {
constexpr size_t max_text=2048,max_name=128,max_alias=24;
struct Config {
    bool valid=false;
    int mode=3;
    bool phrases=false;
    std::u16string replacement;
    bool operator==(const Config &o) const {
        return valid==o.valid&&mode==o.mode&&phrases==o.phrases&&replacement==o.replacement;
    }
    bool operator!=(const Config &o)const{return !(*this==o);}
};
inline bool alias_valid(std::string_view alias){
    if(alias.empty()||alias.size()>max_alias||alias.front()==' '||alias.back()==' ')return false;
    bool word=false;char previous=0;
    for(char c:alias){
        if((c>='a'&&c<='z')||(c>='A'&&c<='Z')||(c>='0'&&c<='9'))word=true;
        else if(c!=' '&&c!='_'&&c!='-'&&c!='.')return false;
        if(c==' '&&previous==' ')return false;
        previous=c;
    }
    return word;
}
// P1|0=off/1=hidden (empty)/2=alias/3=hold|0=exact/1=whole word|alias. Unknown frames do not authorize mutation.
inline Config parse(std::string_view wire){
    Config c;
    if(wire.size()<8||wire.substr(0,3)!="P1|"||wire[3]<'0'||wire[3]>'3'||wire[4]!='|'||
        (wire[5]!='0'&&wire[5]!='1')||wire[6]!='|'||!alias_valid(wire.substr(7)))return c;
    c.valid=true;c.mode=wire[3]-'0';c.phrases=wire[5]=='1';
    // Empty is the intentional replacement for hidden mode, never a placeholder or whitespace.
    if(c.mode==2)for(char ch:wire.substr(7))c.replacement.push_back(static_cast<char16_t>(ch));
    return c;
}
// Conservative boundary: non-ASCII letters/digits/combining units count as word characters.
inline bool word(char16_t c){return (c>=u'A'&&c<=u'Z')||(c>=u'a'&&c<=u'z')||(c>=u'0'&&c<=u'9')||c==u'_'||c>=128;}
inline bool replace(std::u16string_view text,std::u16string_view name,const Config &c,std::u16string &result){
    result.clear();
    if(!c.valid||(c.mode!=1&&c.mode!=2)||name.empty()||name.size()>max_name||text.size()>max_text||
        text.size()<name.size()||name==c.replacement||(c.mode==2&&c.replacement.empty()))return false;
    if(text==name){result=c.replacement;return true;}
    if(!c.phrases||name.size()<2)return false;
    size_t pos=0,last=0;bool changed=false;
    while((pos=text.find(name,pos))!=std::u16string_view::npos){
        const size_t end=pos+name.size();
        if((pos==0||!word(text[pos-1]))&&(end==text.size()||!word(text[end]))){
            result.append(text.substr(last,pos-last));result.append(c.replacement);
            if(result.size()>max_text){result.clear();return false;}
            last=end;changed=true;pos=end;
        }else ++pos;
    }
    if(!changed)return false;
    result.append(text.substr(last));
    if(result.size()>max_text){result.clear();return false;}
    return true;
}
// Restore only our own last value on the same object and verified identity, never the game's newer text.
inline bool may_restore(std::u16string_view current,std::u16string_view last,bool same_identity){
    return same_identity&&current==last;
}
}
