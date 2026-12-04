package dev.pgs;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** Display-only item art. The item name and exact ID still own all gameplay settings. */
final class ItemArtworkView extends FrameLayout {
    private final int itemId;
    private final ImageView image;
    private final MenuIcon placeholder;
    private long lastRevision = -1, nextRefresh;
    private boolean lastRoot;
    private Bitmap displayed;

    ItemArtworkView(Context context, int itemId) {
        super(context);
        this.itemId = itemId;
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setClickable(false);
        setFocusable(false);
        image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        placeholder = new MenuIcon(context, MenuIcon.BAG);
        placeholder.disabled = true;
        int edge = Math.max(1, MapTheme.dp(context, 24));
        addView(placeholder, new FrameLayout.LayoutParams(edge, edge, Gravity.CENTER));
        addView(image, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        refresh();
    }

    void refresh() {
        long revision = PgsAssetManager.nativeRevision();
        boolean root = PgAssets.rooted();
        long now=System.nanoTime();
        if(lastRoot==root&&!PgsAssetManager.refreshDue(lastRevision,revision,nextRefresh,now))return;
        lastRevision = revision;nextRefresh=now+PgsAssetManager.ART_REFRESH_NS;
        lastRoot = root;
        Bitmap next = PgsAssetManager.item(getContext(), itemId);
        if (next != displayed) {
            displayed = next;
            image.setImageBitmap(next);
        }
        image.setVisibility(next == null ? View.INVISIBLE : View.VISIBLE);
        placeholder.setVisibility(next == null ? View.VISIBLE : View.INVISIBLE);
        placeholder.invalidate();
    }
}
