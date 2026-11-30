package dev.pgs;

import java.util.Collections;
import java.util.IllegalFormatException;
import java.util.Locale;
import java.util.Map;

/** Offline translations for PGS-owned UI. Never changes the host game's Locale or data. */
public final class I18n {
    private static volatile Translator active = new Translator("en", Collections.emptyMap());
    static final String LEGACY_DISPLAY_NAME = "PG" + "Razor";
    private static boolean initialized;

    private I18n() {}

    /** A saved preference takes effect only at the next process start, not on Activity resume. */
    public static synchronized void init(String selection, Locale systemLocale) {
        if (initialized) return;
        active = forLanguage(selection, systemLocale);
        initialized = true;
    }

    /** An independent immutable translator, also used by the host-JVM regression suite. */
    public static Translator forLanguage(String selection, Locale systemLocale) {
        String code = LanguagePrefs.resolve(selection, systemLocale);
        return new Translator(code, I18nCatalog.load(code));
    }

    public static String language() { return active.language(); }
    /** Stable display-only locale marker for the existing native IV presentation field. */
    public static char nativeDisplayLocale() {
        switch(language()) {
            case "de": return '1'; case "es": return '2'; case "fr": return '3';
            case "pt-BR": return '4'; case "ru": return '5'; case "it": return '6';
            case "zh-Hant": return '7'; case "nl": return '8'; case "th": return '9';
            case "ko": return 'a'; default: return '0';
        }
    }
    /** Display-only branding: preserve catalog keys, serialized preferences and opaque arguments. */
    private static String brand(String text) { return text == null ? "" : text.replace(LEGACY_DISPLAY_NAME, "PGS"); }
    public static String t(String english) { return brand(active.text(english)); }
    public static String format(String english, Object... arguments) {
        try {
            return String.format(Locale.ROOT, brand(active.text(english)), arguments);
        } catch (IllegalFormatException invalidTranslation) {
            return String.format(Locale.ROOT, brand(english), arguments);
        }
    }

    /** Only call for fixed UI choices; account names, route names and game data stay untouched. */
    public static String[] options(String[] english) {
        String[] result = new String[english.length];
        for (int i = 0; i < english.length; i++) result[i] = t(english[i]);
        return result;
    }

    /** A settings label followed by an opaque value. Never translates the value itself. */
    public static String row(String english) { return brand(active.row(english)); }

    public static final class Translator {
        private final String language;
        private final Map<String, String> messages;

        private Translator(String language, Map<String, String> messages) {
            this.language = language;
            this.messages = Collections.unmodifiableMap(messages);
        }

        public String language() { return language; }

        /** Exact keys only: never rewrite arbitrary substrings or user-supplied arguments. */
        public String text(String english) {
            if (english == null) return "";
            // Accept old immutable UI source labels while the compiled callers migrate.
            // Saved preferences, arbitrary arguments and game data are never rewritten.
            String canonical = brand(english);
            String translated = messages.get(canonical);
            return translated == null || translated.isEmpty() ? english : translated;
        }

        public String row(String english) {
            if (english == null) return "";
            String canonical = brand(english);
            String translated = messages.get(canonical);
            if (translated != null && !translated.isEmpty()) return translated;
            int split = canonical.indexOf(": ");
            if (split > 0) {
                String label = messages.get(canonical.substring(0, split));
                if (label != null && !label.isEmpty()) return label + ": " + english.substring(split + 2);
            }
            return english;
        }

        /** Formatting is confined to UI templates; arguments and coordinate syntax are preserved. */
        public String format(String english, Object... arguments) {
            try {
                return String.format(Locale.ROOT, text(english), arguments);
            } catch (IllegalFormatException invalidTranslation) {
                // A broken translation must not crash the game. Catalog checks reject it in CI.
                return String.format(Locale.ROOT, english, arguments);
            }
        }
    }
}
