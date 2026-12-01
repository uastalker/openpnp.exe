package org.openpnp.gui.support;

import java.awt.Color;

/**
 * How much tape a {@code ReferenceStripFeeder} still has, from its feed count and max feed count.
 * Other feeders use {@link #notAStrip()} so the feeders table can leave their cell blank.
 */
public final class StripTapeFill implements Comparable<StripTapeFill> {
    private final int feedCount;
    private final int maxFeedCount;
    private final boolean strip;

    private StripTapeFill(int feedCount, int maxFeedCount, boolean strip) {
        this.feedCount = feedCount;
        this.maxFeedCount = maxFeedCount;
        this.strip = strip;
    }

    public static StripTapeFill forStrip(int feedCount, int maxFeedCount) {
        return new StripTapeFill(feedCount, maxFeedCount, true);
    }

    public static StripTapeFill notAStrip() {
        return new StripTapeFill(0, 0, false);
    }

    public boolean isStrip() {
        return strip;
    }

    /**
     * @return true when a max feed count is set, so the remaining tape is known.
     *         Zero means the feeder does not limit the tape.
     */
    public boolean isLimited() {
        return strip && maxFeedCount > 0;
    }

    public int getFeedCount() {
        return feedCount;
    }

    public int getMaxFeedCount() {
        return maxFeedCount;
    }

    public int getRemaining() {
        if (!isLimited()) {
            return 0;
        }
        int remaining = maxFeedCount - feedCount;
        if (remaining < 0) {
            return 0;
        }
        if (remaining > maxFeedCount) {
            return maxFeedCount;
        }
        return remaining;
    }

    /**
     * @return 0..100, or -1 when the tape length is not set.
     */
    public int getRemainingPercent() {
        if (!isLimited()) {
            return -1;
        }
        return (int) Math.round(100.0 * getRemaining() / maxFeedCount);
    }

    public double getRemainingFraction() {
        if (!isLimited()) {
            return 0;
        }
        return getRemaining() / (double) maxFeedCount;
    }

    public Color getColor() {
        return colorForRemainingFraction(getRemainingFraction());
    }

    /**
     * Green when the tape is full, yellow in the middle, red when it is used up.
     * Values outside 0..1 are clamped.
     */
    public static Color colorForRemainingFraction(double remainingFraction) {
        double fraction = remainingFraction;
        if (fraction < 0) {
            fraction = 0;
        }
        else if (fraction > 1) {
            fraction = 1;
        }
        return Color.getHSBColor((float) (fraction * 0.33), 0.85f, 0.92f);
    }

    @Override
    public int compareTo(StripTapeFill other) {
        return Integer.compare(sortKey(), other.sortKey());
    }

    private int sortKey() {
        if (!isLimited()) {
            return 101;
        }
        return getRemainingPercent();
    }
}
