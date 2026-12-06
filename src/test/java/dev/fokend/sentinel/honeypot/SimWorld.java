package dev.fokend.sentinel.honeypot;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/** Synthetic underground: solid stone (deepslate below y=0) with air where carved. */
final class SimWorld implements VoxelView {

    static final int MIN_Y = -64;
    static final int MAX_Y = 40;

    private final Set<Long> air = new HashSet<>();

    static long key(int x, int y, int z) {
        return (((long) x + 0x1FFFFFF) << 38) | (((long) z + 0x1FFFFFF) << 12) | ((y - MIN_Y) & 0xFFF);
    }

    boolean isAir(int x, int y, int z) {
        return air.contains(key(x, y, z));
    }

    void setAir(int x, int y, int z) {
        air.add(key(x, y, z));
    }

    void setStone(int x, int y, int z) {
        air.remove(key(x, y, z));
    }

    void carveBox(int x0, int y0, int z0, int x1, int y1, int z1) {
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++)
                    setAir(x, y, z);
    }

    /** Random "worm" caves around the origin, roughly like vanilla cheese/spaghetti caves. */
    void carveCaves(Random rnd, int count, int spread, int centerY) {
        for (int c = 0; c < count; c++) {
            double x = rnd.nextInt(spread * 2) - spread;
            double y = centerY + rnd.nextInt(16) - 8;
            double z = rnd.nextInt(spread * 2) - spread;
            double yaw = rnd.nextDouble() * Math.PI * 2;
            double pitch = 0;
            int length = 30 + rnd.nextInt(50);
            for (int i = 0; i < length; i++) {
                double radius = 1.0 + rnd.nextDouble() * 1.5;
                int r = (int) Math.ceil(radius);
                for (int dx = -r; dx <= r; dx++)
                    for (int dy = -r; dy <= r; dy++)
                        for (int dz = -r; dz <= r; dz++)
                            if (dx * dx + dy * dy + dz * dz <= radius * radius)
                                setAir((int) Math.floor(x) + dx, (int) Math.floor(y) + dy, (int) Math.floor(z) + dz);
                yaw += (rnd.nextDouble() - 0.5) * 0.6;
                pitch = Math.max(-0.4, Math.min(0.4, pitch + (rnd.nextDouble() - 0.5) * 0.3));
                x += Math.cos(yaw) * Math.cos(pitch);
                y += Math.sin(pitch);
                z += Math.sin(yaw) * Math.cos(pitch);
            }
        }
    }

    @Override
    public boolean isOccluding(int x, int y, int z) {
        if (y < MIN_Y || y >= MAX_Y) return true;
        return !isAir(x, y, z);
    }

    @Override
    public HostKind hostKind(int x, int y, int z) {
        if (y < MIN_Y || y >= MAX_Y || isAir(x, y, z)) return null;
        return y < 0 ? HostKind.DEEPSLATE : HostKind.STONE;
    }
}
