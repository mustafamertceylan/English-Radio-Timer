package com.example.radio_timer;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Faz B2 S19: kaydırarak kapatma kuralları. */
public class SheetStateRulesTest {

    @Test
    public void isSessionActive_activeStates() {
        assertTrue(SheetStateRules.isSessionActive(RadioService.STATE_PLAYING));
        assertTrue(SheetStateRules.isSessionActive(RadioService.STATE_PAUSED));
        assertTrue(SheetStateRules.isSessionActive(RadioService.STATE_CONNECTING));
        assertTrue(SheetStateRules.isSessionActive(RadioService.STATE_BUFFERING));
        assertTrue(SheetStateRules.isSessionActive(RadioService.STATE_INTERRUPTED));
        assertTrue(SheetStateRules.isSessionActive(RadioService.STATE_ERROR));
    }

    @Test
    public void isSessionActive_inactiveStates() {
        assertFalse(SheetStateRules.isSessionActive(null));
        assertFalse(SheetStateRules.isSessionActive(RadioService.STATE_IDLE));
        assertFalse(SheetStateRules.isSessionActive(RadioService.STATE_COMPLETED));
    }

    @Test
    public void isSessionClosable_includesCompleted() {
        assertTrue(SheetStateRules.isSessionClosable(RadioService.STATE_COMPLETED));
        assertTrue(SheetStateRules.isSessionClosable(RadioService.STATE_PAUSED));
        assertFalse(SheetStateRules.isSessionClosable(RadioService.STATE_IDLE));
        assertFalse(SheetStateRules.isSessionClosable(null));
    }

    @Test
    public void canSwipeDismiss_onlyCollapsedActiveUnlocked() {
        assertTrue(SheetStateRules.canSwipeDismiss(true, true, false));
        assertFalse(SheetStateRules.canSwipeDismiss(false, true, false)); // açık sayfa
        assertFalse(SheetStateRules.canSwipeDismiss(true, false, false)); // boştaki mini
        assertFalse(SheetStateRules.canSwipeDismiss(true, true, true));   // kilitli
        assertFalse(SheetStateRules.canSwipeDismiss(false, false, true));
    }

    @Test
    public void offerUndo() {
        assertTrue(SheetStateRules.offerUndo(true, false));
        assertTrue(SheetStateRules.offerUndo(false, true));
        assertTrue(SheetStateRules.offerUndo(true, true));
        assertFalse(SheetStateRules.offerUndo(false, false));
    }
}
