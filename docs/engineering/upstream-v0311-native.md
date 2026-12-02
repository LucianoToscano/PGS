# Port v0.3.11: native

Initial draft, not compiled. Omitted hunks require reconciliation.

- pgs/native/CMakeLists.txt: 1/2 — @@ -177,7 +178,7 @@ add_library(pgs_core SHARED
- pgs/native/auto_rocket.cpp: 4/4
- pgs/native/auto_rocket_policy.h: 1/1
- pgs/native/auto_rocket_policy_test.cpp: 1/1
- pgs/native/combat_host.cpp: 3/3
- pgs/native/dailies.cpp: 1/1
- pgs/native/dailies.h: 1/1
- pgs/native/dailies_policy.h: 1/1
- pgs/native/dailies_policy_test.cpp: 1/1
- pgs/native/encounter_host.cpp: 3/3
- pgs/native/smart_battle.cpp: 8/8
- pgs/native/smart_catch.cpp: 5/6 — @@ -185,10 +202,14 @@ extern "C" int pgr_smart_plan(void *target,void *itemBag,uint64_t owner,PgrSmart
- pgs/native/smart_catch.h: 7/8 — @@ -211,7 +221,7 @@ struct PgrSmartBinding {
- pgs/native/smart_catch_binding.cpp: 2/3 — @@ -350,15 +349,11 @@ int pgr_smart_ensure_bound(uint64_t owner) {
- pgs/native/smart_catch_test.cpp: 6/8 — @@ -35,15 +39,21 @@ void gc_free(uintptr_t h){assert(roots.erase(h)==1);}; @@ -79,13 +89,14 @@ void *from_reflection(void *o){assert(o==&closed);return tag(CLOSED);}
- pgs/native_harness.py: 1/1

Atualização: conflitos dos módulos nativos reconciliados; regressões e fixtures Linux aprovados no run 46814289958. Homologação Android e compilação geral pendentes.
