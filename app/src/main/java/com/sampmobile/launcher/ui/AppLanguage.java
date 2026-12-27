package com.sampmobile.launcher.ui;

import android.content.Context;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.sampmobile.launcher.R;

/** Per-app language selection for the launcher UI. */
public final class AppLanguage {
    /** Language tags in dialog order; the empty tag means "follow the system". */
    static final String[] TAGS = {"", "id", "en", "zh-CN"};

    private AppLanguage() {
    }

    /** Dialog row for a stored tag list such as "id-ID" or ""; unknown languages map to "system". */
    static int indexOf(String languageTags) {
        if (languageTags == null || languageTags.isEmpty()) {
            return 0;
        }
        String language = languageTags.split(",")[0].split("-")[0];
        if (language.equals("in")) {
            language = "id";
        }
        for (int i = 1; i < TAGS.length; i++) {
            if (TAGS[i].split("-")[0].equals(language)) {
                return i;
            }
        }
        return 0;
    }

    public static void showPicker(Context context) {
        String[] names = {
                context.getString(R.string.language_system),
                "Bahasa Indonesia",
                "English",
                "中文"
        };
        int current = indexOf(AppCompatDelegate.getApplicationLocales().toLanguageTags());
        new AlertDialog.Builder(context)
                .setTitle(R.string.language_label)
                .setSingleChoiceItems(names, current, (dialog, which) -> {
                    dialog.dismiss();
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(TAGS[which]));
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
