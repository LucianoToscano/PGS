package dev.pgs;

import java.nio.charset.StandardCharsets;

/** Shared limit for serialized favorites and local event bookmarks. */
public final class SavedPlacesBounds {
    public static final int MAX_BYTES = 64 * 1024;
    private SavedPlacesBounds() {}
    public static boolean withinLimit(String raw) {
        // Avoid allocating an encoded copy for documents already too long in UTF-16.
        return raw != null && raw.length() <= MAX_BYTES
                && raw.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
    }
}
