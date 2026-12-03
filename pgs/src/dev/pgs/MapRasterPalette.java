package dev.pgs;

/**
 * Interim palette for the existing OSM raster tiles, not a vector map style.
 * Applied only at draw time; no new tiles, images, cache files or network requests.
 * Android ColorMatrix uses straight RGBA channels, and the alpha row is unchanged.
 * Keep the classic option while vector cartography is being evaluated.
 */
final class MapRasterPalette {
    private MapRasterPalette() {}
    static float[] matrix(boolean dark) {
        return dark ? new float[]{
            -.60f,-.18f,-.04f,0,225,
            -.38f,-.44f,-.03f,0,243,
            -.38f,-.10f,-.31f,0,242,
            0,0,0,1,0
        } : new float[]{
            .93f,-.18f,.05f,0,23,
            .05f,.88f,.02f,0,18,
            -.65f,.10f,1.45f,0,5,
            0,0,0,1,0
        };
    }
}
