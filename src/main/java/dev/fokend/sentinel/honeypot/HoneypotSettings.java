package dev.fokend.sentinel.honeypot;

/**
 * Tunables of the X-Ray honeypot.
 *
 * @param maxActiveTraps     how many fake ores one player may have at the same time
 * @param plantIntervalTicks minimum delay between two planted traps for one player
 * @param minRadius          traps are never planted closer than this to the eye (blocks)
 * @param maxRadius          ...nor farther than this (must stay inside the client's loaded chunks)
 * @param minSpacing         minimum distance between two active traps of one player
 * @param exposedRatio       share of traps that touch a cave (bait for "cave X-Ray"); the rest are fully enclosed
 * @param lifetimeTicks      an untouched trap is reverted after this many ticks
 * @param maxTrackDistance   a trap is dropped once the player is farther than this from it
 * @param maxY               traps are only used while the player's eye is below this height (overworld)
 * @param window             verdict is computed over the last N resolved traps
 * @param minTriggers        at least this many triggered traps inside the window before flagging
 * @param minHitRatio        ...and triggered / resolved inside the window must reach this ratio
 */
public record HoneypotSettings(
        int maxActiveTraps,
        int plantIntervalTicks,
        double minRadius,
        double maxRadius,
        double minSpacing,
        double exposedRatio,
        int lifetimeTicks,
        double maxTrackDistance,
        int maxY,
        int window,
        int minTriggers,
        double minHitRatio
) {

    public static HoneypotSettings defaults() {
        return new HoneypotSettings(
                6,          // maxActiveTraps
                100,        // plantIntervalTicks (5 s)
                8.0,        // minRadius
                24.0,       // maxRadius
                6.0,        // minSpacing
                0.5,        // exposedRatio
                20 * 180,   // lifetimeTicks (3 min)
                40.0,       // maxTrackDistance
                40,         // maxY
                20,         // window
                3,          // minTriggers
                0.25        // minHitRatio
        );
    }

    public HoneypotSettings {
        if (minRadius <= 0 || maxRadius <= minRadius) {
            throw new IllegalArgumentException("Need 0 < minRadius < maxRadius");
        }
        if (exposedRatio < 0 || exposedRatio > 1 || minHitRatio < 0 || minHitRatio > 1) {
            throw new IllegalArgumentException("Ratios must be in [0, 1]");
        }
        if (maxActiveTraps < 1 || window < 1 || minTriggers < 1) {
            throw new IllegalArgumentException("Counts must be positive");
        }
    }
}
