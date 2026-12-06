package dev.fokend.sentinel.honeypot;

/**
 * One fake ore shown to exactly one player.
 */
public final class Trap {

    private final BlockPos pos;
    private final String fakeMaterial;
    private final boolean exposedToAir;
    private final long createdTick;
    private TrapState state = TrapState.ACTIVE;
    private long resolvedTick = -1L;

    public Trap(BlockPos pos, String fakeMaterial, boolean exposedToAir, long createdTick) {
        this.pos = pos;
        this.fakeMaterial = fakeMaterial;
        this.exposedToAir = exposedToAir;
        this.createdTick = createdTick;
    }

    public BlockPos pos() {
        return pos;
    }

    /** Bukkit material name of the fake block, e.g. {@code DEEPSLATE_DIAMOND_ORE}. */
    public String fakeMaterial() {
        return fakeMaterial;
    }

    /** Whether the fake ore touches a cave (bait for "cave X-Ray" filters that only show air-adjacent ores). */
    public boolean exposedToAir() {
        return exposedToAir;
    }

    public long createdTick() {
        return createdTick;
    }

    public TrapState state() {
        return state;
    }

    public long resolvedTick() {
        return resolvedTick;
    }

    void resolve(TrapState newState, long tick) {
        if (state != TrapState.ACTIVE) {
            throw new IllegalStateException("Trap " + pos + " already resolved as " + state);
        }
        this.state = newState;
        this.resolvedTick = tick;
    }

    @Override
    public String toString() {
        return fakeMaterial + "@" + pos.x() + "," + pos.y() + "," + pos.z() + "[" + state + "]";
    }
}
