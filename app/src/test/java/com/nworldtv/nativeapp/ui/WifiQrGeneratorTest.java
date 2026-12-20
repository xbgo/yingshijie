package com.nworldtv.nativeapp.ui;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class WifiQrGeneratorTest {
    @Test
    public void escapeWifiField_escapesSpecialCharacters() {
        assertEquals("", WifiQrGenerator.escapeWifiField(null));
        assertEquals("a\\\\b\\;c\\:d\\,e", WifiQrGenerator.escapeWifiField("a\\b;c:d,e"));
    }

    @Test
    public void buildWifiQrPayload_requiresBothSsidAndPassword() {
        assertEquals("", WifiQrGenerator.buildWifiQrPayload("", "12345678"));
        assertEquals("", WifiQrGenerator.buildWifiQrPayload("CarHotspot", ""));
        assertEquals("WIFI:T:WPA;S:Car\\:Hotspot;P:p\\;a\\,s\\\\s;;",
                WifiQrGenerator.buildWifiQrPayload("Car:Hotspot", "p;a,s\\s"));
    }
}
