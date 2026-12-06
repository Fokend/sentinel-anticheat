package dev.fokend.sentinel.honeypot;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Monte Carlo: hundreds of mining sessions per strategy. Measures false positives on honest miners and
 * detection rate on X-Ray users with the default settings, and dumps data for the report.
 */
class HoneypotSimulationTest {

    private static final int SESSIONS = 200;
    private static final int SEED0 = Integer.getInteger("sim.seed0", 0);
    private static final int BLOCK_BUDGET = 1500; // ~ 35-45 minutes of active mining

    record Stats(int sessions, int flagged, double avgTriggers, double avgPlaced, double avgDugToFlag,
                 double avgMinutesToFlag) {
        double flagRate() {
            return (double) flagged / sessions;
        }
    }

    @Test
    @DisplayName("Монте-Карло: честные шахтёры не флагаются, X-Ray флагается")
    void monteCarlo() throws IOException {
        HoneypotSettings settings = HoneypotSettings.defaults();
        Map<MinerSim.Strategy, Stats> results = new EnumMap<>(MinerSim.Strategy.class);
        Map<MinerSim.Strategy, MinerSim> samples = new EnumMap<>(MinerSim.Strategy.class);

        for (MinerSim.Strategy strategy : MinerSim.Strategy.values()) {
            int flagged = 0;
            long triggers = 0, placed = 0, dugToFlag = 0, ticksToFlag = 0;
            for (int seed = SEED0 + 1; seed <= SEED0 + SESSIONS; seed++) {
                MinerSim sim = new MinerSim(strategy, seed, settings);
                sim.run(BLOCK_BUDGET);
                triggers += sim.session.total(TrapState.TRIGGERED);
                placed += sim.session.placed();
                if (sim.flagged()) {
                    flagged++;
                    dugToFlag += sim.firstFlagDug;
                    ticksToFlag += sim.firstFlagTick;
                }
                if (seed == SEED0 + 3) samples.put(strategy, sim);
            }
            Stats s = new Stats(SESSIONS, flagged, (double) triggers / SESSIONS, (double) placed / SESSIONS,
                    flagged == 0 ? 0 : (double) dugToFlag / flagged,
                    flagged == 0 ? 0 : ticksToFlag / 20.0 / 60.0 / flagged);
            results.put(strategy, s);
            System.out.printf(Locale.US, "%-13s flagged %3d/%d (%5.1f%%)  triggers/session %.2f  traps/session %.1f"
                            + "  blocks-to-flag %.0f  minutes-to-flag %.1f%n",
                    strategy, s.flagged(), SESSIONS, s.flagRate() * 100, s.avgTriggers(), s.avgPlaced(),
                    s.avgDugToFlag(), s.avgMinutesToFlag());
        }

        writeReport(results, samples);

        assertTrue(results.get(MinerSim.Strategy.LEGIT_BRANCH).flagRate() <= 0.01, "ложные срабатывания branch");
        assertTrue(results.get(MinerSim.Strategy.LEGIT_RANDOM).flagRate() <= 0.01, "ложные срабатывания random");
        assertTrue(results.get(MinerSim.Strategy.XRAY_FULL).flagRate() >= 0.95, "обнаружение full X-Ray");
        // Observed 82-84% on independent seed ranges: a cave X-Ray user that first breaks into the cave and only then
        // walks up to the ore is indistinguishable from an honest caver (the trap gets REVEALED, not TRIGGERED).
        assertTrue(results.get(MinerSim.Strategy.XRAY_CAVE).flagRate() >= 0.75, "обнаружение cave X-Ray");
    }

    private static void writeReport(Map<MinerSim.Strategy, Stats> results, Map<MinerSim.Strategy, MinerSim> samples)
            throws IOException {
        Path dir = Path.of("build", "reports", "honeypot-sim");
        Files.createDirectories(dir);
        StringJoiner strategies = new StringJoiner(",\n", "{\n", "\n}");
        for (MinerSim.Strategy st : MinerSim.Strategy.values()) {
            Stats s = results.get(st);
            MinerSim sample = samples.get(st);
            StringJoiner dug = new StringJoiner(",", "[", "]");
            for (BlockPos p : sample.dug) dug.add("[" + p.x() + "," + p.y() + "," + p.z() + "]");
            StringJoiner traps = new StringJoiner(",", "[", "]");
            for (Trap t : sample.allTraps) {
                traps.add(String.format(Locale.US, "{\"p\":[%d,%d,%d],\"s\":\"%s\",\"e\":%b,\"m\":\"%s\"}",
                        t.pos().x(), t.pos().y(), t.pos().z(), t.state(), t.exposedToAir(), t.fakeMaterial()));
            }
            strategies.add(String.format(Locale.US,
                    "\"%s\":{\"sessions\":%d,\"flagged\":%d,\"avgTriggers\":%.3f,\"avgPlaced\":%.2f,"
                            + "\"avgDugToFlag\":%.1f,\"avgMinutesToFlag\":%.2f,"
                            + "\"sample\":{\"flagged\":%b,\"firstFlagDug\":%d,\"triggered\":%d,\"placed\":%d,\"dug\":%s,\"traps\":%s}}",
                    st, s.sessions(), s.flagged(), s.avgTriggers(), s.avgPlaced(), s.avgDugToFlag(), s.avgMinutesToFlag(),
                    sample.flagged(), sample.firstFlagDug, sample.session.total(TrapState.TRIGGERED),
                    sample.session.placed(), dug, traps));
        }
        Files.writeString(dir.resolve("results.json"), strategies.toString());
    }
}
