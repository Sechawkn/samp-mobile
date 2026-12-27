package com.sampmobile.launcher.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AppLanguageTest {
    @Test
    public void indonesianUnlessEnglishWasChosen() {
        assertEquals("id", AppLanguage.normalize(""));
        assertEquals("id", AppLanguage.normalize(null));
        assertEquals("id", AppLanguage.normalize("id-ID"));
        assertEquals("id", AppLanguage.normalize("in"));
        assertEquals("id", AppLanguage.normalize("zh-CN"));
        assertEquals("en", AppLanguage.normalize("en"));
        assertEquals("en", AppLanguage.normalize("en-US,id"));
    }
}
