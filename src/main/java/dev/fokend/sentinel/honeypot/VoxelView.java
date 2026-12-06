package dev.fokend.sentinel.honeypot;

/**
 * Read-only view of the server-side (real) world as seen by the honeypot core.
 */
public interface VoxelView {

    /** True if the block fully blocks the view (stone, ore, dirt...). Unknown/unloaded blocks must return true. */
    boolean isOccluding(int x, int y, int z);

    /** Host rock kind at the position, or {@code null} if a fake ore must not be placed there. */
    HostKind hostKind(int x, int y, int z);

    default boolean isOccluding(BlockPos pos) {
        return isOccluding(pos.x(), pos.y(), pos.z());
    }

    default HostKind hostKind(BlockPos pos) {
        return hostKind(pos.x(), pos.y(), pos.z());
    }
}
