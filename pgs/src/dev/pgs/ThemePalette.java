package dev.pgs;

/** Candidate accent tokens for SettingsUi. No preference or runtime switch is changed yet. */
final class ThemePalette {
    static final String DEFAULT = "default", AMETHYST = "amethyst";
    final int accent, fill, onFill;
    private ThemePalette(int accent, int fill, int onFill) {
        this.accent = accent; this.fill = fill; this.onFill = onFill;
    }
    static String normalize(String id) { return AMETHYST.equals(id) ? AMETHYST : DEFAULT; }
    static ThemePalette resolve(String id, boolean dark) {
        if (AMETHYST.equals(normalize(id)))
            return dark ? new ThemePalette(0xffd5b5ff, 0xff6233a4, 0xffffffff)
                        : new ThemePalette(0xff6431a2, 0xff6431a2, 0xffffffff);
        // Keep the exact existing SettingsUi tokens for existing installations.
        return dark ? new ThemePalette(0xff45e1ba, 0xff0b6e58, 0xff06231d)
                    : new ThemePalette(0xff00745c, 0xff00745c, 0xffffffff);
    }
    int soft() { return (accent & 0x00ffffff) | 0x1f000000; }
    int ripple() { return (accent & 0x00ffffff) | 0x33000000; }
}
