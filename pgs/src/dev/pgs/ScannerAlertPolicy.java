package dev.pgs;

import java.util.LinkedHashSet;

/** Classification uses confirmed encounter facts only; no extra encounters or network calls. */
final class ScannerAlertPolicy {
    enum Kind { SHINY, SHUNDO, LEGENDARY }
    static Kind classify(boolean shiny, int dex, int attack, int defense, int stamina) {
        if (!shiny || dex < 1 || dex > 2000) return null;
        if (attack == 15 && defense == 15 && stamina == 15) return Kind.SHUNDO;
        return PokemonCategories.matches(PokemonCategories.LEGENDARY, dex, false) ? Kind.LEGENDARY : Kind.SHINY;
    }
    /** Account/session-local, bounded receipt cache. Call under the owning scanner lock. */
    static final class Receipts {
        private final LinkedHashSet<String> ids = new LinkedHashSet<>();
        boolean accept(String id) {
            if (id == null || !id.matches("[0-9]{1,20}") || id.matches("0+")) return false;
            if (!ids.add(id)) return false;
            if (ids.size() > 256) ids.remove(ids.iterator().next());
            return true;
        }
        void clear() { ids.clear(); }
    }
}
