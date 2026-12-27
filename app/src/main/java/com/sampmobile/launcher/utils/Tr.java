package com.sampmobile.launcher.utils;

import android.content.Context;

import androidx.core.content.ContextCompat;

/** Localised strings for code that has no Context at hand. */
public final class Tr {
    private static volatile Context app;

    private Tr() {
    }

    public static void init(Context context) {
        app = context.getApplicationContext();
    }

    /**
     * Returns the raw string (format specifiers untouched) in the language chosen for the app.
     * The original text is returned only when no app context exists, as in JVM unit tests.
     */
    public static String s(int id, String original) {
        Context context = app;
        return context == null ? original : ContextCompat.getContextForLanguage(context).getString(id);
    }
}
