package dev.fokend.sentinel.honeypot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Discrete simulation of one mining session against the honeypot engine.
 * The miner tunnels 1x2, digging costs 8 ticks per block, moving 5 ticks per block, engine maintenance every 20 ticks
 * (like the 1 Hz task in {@link HoneypotService}).
 */
final class MinerSim {

    enum Strategy {
        /** Honest: classic branch mining (main tunnel + side branches every 3 blocks). */
        LEGIT_BRANCH,
        /** Honest: wanders, follows random directions, walks through caves. */
        LEGIT_RANDOM,
        /** Cheater with full X-Ray: tunnels straight to the nearest ore it sees in its client. */
        XRAY_FULL,
        /** Cheater with "cave X-Ray": only sees ores that touch air (filters out obfuscation fakes). */
        XRAY_CAVE
    }

    record Event(long tick, BlockPos pos, TrapState state, boolean exposed, boolean flagged) {
    }

    final SimWorld world;
    final HoneypotEngine engine;
    final HoneypotSession session = new HoneypotSession(UUID.randomUUID());
    final Strategy strategy;
    final Random rnd;
    final List<BlockPos> dug = new ArrayList<>();
    final List<Trap> allTraps = new ArrayList<>();
    final List<Event> events = new ArrayList<>();
    int x, y, z;
    long tick;
    long nextMaintenance;
    long firstFlagTick = -1;
    int firstFlagDug = -1;

    MinerSim(Strategy strategy, long seed, HoneypotSettings settings) {
        this.strategy = strategy;
        this.rnd = new Random(seed);
        this.world = new SimWorld();
        this.world.carveCaves(new Random(seed * 31 + 7), 40, 90, -30);
        this.engine = new HoneypotEngine(settings, new SplittableRandom(seed));
        this.x = 0;
        this.y = -30;
        this.z = 0;
        world.carveBox(-1, -30, -1, 1, -29, 1);
    }

    double ex() { return x + 0.5; }
    double ey() { return y + 1.62; }
    double ez() { return z + 0.5; }

    boolean flagged() { return firstFlagTick >= 0; }

    void run(int blockBudget) {
        maintain();
        while (dug.size() < blockBudget) {
            switch (strategy) {
                case LEGIT_BRANCH -> branchStep();
                case LEGIT_RANDOM -> randomStep();
                case XRAY_FULL -> xrayStep(false);
                case XRAY_CAVE -> xrayStep(true);
            }
        }
    }

    // ---- primitives ----

    private void breakBlock(int bx, int by, int bz) {
        if (by < SimWorld.MIN_Y + 1 || by >= SimWorld.MAX_Y - 1 || world.isAir(bx, by, bz)) return;
        record(engine.onBlockBreak(session, world, ex(), ey(), ez(), new BlockPos(bx, by, bz), tick));
        world.setAir(bx, by, bz);
        dug.add(new BlockPos(bx, by, bz));
        tick += 8;
        maintain();
    }

    /** Move one block in a direction, digging the 1x2 space first. */
    void step(int dx, int dy, int dz) {
        if (dy > 0) {
            breakBlock(x, y + 2, z);
        } else if (dy < 0) {
            breakBlock(x, y - 1, z);
        } else {
            breakBlock(x + dx, y, z + dz);
            breakBlock(x + dx, y + 1, z + dz);
        }
        x += dx;
        y += dy;
        z += dz;
        tick += 5;
        maintain();
    }

    private void maintain() {
        while (tick >= nextMaintenance) {
            record(engine.sweep(session, world, ex(), ey(), ez(), nextMaintenance));
            Trap t = engine.tryPlant(session, world, ex(), ey(), ez(), nextMaintenance);
            if (t != null) allTraps.add(t);
            nextMaintenance += 20;
        }
    }

    private void record(List<HoneypotEngine.Resolution> resolutions) {
        for (HoneypotEngine.Resolution r : resolutions) {
            boolean flagNow = r.state() == TrapState.TRIGGERED && r.suspicious();
            events.add(new Event(tick, r.trap().pos(), r.state(), r.trap().exposedToAir(), flagNow));
            if (flagNow && firstFlagTick < 0) {
                firstFlagTick = tick;
                firstFlagDug = dug.size();
            }
        }
    }

    // ---- honest strategies ----

    private int branchPhase;
    private int branchDir = 1;

    private void branchStep() {
        // Main tunnel along +X; every 3 blocks a side branch of 12 blocks, then walk back.
        step(1, 0, 0);
        if (++branchPhase % 3 == 0) {
            for (int i = 0; i < 12; i++) step(0, 0, branchDir);
            for (int i = 0; i < 12; i++) step(0, 0, -branchDir);
            branchDir = -branchDir;
        }
    }

    private int runLeft;
    private int[] runDir = {1, 0, 0};

    private void randomStep() {
        if (runLeft <= 0) {
            int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}};
            runDir = dirs[rnd.nextInt(rnd.nextInt(10) == 0 ? 6 : 4)];
            runLeft = runDir[1] != 0 ? 1 + rnd.nextInt(3) : 4 + rnd.nextInt(14);
            if (y < -55 && runDir[1] < 0 || y > 20 && runDir[1] > 0) runDir = new int[]{1, 0, 0};
        }
        runLeft--;
        step(runDir[0], runDir[1], runDir[2]);
    }

    // ---- cheaters ----

    private void xrayStep(boolean caveOnly) {
        // What the hacked client "sees": every fake ore currently in its world (they exist only client-side).
        Trap target = session.activeTraps().stream()
                .filter(t -> !caveOnly || t.exposedToAir())
                .min(Comparator.comparingDouble(t -> t.pos().distanceSqToCenter(ex(), ey(), ez())))
                .orElse(null);
        if (target == null) {
            branchStep(); // nothing interesting on screen: mine normally
            return;
        }
        BlockPos p = target.pos();
        int dx = p.x() - x, dy = p.y() - y, dz = p.z() - z;
        // Goal: stand so that the ore is at feet or head level right next to us.
        if (dy > 1) { step(0, 1, 0); return; }
        if (dy < 0) { step(0, -1, 0); return; }
        if (Math.abs(dx) >= Math.abs(dz) && dx != 0) {
            step(Integer.signum(dx), 0, 0);
        } else if (dz != 0) {
            step(0, 0, Integer.signum(dz));
        } else {
            breakBlock(p.x(), p.y(), p.z()); // standing inside the column: mine the ore itself
        }
    }
}
