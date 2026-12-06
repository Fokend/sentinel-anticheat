package dev.fokend.sentinel.honeypot;

import org.bukkit.Material;
import org.bukkit.World;

/**
 * {@link VoxelView} over the real server world. Never loads chunks: unloaded blocks count as solid rock
 * that cannot host a trap.
 */
public final class BukkitVoxelView implements VoxelView {

    private final World world;
    private final int minY;
    private final int maxY;

    public BukkitVoxelView(World world) {
        this.world = world;
        this.minY = world.getMinHeight();
        this.maxY = world.getMaxHeight();
    }

    private Material typeAt(int x, int y, int z) {
        if (y < minY || y >= maxY || !world.isChunkLoaded(x >> 4, z >> 4)) {
            return null;
        }
        return world.getType(x, y, z);
    }

    @Override
    public boolean isOccluding(int x, int y, int z) {
        Material type = typeAt(x, y, z);
        return type == null || type.isOccluding();
    }

    @Override
    public HostKind hostKind(int x, int y, int z) {
        Material type = typeAt(x, y, z);
        if (type == null) {
            return null;
        }
        return switch (type) {
            case STONE, GRANITE, DIORITE, ANDESITE, TUFF -> HostKind.STONE;
            case DEEPSLATE -> HostKind.DEEPSLATE;
            case NETHERRACK -> HostKind.NETHERRACK;
            default -> null;
        };
    }
}
