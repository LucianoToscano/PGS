#include "dailies_policy.h"
#include <cassert>
#include <cstdio>
#include <cstring>
using namespace pgs_dailies;

static bool parse(const char *s, Command &c) { return pgs_dailies::parse(s, std::strlen(s), c); }

int main() {
    Command c;
    assert(parse("D1|42|2|15|35.681236|-139.767125", c));
    assert(c.token == 42 && c.step == BUDDY && c.options == 15 && c.latitude > 35.68 && c.longitude < -139.76);
    assert(parse("D1|7|6|0|0|0", c) && c.step == LEADER && c.options == 0);
    const char *bad[] = {"D2|42|2|15|0|0", "D1|0|2|15|0|0", "D1|42|0|15|0|0", "D1|42|7|15|0|0", "D1|42|2|256|0|0",
                         "D1|42|2|15|91|0", "D1|42|2|15|0|181", "D1|42|2|15|0", "D1|42|2|15|0|0|", "D1|42|2|15|1e2|0",
                         "D1|42|2|15|0|-", "D1|42|2|15|--1|0", "D1||2|15|0|0", "D1|42|2|1x|0|0", "D1|42|2|15| 1|0"};
    for (const char *s : bad) { if (parse(s, c)) std::printf("accepted %s\n", s); assert(!parse(s, c)); }

    ShopItem box;
    box.vendor = false; box.can_buy = true; box.expired = false; box.web_sku = false; box.gift = false;
    box.coin_cost = 0; box.limit = 1; box.purchased = 0; box.prices = {0}; box.box = true;
    assert(free_claimable(box) && !free_claimed(box));
    ShopItem claimed = box; claimed.purchased = 1; claimed.can_buy = false;
    assert(!free_claimable(claimed) && free_claimed(claimed));
    ShopItem paid = box; paid.vendor = true; assert(!free_claimable(paid) && !free_claimed(paid));   // real money, even at 0
    ShopItem coins = box; coins.coin_cost = 100; assert(!free_claimable(coins));
    ShopItem dust = box; dust.prices = {0, 500}; assert(!free_claimable(dust) && !free_claimed(dust));
    ShopItem unknown = box; unknown.coin_cost = -1; assert(!free_claimable(unknown));
    ShopItem unlimited = box; unlimited.limit = 0; assert(!free_claimable(unlimited));
    ShopItem web = box; web.web_sku = true; assert(!free_claimable(web));
    ShopItem gift = box; gift.gift = true; assert(!free_claimable(gift) && !free_claimed(gift));
    assert(free_submission_allowed(box,"daily_free","daily_free",true,0));
    assert(!free_submission_allowed(gift,"daily_free","daily_free",true,100));
    assert(!free_submission_allowed(paid,"daily_free","daily_free",true,100));
    assert(!free_submission_allowed(dust,"daily_free","daily_free",true,100));
    assert(!free_submission_allowed(claimed,"daily_free","daily_free",true,100));
    assert(!free_submission_allowed(box,"daily_free","different_sku",true,100));
    assert(!free_submission_allowed(box,"","",true,100));
    assert(!free_submission_allowed(box,"daily_free","daily_free",false,100));
    assert(!free_submission_allowed(box,"daily_free","daily_free",true,-1));
    ShopItem expired = box; expired.expired = true; assert(!free_claimable(expired));
    ShopItem flair = box; flair.box = false; assert(!free_claimable(flair) && !free_claimed(flair));   // free avatar flair

    assert(hearts({}, 0) == UNKNOWN && hearts({1, 0}, 0) == OPEN && hearts({1, 2}, 0) == FULL);

    std::vector<Mega> megas(3);
    for (auto &m : megas) { m.before = true; m.deployed = false; m.active = false; m.cooldown = false; m.cost = 0; }
    megas[0].id = 1; megas[0].rested_ms = 100;
    megas[1].id = 2; megas[1].rested_ms = 900;
    megas[2].id = 3; megas[2].rested_ms = 5000; megas[2].cost = 40;   // not rested enough to be free
    assert(pick_mega(megas) == 1);
    megas[1].level = 3; assert(pick_mega(megas) == 0);
    megas[1].level = 4; assert(pick_mega(megas) == 0);
    megas[1].level = 2; assert(pick_mega(megas) == 1);
    megas[1].level = 0; assert(pick_mega(megas) == 1); // legacy/unknown profile
    megas[1].deployed = true; assert(pick_mega(megas) == 0);
    megas[0].cooldown = true; assert(pick_mega(megas) == -1);

    assert(!training_party_timed_out(24000) && !training_party_timed_out(45000));
    assert(training_party_timed_out(45001));
    TrainingResultPoll poll;
    assert(poll.due(0));
    assert(!poll.due(0) && !poll.due(999));
    assert(poll.due(1000) && !poll.due(1001));
    assert(poll.due(5));  // Clock restarted.
    assert(TrainingResultPoll{}.due(0));  // New training session.

    std::vector<TrainingLeague> leagues={{"Great League"},{"Master League"},{"Ultra League"},{"Other"}};
    assert(pick_training_league(leagues)==1);
    leagues[1].locked=true;assert(pick_training_league(leagues)==2);
    leagues[2].interactable=false;assert(pick_training_league(leagues)==0);
    leagues[0].tried=true;assert(pick_training_league(leagues)==3);
    leagues[3].tried=true;assert(pick_training_league(leagues)==-1);
    assert(training_league_rank("LIGA MESTRA")==3&&training_league_rank("Grande Liga")==1);
    assert(pick_training_league({})==-1);

    assert(distance_m(0, 0, 0, 0) == 0);
    const double d = distance_m(35.0, 139.0, 35.001, 139.0);
    assert(d > 110 && d < 112);
    std::puts("PASS EZ Button Dailies policy: command parse, free box rule, hearts, Mega choice, distance");
    return 0;
}
