package dev.fokend.sentinel.honeypot;

/**
 * Immutable integer block coordinate. Independent from Bukkit so the honeypot core can be unit-tested.
 */
public record BlockPos(int x, int y, int z) {

    public static BlockPos ofDouble(double x, double y, double z) {
        return new BlockPos((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
    }

    public BlockPos offset(int dx, int dy, int dz) {
        return new BlockPos(x + dx, y + dy, z + dz);
    }

    public int manhattan(BlockPos other) {
        return Math.abs(x - other.x) + Math.abs(y - other.y) + Math.abs(z - other.z);
    }

    /** Squared distance from a point to the centre of this block. */
    public double distanceSqToCenter(double px, double py, double pz) {
        double dx = x + 0.5 - px;
        double dy = y + 0.5 - py;
        double dz = z + 0.5 - pz;
        return dx * dx + dy * dy + dz * dz;
    }
}
