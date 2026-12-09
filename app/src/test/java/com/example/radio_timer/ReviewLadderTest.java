package com.example.radio_timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReviewLadderTest {

    @Test
    public void newCardGrades() {
        assertEquals(1, ReviewLadder.daysFor(0, ReviewLadder.AGAIN));
        assertEquals(1, ReviewLadder.daysFor(0, ReviewLadder.HARD));
        assertEquals(3, ReviewLadder.daysFor(0, ReviewLadder.GOOD));
    }

    @Test
    public void goodClimbsTheLadder() {
        int step = 0;
        int[] expected = {3, 7, 16, 35};
        for (int days : expected) {
            ReviewLadder.Result r = ReviewLadder.grade(step, ReviewLadder.GOOD);
            assertEquals(days, r.days);
            assertFalse(r.learned);
            step = r.step;
        }
        ReviewLadder.Result last = ReviewLadder.grade(step, ReviewLadder.GOOD);
        assertTrue(last.learned);
        assertEquals(-1, last.days);
    }

    @Test
    public void hardRepeatsInterval_againResets() {
        ReviewLadder.Result hard = ReviewLadder.grade(2, ReviewLadder.HARD);
        assertEquals(2, hard.step);
        assertEquals(7, hard.days);
        ReviewLadder.Result again = ReviewLadder.grade(3, ReviewLadder.AGAIN);
        assertEquals(0, again.step);
        assertEquals(1, again.days);
    }

    @Test
    public void outOfRangeStepIsClamped() {
        assertEquals(1, ReviewLadder.daysFor(-4, ReviewLadder.HARD));
        assertEquals(35, ReviewLadder.daysFor(99, ReviewLadder.HARD));
    }
}
