package com.sampmobile.launcher.ui;

import android.content.Context;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.sampmobile.launcher.R;

/** Per-app language selection for the launcher UI. */
public final class AppLanguage {
    /** Language tags in dialog order; the first one is the default. */
    static final String[] TAGS = {"id", "en"};

    private AppLanguage() {
    }

    /** Dialog row for a stored tag list such as "en-US"; anything but English shows Indonesian. */
    static int indexOf(String languageTags) {
        return languageTags != null && languageTags.split("[,-]")[0].equals("en") ? 1 : 0;
    }

    /** Makes Indonesian the language until the user picks one. Call after Activity.onCreate. */
    public static void applyDefault() {
        if (AppCompatDelegate.getApplicationLocales().isEmpty()) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(TAGS[0]));
        }
    }

    public static void showPicker(Context context) {
        String[] names = {"Bahasa Indonesia", "English"};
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
