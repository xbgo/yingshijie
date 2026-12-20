package com.nworldtv.nativeapp;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class PlaybackSpeedsTest {
    @Test
    public void speedTable_cyclesAndFormatsCleanly() {
        assertEquals(4, PlaybackSpeeds.count());
        assertEquals(1, PlaybackSpeeds.nextIndex(0));
        assertEquals(2, PlaybackSpeeds.nextIndex(1));
        assertEquals(3, PlaybackSpeeds.nextIndex(2));
        assertEquals(0, PlaybackSpeeds.nextIndex(3));
        assertEquals(0, PlaybackSpeeds.nextIndex(-1));

        assertEquals(1f, PlaybackSpeeds.valueAt(0), 0.0001f);
        assertEquals(1.25f, PlaybackSpeeds.valueAt(1), 0.0001f);
        assertEquals(1.5f, PlaybackSpeeds.valueAt(2), 0.0001f);
        assertEquals(2f, PlaybackSpeeds.valueAt(3), 0.0001f);

        assertEquals("1×", PlaybackSpeeds.formatLabel(0));
        assertEquals("1.25×", PlaybackSpeeds.formatLabel(1));
        assertEquals("1.5×", PlaybackSpeeds.formatLabel(2));
        assertEquals("2×", PlaybackSpeeds.formatLabel(3));
        assertEquals("1×", PlaybackSpeeds.formatLabel(99));
    }
}
