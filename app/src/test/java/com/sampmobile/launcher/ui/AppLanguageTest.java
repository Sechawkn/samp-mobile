package com.sampmobile.launcher.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AppLanguageTest {
    @Test
    public void mapsStoredTagsToDialogRows() {
        assertEquals(0, AppLanguage.indexOf(""));
        assertEquals(0, AppLanguage.indexOf("id-ID"));
        assertEquals(0, AppLanguage.indexOf("in"));
        assertEquals(1, AppLanguage.indexOf("en-US,id"));
        assertEquals(0, AppLanguage.indexOf("zh-CN"));
    }
}
