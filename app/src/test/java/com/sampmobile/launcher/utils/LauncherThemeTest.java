package com.sampmobile.launcher.utils;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LauncherThemeTest {
    @Test
    public void defaultAccentIsEmerald() {
        assertEquals(0xFF10B981, LauncherThemeManager.hueToAccentColor(LauncherThemeManager.DEFAULT_HUE));
    }
}
