#pragma once
// Offline candidate: no game binding, tag write, or transfer authorization.
// The caller supplies comparable scores from ONE verified contest rule.
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <set>
#include <vector>
namespace pgs_showcase_preview {
constexpr unsigned types = 18;
constexpr size_t max_rows = 25000;
struct Row {
    uint64_t id, created;
    uint32_t mask;
    std::array<double, types> score;
};
struct Preview {
    bool valid = false;
    std::array<std::vector<uint64_t>, types> tags;
    std::set<uint64_t> protected_ids;
    std::set<uint64_t> observed_ids;
    // This is only an additional keep veto, never a permission to transfer.
    bool keep_veto(uint64_t id, bool same_fresh_snapshot) const {
        return !valid || !same_fresh_snapshot || !observed_ids.count(id)
            || protected_ids.count(id);
    }
};
inline Preview build(const std::vector<Row>& rows, unsigned slots,
                     bool complete, bool comparable) {
    if (!complete || !comparable || slots < 1 || slots > 3
            || rows.size() > max_rows) return {};
    Preview out;
    std::array<std::vector<const Row*>, types> buckets;
    for (const auto& row : rows) {
        if (!row.id || !row.created || !row.mask || (row.mask >> types)
                || !out.observed_ids.insert(row.id).second) return {};
        unsigned n = 0;
        for (unsigned t = 0; t < types; ++t) {
            if (!(row.mask & (uint32_t(1) << t))) continue;
            if (++n > 2 || !std::isfinite(row.score[t]) || row.score[t] <= 0)
                return {};
            buckets[t].push_back(&row);
        }
    }
    for (unsigned t = 0; t < types; ++t) {
        auto& bucket = buckets[t];
        std::sort(bucket.begin(), bucket.end(), [t](const Row* a, const Row* b) {
            if (a->score[t] != b->score[t]) return a->score[t] > b->score[t];
            if (a->created != b->created) return a->created < b->created;
            return a->id < b->id;
        });
        for (size_t i = 0; i < std::min<size_t>(slots, bucket.size()); ++i) {
            out.tags[t].push_back(bucket[i]->id);
            out.protected_ids.insert(bucket[i]->id);
        }
    }
    out.valid = true;
    return out;
}
} // namespace pgs_showcase_preview
