#pragma once
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>
// EZ Button Dailies: the pure parts (the Java command, the free-box safety rule, Buddy heart reading
// and the Mega choice). No game calls.
namespace pgs_dailies {
// Steps run by the native controller. Gifts and the Route are Java-side reuses of existing features.
enum Step {BOX=1,BUDDY=2,MEGA=3,RAID=4,STAMP=5,LEADER=6};
// Buddy options (bits).
enum BuddyOption {FEED=1,PLAY=2,SNAPSHOT=4,PHOTOBOMB=8};
struct Command {uint64_t token=0;int step=0;unsigned options=0;double latitude=0,longitude=0;};
inline bool number(const char *s,size_t n,uint64_t max,uint64_t &out){
 if(n==0||n>20)return false;uint64_t v=0;
 for(size_t i=0;i<n;++i){if(s[i]<'0'||s[i]>'9')return false;const uint64_t d=uint64_t(s[i]-'0');if(d>max||v>(max-d)/10)return false;v=v*10+d;}
 out=v;return true;
}
inline bool coordinate(const char *s,size_t n,double limit,double &out){
 if(n==0||n>24)return false;char buf[32];std::memcpy(buf,s,n);buf[n]=0;
 for(size_t i=0;i<n;++i){const char c=buf[i];if(!((c>='0'&&c<='9')||c=='.'||(c=='-'&&i==0)))return false;}
 char *end=nullptr;const double v=std::strtod(buf,&end);
 if(end!=buf+n||!std::isfinite(v)||std::fabs(v)>limit)return false;out=v;return true;
}
// "D1|token|step|options|latitude|longitude"
inline bool parse(const char *s,size_t n,Command &out){
 out=Command{};if(!s||n<12||n>120||std::memcmp(s,"D1|",3))return false;
 const char *part[5];size_t len[5];size_t at=3;
 for(int i=0;i<5;++i){
  size_t end=at;while(end<n&&s[end]!='|')++end;
  if((i<4&&end==n)||(i==4&&end!=n))return false;
  part[i]=s+at;len[i]=end-at;at=end+1;
 }
 Command c;uint64_t step=0,options=0;
 if(!number(part[0],len[0],UINT64_MAX,c.token)||!c.token)return false;
 if(!number(part[1],len[1],LEADER,step)||step<BOX)return false;
 if(!number(part[2],len[2],255,options))return false;
 if(!coordinate(part[3],len[3],90,c.latitude)||!coordinate(part[4],len[4],180,c.longitude))return false;
 c.step=int(step);c.options=unsigned(options);out=c;return true;
}

// A shop item may be claimed only when every one of these holds; anything else is never bought.
// vendor: the item has a store (real money) listing. prices: every virtual currency price it lists.
// box: a free box or bundle of items (HoloIapItemCategory Free, Bundle or Items), not avatar items,
// flair, stickers or postcards that also happen to be free.
struct ShopItem {
 bool vendor=true,can_buy=false,expired=true,web_sku=true,gift=true,box=false;
 int coin_cost=-1,limit=0,purchased=0;
 std::vector<int> prices;std::string category;  // category: for the log only
};
inline bool free_claimable(const ShopItem &i){
 if(!i.box||i.vendor||!i.can_buy||i.expired||i.web_sku||i.gift||i.coin_cost!=0)return false;
 for(int p:i.prices)if(p!=0)return false;
 return i.limit>=1&&i.purchased>=0&&i.purchased<i.limit;
}
// Recheck the selected item's identity, current terms and known wallet immediately before Buy.
inline bool free_submission_allowed(const ShopItem &current, const std::string &selected_sku,
                                    const std::string &current_sku, bool catalog_loaded, int coins){
 return catalog_loaded && coins >= 0 && !selected_sku.empty() && selected_sku == current_sku
        && free_claimable(current);
}
// The same free item already bought up to its limit: today's box was claimed.
inline bool free_claimed(const ShopItem &i){
 if(!i.box||i.vendor||i.web_sku||i.gift||i.coin_cost!=0)return false;
 for(int p:i.prices)if(p!=0)return false;
 return i.limit>=1&&i.purchased>=i.limit;
}

// One Buddy category's hearts for today (BuddyShownHeartType values). unknown: no list for the category.
// excited: an excited buddy can still turn single hearts into double hearts, which the game shows as
// open, but a single heart is enough for the daily.
enum Hearts {UNKNOWN,OPEN,FULL};
inline Hearts hearts(const std::vector<int> &types,int unset){
 if(types.empty())return UNKNOWN;
 for(int t:types)if(t==unset)return OPEN;
 return FULL;
}

// A Pokemon that may Mega Evolve for free now. rested_ms: time since its last Mega Evolution ended.
struct Mega {uint64_t id=0;int species=0,form=0;int64_t rested_ms=0;int cost=-1,level=0;bool cooldown=true,deployed=true,active=false,before=false;};
// Zero is the legacy unknown level. Preserve the free-only behavior on older
// profiles while skipping all confirmed levels at or beyond Max.
constexpr int kMegaMaxLevel=3;
inline bool free_mega(const Mega &m){return m.id&&m.before&&!m.deployed&&!m.active&&!m.cooldown&&m.cost==0&&m.level<kMegaMaxLevel;}
// Cycle through rested Megas: the one rested longest goes first.
inline int pick_mega(const std::vector<Mega> &all){
 int best=-1;
 for(size_t i=0;i<all.size();++i)if(free_mega(all[i])&&(best<0||all[i].rested_ms>all[size_t(best)].rested_ms))best=int(i);
 return best;
}

// Prefer the highest offered training league; never retry an already pressed candidate.
// During training the resolution screen only needs to be polled once per second.
inline bool training_party_timed_out(uint64_t elapsed_ms) { return elapsed_ms > 45000; }

struct TrainingResultPoll {
    uint64_t last_ms = 0;
    bool sampled = false;
    bool due(uint64_t now) {
        if (sampled && now >= last_ms && now - last_ms < 1000) return false;
        last_ms = now;
        sampled = true;
        return true;
    }
};

struct TrainingLeague {std::string name;bool locked=false,interactable=true,tried=false;};
inline int training_league_rank(std::string label){
 for(char &c:label)if(c>='A'&&c<='Z')c=char(c+32);
 if(label.find("master")!=std::string::npos||label.find("mestra")!=std::string::npos)return 3;
 if(label.find("ultra")!=std::string::npos)return 2;
 if(label.find("great")!=std::string::npos||label.find("grande")!=std::string::npos)return 1;
 return 0;
}
inline int pick_training_league(const std::vector<TrainingLeague> &all){
 int best=-1,best_rank=-1;
 for(size_t i=0;i<all.size();++i){
  const auto &v=all[i];if(v.locked||!v.interactable||v.tried)continue;
  int rank=training_league_rank(v.name);if(rank>best_rank){best=int(i);best_rank=rank;}
 }
 return best;
}

// Great-circle distance in metres.
inline double distance_m(double lat1,double lon1,double lat2,double lon2){
 const double r=6371008.8,p=3.14159265358979323846/180;
 const double a=std::sin((lat2-lat1)*p/2),b=std::sin((lon2-lon1)*p/2);
 const double h=a*a+std::cos(lat1*p)*std::cos(lat2*p)*b*b;
 return 2*r*std::asin(std::sqrt(std::fmin(1.0,h)));
}
}  // namespace pgs_dailies
