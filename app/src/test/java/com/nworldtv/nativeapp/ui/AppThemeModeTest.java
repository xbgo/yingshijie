package com.nworldtv.nativeapp.ui;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AppThemeModeTest {
    @Test
    public void fromKeyDefaultsSafely() {
        assertEquals(AppThemeMode.DEFAULT, AppThemeMode.fromKey(null));
        assertEquals(AppThemeMode.DEFAULT, AppThemeMode.fromKey(""));
        assertEquals(AppThemeMode.DEFAULT, AppThemeMode.fromKey("   "));
        assertEquals(AppThemeMode.DEFAULT, AppThemeMode.fromKey("default"));
        assertEquals(AppThemeMode.DEFAULT, AppThemeMode.fromKey("unknown"));
    }

    @Test
    public void fromKeyParsesGlassCaseInsensitively() {
        assertEquals(AppThemeMode.GLASS, AppThemeMode.fromKey("glass"));
        assertEquals(AppThemeMode.GLASS, AppThemeMode.fromKey(" GLASS "));
        assertEquals(AppThemeMode.GLASS, AppThemeMode.fromKey("Glass"));
    }

    @Test
    public void metadataAndFlagsMatch() {
        assertEquals("default", AppThemeMode.DEFAULT.key());
        assertEquals("默认彩色", AppThemeMode.DEFAULT.label());
        assertFalse(AppThemeMode.DEFAULT.isGlass());

        assertEquals("glass", AppThemeMode.GLASS.key());
        assertEquals("暗晶玻璃", AppThemeMode.GLASS.label());
        assertTrue(AppThemeMode.GLASS.isGlass());
    }
}
