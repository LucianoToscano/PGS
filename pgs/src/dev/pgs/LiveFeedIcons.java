package dev.pgs;

import android.content.Context;
import android.graphics.Bitmap;

/** Resolves feed artwork through the shared, bounded local PGS cache. */
public final class LiveFeedIcons {
    private final Context context;

    public LiveFeedIcons(Context context) {
        Context app = context != null ? context.getApplicationContext() : null;
        this.context = app != null ? app : context;
    }

    /**
     * Bundled bitmap for an entry, or {@code null} when no suitable asset exists (the row then draws a
     * lettered fallback). Egg/boss state is read from the entry's hatch timestamp and confirmed-boss
     * flag, never from display text, so a stale egg row never shows a fabricated live boss.
     */
    public Bitmap iconFor(LiveFeedData.Entry e, long now) {
        if (e == null || e.kind == null) return null;
        switch (e.kind) {
            case POKEMON: return species(e.dexId);
            case STOP:    return mapIcon("stop.png");
            case GYM:     return mapIcon(teamIcon(e.team));
            case RAID:    return raidIcon(e, now);
            case STATION: return species(e.dexId); // a known power-spot boss uses its sprite, else fallback glyph
            default:      return null;
        }
    }

    private Bitmap raidIcon(LiveFeedData.Entry e, long now) {
        if (e.raidHatchAt > now) return mapIcon(eggIcon((int) Math.round(e.level))); // unhatched: show the egg
        if (e.raidBossLive) {
            Bitmap sprite = species(e.dexId);
            if (sprite != null) return sprite;
        }
        return mapIcon("raid-active.png"); // hatched but boss unconfirmed/missing — no predicted boss
    }

    private static String eggIcon(int level) {
        if (level == 5) return "raid-legendary.png";
        if (level == 3 || level == 4) return "raid-rare.png";
        return "raid-normal.png"; // unknown/special/low tier keeps the plain egg cue
    }

    private static String teamIcon(int team) {
        switch (team) {
            case 1: return "team-blue.png";
            case 2: return "team-red.png";
            case 3: return "team-yellow.png";
            default: return "gym.png"; // uncontested/unknown stays neutral, never a fabricated team colour
        }
    }

    /** The bundled sprite for a species, or null (used by the Nearby list). */
    public Bitmap pokemon(int dexId) { return species(dexId); }

    Bitmap species(int dexId) {
        return PgsAssetManager.species(context,dexId);
    }

    private Bitmap mapIcon(String name) {
        return PgsAssetManager.gameMapIcon(context,name);
    }
}
