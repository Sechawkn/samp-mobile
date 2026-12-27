package com.sampmobile.launcher.ui;

import android.content.Context;
import android.content.res.Configuration;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.LocaleManagerCompat;
import androidx.core.os.LocaleListCompat;

import com.sampmobile.launcher.R;

import java.util.Locale;

/** App language: Indonesian unless the user picked English. The system language is not used. */
public final class AppLanguage {
    public static final String INDONESIAN = "id";
    public static final String ENGLISH = "en";

    private AppLanguage() {
    }

    /** Maps a stored tag list ("", "en-US", "zh-CN", ...) to a supported language. */
    static String normalize(String languageTags) {
        return languageTags != null && languageTags.split("[,_-]")[0].equals(ENGLISH) ? ENGLISH : INDONESIAN;
    }

    public static String current(Context context) {
        return normalize(LocaleManagerCompat.getApplicationLocales(context).toLanguageTags());
    }

    /** A context whose resources use the app language, including before the user has chosen one. */
    public static Context wrap(Context base) {
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        configuration.setLocale(Locale.forLanguageTag(current(base)));
        return base.createConfigurationContext(configuration);
    }

    /** Replaces a stored choice that is no longer offered. Call after Activity.onCreate. */
    public static void dropUnsupportedChoice() {
        LocaleListCompat stored = AppCompatDelegate.getApplicationLocales();
        if (!stored.isEmpty()) {
            String language = stored.get(0).getLanguage();
            if (!language.equals(ENGLISH) && !language.equals(INDONESIAN) && !language.equals("in")) {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(INDONESIAN));
            }
        }
    }

    public static void showPicker(Context context) {
        String[] tags = {INDONESIAN, ENGLISH};
        String[] names = {"Bahasa Indonesia", "English"};
        int current = current(context).equals(ENGLISH) ? 1 : 0;
        new AlertDialog.Builder(context)
                .setTitle(R.string.language_label)
                .setSingleChoiceItems(names, current, (dialog, which) -> {
                    dialog.dismiss();
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags[which]));
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
