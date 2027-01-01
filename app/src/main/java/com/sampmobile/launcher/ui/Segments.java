package com.sampmobile.launcher.ui;

import android.content.res.ColorStateList;
import android.widget.TextView;

import com.sampmobile.launcher.R;
import com.sampmobile.launcher.utils.LauncherThemeManager;

/** Segmented tabs made of plain TextViews: the chosen one gets an accent pill. */
public final class Segments {

    private Segments() {
    }

    public static void select(int selected, TextView... tabs) {
        for (int i = 0; i < tabs.length; i++) {
            TextView tab = tabs[i];
            boolean on = i == selected;
            if (on) {
                tab.setBackgroundResource(R.drawable.rd_segment_on);
                tab.setBackgroundTintList(ColorStateList.valueOf(LauncherThemeManager.getAccentColor(tab.getContext())));
            } else {
                tab.setBackground(null);
            }
            tab.setTextColor(tab.getContext().getColor(on ? R.color.launcher_on_accent : R.color.launcher_text_dim));
        }
    }
}
