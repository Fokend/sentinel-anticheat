package dev.fokend.sentinel.honeypot;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Platform independent X-Ray honeypot logic.
 *
 * <p>Idea: show a player fake ores that exist only in <em>their</em> client and that they cannot see. An honest
 * player cannot know about them, so tunnelling right up to them again and again means the client reveals hidden
 * blocks (X-Ray / Block ESP / cave finder). Traps that become visible legitimately are reverted to the real
 * block, so honest players never see (or mine) a fake ore.</p>
 */
public final class HoneypotEngine {

    private static final int MAX_PLANT_ATTEMPTS = 96;

    private final HoneypotSettings settings;
    private final RandomGenerator random;

    public HoneypotEngine(HoneypotSettings settings, RandomGenerator random) {
        this.settings = settings;
        this.random = random;
    }

    public HoneypotSettings settings() {
        return settings;
    }

    /** Result of an event that resolved a trap; the caller must send the real block back to the client. */
    public record Resolution(Trap trap, TrapState state, boolean suspicious) {
    }

    /**
     * Plants at most one new trap if the player is due for one.
     *
     * @return the new trap (caller sends the fake block to the client) or {@code null}
     */
    public Trap tryPlant(HoneypotSession session, VoxelView view, double eyeX, double eyeY, double eyeZ, long tick) {
        if (session.activeTraps().size() >= settings.maxActiveTraps()) return null;
        if (tick - session.lastPlantTick() < settings.plantIntervalTicks()) return null;

        boolean wantExposed = random.nextDouble() < settings.exposedRatio();
        BlockPos fallback = null;
        boolean fallbackExposed = false;
        for (int attempt = 0; attempt < MAX_PLANT_ATTEMPTS; attempt++) {
            BlockPos candidate = randomPointInShell(eyeX, eyeY, eyeZ);
            if (!isPlantable(session, view, candidate, eyeX, eyeY, eyeZ)) continue;
            boolean exposed = LineOfSight.isExposed(view, candidate);
            if (exposed == wantExposed) {
                return plant(session, view, candidate, exposed, tick);
            }
            if (fallback == null) {
                fallback = candidate;
                fallbackExposed = exposed;
            }
        }
        return fallback == null ? null : plant(session, view, fallback, fallbackExposed, tick);
    }

    /**
     * Periodic maintenance: reveals traps that became visible, expires old/far ones, drops invalid ones.
     */
    public List<Resolution> sweep(HoneypotSession session, VoxelView view, double eyeX, double eyeY, double eyeZ, long tick) {
        List<Resolution> out = new ArrayList<>();
        double maxTrackSq = settings.maxTrackDistance() * settings.maxTrackDistance();
        for (Trap trap : List.copyOf(session.activeTraps())) {
            TrapState next = null;
            if (view.hostKind(trap.pos()) == null) {
                next = TrapState.INVALIDATED;
            } else if (LineOfSight.isVisible(view, eyeX, eyeY, eyeZ, trap.pos(), settings.maxTrackDistance())) {
                next = TrapState.REVEALED;
            } else if (tick - trap.createdTick() >= settings.lifetimeTicks()
                    || trap.pos().distanceSqToCenter(eyeX, eyeY, eyeZ) > maxTrackSq) {
                next = TrapState.EXPIRED;
            }
            if (next != null) {
                session.resolve(trap, next, tick, settings.window());
                out.add(new Resolution(trap, next, session.isSuspicious(settings)));
            }
        }
        return out;
    }

    /**
     * Must be called <b>before</b> the block is removed from the world (Bukkit {@code BlockBreakEvent}).
     * Breaking the trap itself or one of its six neighbours while the trap was not visible triggers it.
     */
    public List<Resolution> onBlockBreak(HoneypotSession session, VoxelView view, double eyeX, double eyeY, double eyeZ,
                                         BlockPos broken, long tick) {
        List<Resolution> out = new ArrayList<>();
        for (Trap trap : List.copyOf(session.activeTraps())) {
            if (trap.pos().manhattan(broken) > 1) continue;
            boolean couldSee = LineOfSight.isVisible(view, eyeX, eyeY, eyeZ, trap.pos(), settings.maxTrackDistance());
            TrapState next = couldSee ? TrapState.REVEALED : TrapState.TRIGGERED;
            session.resolve(trap, next, tick, settings.window());
            out.add(new Resolution(trap, next, session.isSuspicious(settings)));
        }
        return out;
    }

    private Trap plant(HoneypotSession session, VoxelView view, BlockPos pos, boolean exposed, long tick) {
        Trap trap = new Trap(pos, pickFakeOre(view.hostKind(pos), pos.y()), exposed, tick);
        session.addTrap(trap);
        return trap;
    }

    private boolean isPlantable(HoneypotSession session, VoxelView view, BlockPos pos,
                                double eyeX, double eyeY, double eyeZ) {
        if (view.hostKind(pos) == null) return false;
        // Keep traps off the player's own digging level. A 1x2 tunnel at feet level y touches blocks y-1..y+2,
        // so an honest miner who keeps digging on his level can never brush against a trap by accident.
        // An X-Ray user has to change height to reach the ore, which is exactly what we want to observe.
        // One extra level on top covers sneaking (lower eye height).
        int feetY = (int) Math.floor(eyeY - 1.62);
        if (pos.y() >= feetY - 1 && pos.y() <= feetY + 3) return false;
        // Vertical flattening of the sample can pull points inside the inner radius: enforce the shell exactly.
        double distSq = pos.distanceSqToCenter(eyeX, eyeY, eyeZ);
        if (distSq < settings.minRadius() * settings.minRadius() || distSq > settings.maxRadius() * settings.maxRadius()) {
            return false;
        }
        double spacingSq = settings.minSpacing() * settings.minSpacing();
        for (Trap other : session.activeTraps()) {
            double dx = other.pos().x() - pos.x();
            double dy = other.pos().y() - pos.y();
            double dz = other.pos().z() - pos.z();
            if (dx * dx + dy * dy + dz * dz < spacingSq) return false;
        }
        // Never show a fake ore the player can see right now: that would be visible bait and could be mined.
        return !LineOfSight.isVisible(view, eyeX, eyeY, eyeZ, pos, settings.maxTrackDistance());
    }

    private BlockPos randomPointInShell(double eyeX, double eyeY, double eyeZ) {
        // Uniform direction on the sphere.
        double u = random.nextDouble() * 2.0 - 1.0;
        double phi = random.nextDouble() * Math.PI * 2.0;
        double r = Math.sqrt(1.0 - u * u);
        double min = settings.minRadius();
        double max = settings.maxRadius();
        double dist = min + random.nextDouble() * (max - min);
        // Flatten vertically: miners tunnel horizontally, ores far above/below are useless bait.
        return BlockPos.ofDouble(
                eyeX + r * Math.cos(phi) * dist,
                eyeY + u * dist * 0.35,
                eyeZ + r * Math.sin(phi) * dist);
    }

    private String pickFakeOre(HostKind host, int y) {
        double roll = random.nextDouble();
        return switch (host) {
            case DEEPSLATE -> roll < 0.7 ? "DEEPSLATE_DIAMOND_ORE" : "DEEPSLATE_GOLD_ORE";
            case NETHERRACK -> y < 30 && roll < 0.6 ? "ANCIENT_DEBRIS" : "NETHER_GOLD_ORE";
            case STONE -> y < 16 && roll < 0.6 ? "DIAMOND_ORE" : (roll < 0.8 ? "GOLD_ORE" : "IRON_ORE");
        };
    }
}
