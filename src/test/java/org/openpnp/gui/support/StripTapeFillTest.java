package org.openpnp.gui.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;

import org.junit.jupiter.api.Test;

public class StripTapeFillTest {
    @Test
    public void remainingIsMaxMinusFeeds() {
        StripTapeFill fill = StripTapeFill.forStrip(30, 100);
        assertTrue(fill.isStrip());
        assertTrue(fill.isLimited());
        assertEquals(70, fill.getRemaining());
        assertEquals(70, fill.getRemainingPercent());
        assertEquals(0.7, fill.getRemainingFraction(), 0.0001);
    }

    @Test
    public void fullTapeIsAllRemaining() {
        StripTapeFill fill = StripTapeFill.forStrip(0, 50);
        assertEquals(50, fill.getRemaining());
        assertEquals(100, fill.getRemainingPercent());
        assertEquals(1.0, fill.getRemainingFraction(), 0.0001);
    }

    @Test
    public void finishedTapeStaysAtZero() {
        StripTapeFill exact = StripTapeFill.forStrip(40, 40);
        StripTapeFill over = StripTapeFill.forStrip(45, 40);
        assertEquals(0, exact.getRemaining());
        assertEquals(0, exact.getRemainingPercent());
        assertEquals(0, over.getRemaining());
        assertEquals(0.0, over.getRemainingFraction(), 0.0001);
    }

    @Test
    public void partialPartRoundsThePercent() {
        StripTapeFill fill = StripTapeFill.forStrip(1, 3);
        assertEquals(2, fill.getRemaining());
        assertEquals(67, fill.getRemainingPercent());
    }

    @Test
    public void zeroMaxIsNotALevel() {
        StripTapeFill fill = StripTapeFill.forStrip(10, 0);
        assertTrue(fill.isStrip());
        assertFalse(fill.isLimited());
        assertEquals(-1, fill.getRemainingPercent());
        assertEquals(0.0, fill.getRemainingFraction(), 0.0001);
    }

    @Test
    public void otherFeedersAreBlank() {
        StripTapeFill fill = StripTapeFill.notAStrip();
        assertFalse(fill.isStrip());
        assertFalse(fill.isLimited());
        assertEquals(-1, fill.getRemainingPercent());
    }

    @Test
    public void colorMovesFromGreenToRed() {
        Color full = StripTapeFill.colorForRemainingFraction(1);
        Color middle = StripTapeFill.colorForRemainingFraction(0.5);
        Color empty = StripTapeFill.colorForRemainingFraction(0);
        assertTrue(full.getGreen() > full.getRed());
        assertTrue(empty.getRed() > empty.getGreen());
        assertTrue(middle.getRed() > full.getRed());
        assertTrue(middle.getGreen() > empty.getGreen());
        assertEquals(full, StripTapeFill.colorForRemainingFraction(2));
        assertEquals(empty, StripTapeFill.colorForRemainingFraction(-0.2));
    }

    @Test
    public void emptiestSortsFirst() {
        StripTapeFill empty = StripTapeFill.forStrip(10, 10);
        StripTapeFill half = StripTapeFill.forStrip(5, 10);
        StripTapeFill unlimited = StripTapeFill.forStrip(3, 0);
        StripTapeFill other = StripTapeFill.notAStrip();
        assertTrue(empty.compareTo(half) < 0);
        assertTrue(half.compareTo(unlimited) < 0);
        assertEquals(0, unlimited.compareTo(other));
    }
}
