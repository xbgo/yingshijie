package com.nworldtv.nativeapp.dlna;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PlaybackQueueTest {
    @Test
    public void setCurrentUri_sameUrlPreservesNextUri() {
        PlaybackQueue queue = new PlaybackQueue();
        assertTrue(queue.setCurrentUri("http://example.com/1.mp4", "m1").changed);
        queue.setNextUri("http://example.com/2.mp4", "m2");

        PlaybackQueue.SetUriResult repeat = queue.setCurrentUri("http://example.com/1.mp4", "m1-updated");
        assertFalse(repeat.changed);
        PlaybackQueue.Snapshot snap = queue.snapshot();
        assertEquals("http://example.com/2.mp4", snap.nextUrl);
        assertEquals("m1-updated", snap.currentMetadata);
        assertEquals("STOPPED", snap.transportState);
    }

    @Test
    public void setCurrentUri_changedUrlClearsQueuedNext() {
        PlaybackQueue queue = new PlaybackQueue();
        queue.setCurrentUri("http://example.com/1.mp4", "m1");
        queue.setNextUri("http://example.com/2.mp4", "m2");

        PlaybackQueue.SetUriResult changed = queue.setCurrentUri("http://example.com/3.mp4", "m3");
        assertTrue(changed.changed);
        assertEquals("", queue.snapshot().nextUrl);
        assertEquals("", queue.snapshot().nextMetadata);
    }

    @Test
    public void previousAndAdvanceToNext_walkHistoryAndConsumeQueuedNext() {
        PlaybackQueue queue = new PlaybackQueue();
        assertNull(queue.movePrevious());
        assertNull(queue.advanceToNext());

        queue.setCurrentUri("http://example.com/1.mp4", "m1");
        queue.setCurrentUri("http://example.com/2.mp4", "m2");
        queue.setNextUri("http://example.com/3.mp4", "m3");

        assertEquals("http://example.com/1.mp4", queue.movePrevious());
        assertNull(queue.movePrevious());
        assertEquals("http://example.com/2.mp4", queue.advanceToNext());
        assertEquals("http://example.com/3.mp4", queue.advanceToNext());
        assertEquals("", queue.snapshot().nextUrl);
        assertNull(queue.advanceToNext());
    }

    @Test
    public void history_isCappedAtMaxSize() {
        PlaybackQueue queue = new PlaybackQueue();
        for (int i = 1; i <= PlaybackQueue.MAX_HISTORY_SIZE + 5; i++) {
            queue.setCurrentUri("http://example.com/" + i + ".mp4", "");
        }
        int stepsBack = 0;
        while (queue.movePrevious() != null) {
            stepsBack++;
        }
        assertEquals(PlaybackQueue.MAX_HISTORY_SIZE - 1, stepsBack);
        assertEquals("http://example.com/6.mp4", queue.currentUrl());
    }

    @Test
    public void clearCurrentStream_resetsActiveAndQueuedState() {
        PlaybackQueue queue = new PlaybackQueue();
        queue.setCurrentUri("http://example.com/1.mp4", "m1");
        queue.setNextUri("http://example.com/2.mp4", "m2");
        queue.setTransportState("PLAYING");

        queue.clearCurrentStream();
        PlaybackQueue.Snapshot snap = queue.snapshot();
        assertEquals("", snap.currentUrl);
        assertEquals("", snap.currentMetadata);
        assertEquals("", snap.nextUrl);
        assertEquals("", snap.nextMetadata);
        assertEquals("STOPPED", snap.transportState);
    }
}
