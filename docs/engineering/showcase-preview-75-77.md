# Showcase preview candidate — tasks 75, 76, 77

Reference: DevPGSV/PGRazor commit 469a40ed3232851e0e8e84dd83f67ef49d4e9b9a (showcase_policy.h, showcase_tags.h, showcase_retention.h). Historical community review identifies metadata 0.435.2; target profile 0.439.0 is not verified for this feature. Existing transfer_policy.h and transfer_facts.h remain unchanged.

Milestone 75: rank user-supplied comparable scores per canonical type, stable tie-break, full-snapshot validation. No invented formula.
Milestone 76: preview desired tag memberships only; no tag IDs adopted by name, no RPC, no creation or removal.
Milestone 77: preview conservative additional keep veto; unknown IDs, invalid or stale snapshots keep. A false veto is not permission to delete. Existing policy and all independent protections remain authoritative.

Host fixture: g++ -std=c++17 -Wall -Wextra -Werror pgs/native/showcase_preview_policy_test.cpp -o /tmp/showcase-preview && /tmp/showcase-preview

Next: verify target score semantics and authorized complete profile-scoped snapshot; test generation/account invalidation, ownership of tags and integration with existing transfer policy separately. No runtime wiring or automatic inventory changes in this candidate.
