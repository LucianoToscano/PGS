package dev.pgs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Manual, ephemeral nickname preview; copy is the only side effect. */
final class NicknameDialog {
    private NicknameDialog() {}
    static void show(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Context ui = MapTheme.wrap(activity);
        LinearLayout body = new LinearLayout(ui); body.setOrientation(LinearLayout.VERTICAL);
        int pad = MapTheme.dp(ui, 16); body.setPadding(pad, pad, pad, pad);
        TextView help = new TextView(ui);
        help.setText(I18n.t("Enter the values shown in Pokémon details. Copy the preview to rename manually."));
        body.addView(help);
        EditText name = field(body, "Current name (optional)", "", 96);
        EditText iv = field(body, "IVs: attack/defense/stamina (0–15)", "", 32);
        iv.setHint("15/14/15");
        EditText level = field(body, "Level (optional)", "", 12);
        EditText rank = field(body, "PvP rank (optional)", "", 12);
        EditText pattern = field(body, "Nickname pattern", "{name} {iv}", 96);
        TextView tokens = new TextView(ui);
        tokens.setText("{name}  {iv}  {a}/{d}/{s}  {lvl}  {rank}");
        tokens.setTextIsSelectable(true); body.addView(tokens);
        TextView result = new TextView(ui); result.setTextSize(22);
        result.setTypeface(Typeface.DEFAULT_BOLD); result.setTextIsSelectable(true); body.addView(result);
        TextView status = new TextView(ui); body.addView(status);
        Button copy = new Button(ui); copy.setAllCaps(false); copy.setText(I18n.t("Copy")); body.addView(copy);
        final String[] preview = {null};
        Runnable update = () -> {
            preview[0] = NicknamePolicy.render(pattern.getText().toString(), name.getText().toString(),
                iv.getText().toString(), level.getText().toString(), rank.getText().toString());
            result.setText(preview[0] == null ? "—" : preview[0]);
            copy.setEnabled(preview[0] != null);
            status.setText(preview[0] == null ? I18n.t("Check the pattern and values. The preview must fit within 12 characters.") : preview[0].length() + "/12");
        };
        TextWatcher watcher = new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) { update.run(); }
            public void afterTextChanged(Editable e) {}
        };
        for (EditText field : new EditText[]{name, iv, level, rank, pattern}) field.addTextChangedListener(watcher);
        copy.setOnClickListener(v -> {
            if (preview[0] == null) return;
            try {
                ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText(I18n.t("Pokémon nickname generator"), preview[0]));
                    status.setText(I18n.t("Copied to clipboard"));
                }
            } catch (RuntimeException error) { status.setText(I18n.t("Copy failed")); }
        });
        update.run();
        ScrollView scroll = new ScrollView(ui); scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle(I18n.t("Pokémon nickname generator"))
            .setView(scroll).setPositiveButton(I18n.t("Done"), null).create();
        DialogLifecycle.bind(activity, dialog, () -> {
            for (EditText field : new EditText[]{name, iv, level, rank, pattern}) field.removeTextChangedListener(watcher);
            preview[0] = null;
        });
        dialog.setOnShowListener(d -> { MapTheme.style(body); MapTheme.styleButtons(dialog); });
        dialog.show();
    }
    private static EditText field(LinearLayout body, String label, String value, int limit) {
        Context ui = body.getContext();
        TextView text = new TextView(ui); text.setText(I18n.t(label)); body.addView(text);
        EditText input = new EditText(ui); input.setSingleLine(true);
        input.setContentDescription(I18n.t(label)); input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        input.setText(value); body.addView(input); return input;
    }
}
