package com.sampmobile.launcher.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AppLanguageTest {
    @Test
    public void mapsStoredTagsToDialogRows() {
        assertEquals(0, AppLanguage.indexOf(""));
        assertEquals(1, AppLanguage.indexOf("id-ID"));
        assertEquals(1, AppLanguage.indexOf("in"));
        assertEquals(2, AppLanguage.indexOf("en-US,id"));
        assertEquals(3, AppLanguage.indexOf("zh-CN"));
        assertEquals(0, AppLanguage.indexOf("fr-FR"));
    }
}
