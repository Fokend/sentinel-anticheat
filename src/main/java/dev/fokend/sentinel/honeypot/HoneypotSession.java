package dev.fokend.sentinel.honeypot;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Honeypot state of one player in one world. Not thread-safe: used from the main server thread only.
 */
public final class HoneypotSession {

    private final UUID worldId;
    private final List<Trap> active = new ArrayList<>();
    private final Deque<TrapState> recentOutcomes = new ArrayDeque<>();
    private final Map<TrapState, Integer> totals = new EnumMap<>(TrapState.class);
    private long lastPlantTick = Long.MIN_VALUE / 2;
    private int placed;

    public HoneypotSession(UUID worldId) {
        this.worldId = worldId;
    }

    public UUID worldId() {
        return worldId;
    }

    public List<Trap> activeTraps() {
        return Collections.unmodifiableList(active);
    }

    public int placed() {
        return placed;
    }

    public int total(TrapState state) {
        return totals.getOrDefault(state, 0);
    }

    public long lastPlantTick() {
        return lastPlantTick;
    }

    void addTrap(Trap trap) {
        active.add(trap);
        placed++;
        lastPlantTick = trap.createdTick();
    }

    void resolve(Trap trap, TrapState state, long tick, int window) {
        trap.resolve(state, tick);
        active.remove(trap);
        totals.merge(state, 1, Integer::sum);
        if (state == TrapState.INVALIDATED) {
            return; // world changed under the trap, says nothing about the player
        }
        recentOutcomes.addLast(state);
        while (recentOutcomes.size() > window) {
            recentOutcomes.removeFirst();
        }
    }

    /** Triggered traps among the last {@code window} resolved ones. */
    public int windowTriggers() {
        int n = 0;
        for (TrapState s : recentOutcomes) {
            if (s == TrapState.TRIGGERED) n++;
        }
        return n;
    }

    public int windowSize() {
        return recentOutcomes.size();
    }

    public double windowHitRatio() {
        return recentOutcomes.isEmpty() ? 0.0 : (double) windowTriggers() / recentOutcomes.size();
    }

    public boolean isSuspicious(HoneypotSettings settings) {
        return windowTriggers() >= settings.minTriggers() && windowHitRatio() >= settings.minHitRatio();
    }
}
