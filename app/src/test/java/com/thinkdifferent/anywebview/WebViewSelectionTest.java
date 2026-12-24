package com.thinkdifferent.anywebview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.thinkdifferent.anywebview.injector.WebViewProviderInjector;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

public class WebViewSelectionTest {

    @Test
    public void rootFailureMapsToRootFailedRegardlessOfSyncState() {
        // su may be missing, hidden, or refuse silently; the UI deliberately uses one failure message.
        assertEquals(WebViewSelection.Result.ROOT_FAILED,
                WebViewSelection.outcomeFor(false, true, false));
        assertEquals(WebViewSelection.Result.ROOT_FAILED,
                WebViewSelection.outcomeFor(false, false, false));
    }

    @Test
    public void rootSuccessAndResetMapToExistingMessages() {
        assertEquals(WebViewSelection.Result.APPLIED,
                WebViewSelection.outcomeFor(false, true, true));
        assertEquals(WebViewSelection.Result.APPLIED_LOCALLY,
                WebViewSelection.outcomeFor(false, false, true));
        assertEquals(WebViewSelection.Result.CLEARED,
                WebViewSelection.outcomeFor(true, false, false));
    }

    @Test
    public void remotePreferenceConstantsMatchAcrossModules() {
        assertEquals(WebViewProviderInjector.SELECTION_PREFS_GROUP, WebViewSelection.GROUP);
        assertEquals(WebViewProviderInjector.SELECTION_PREFS_KEY, WebViewSelection.KEY);
    }

    @Test
    public void waitForExitReturnsTrueOnlyOnZeroExit() throws Exception {
        assertTrue(WebViewSelection.waitForExit(() -> 0, 500L, 5L));
        long t0 = System.currentTimeMillis();
        assertFalse(WebViewSelection.waitForExit(() -> 1, 500L, 5L));
        assertTrue("non-zero exit returns promptly", System.currentTimeMillis() - t0 < 300L);
    }

    @Test
    public void waitForExitPollsWhileRunningAndSucceedsAfterwards() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        assertTrue(WebViewSelection.waitForExit(() -> {
            if (calls.incrementAndGet() < 3) {
                throw new IllegalThreadStateException("still running");
            }
            return 0;
        }, 2000L, 5L));
        assertEquals(3, calls.get());
    }

    @Test
    public void waitForExitTimesOutInsteadOfBlockingForever() throws Exception {
        long t0 = System.currentTimeMillis();
        boolean ok = WebViewSelection.waitForExit(() -> {
            throw new IllegalThreadStateException("never exits (ignored prompt)");
        }, 40L, 5L);
        long elapsed = System.currentTimeMillis() - t0;
        assertFalse(ok);
        assertTrue("timeout respected (elapsed=" + elapsed + "ms)", elapsed < 1000L);
    }
}
