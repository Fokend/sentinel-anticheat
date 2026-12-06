package dev.fokend.sentinel.honeypot;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class HoneypotEngineTest {

    private static final double EX = 0.5, EY = -28.38, EZ = 0.5;
    private SimWorld world;
    private HoneypotSession session;
    private HoneypotSettings settings;
    private HoneypotEngine engine;

    @BeforeEach
    void setUp() {
        world = new SimWorld();
        world.carveBox(-2, -30, -2, 2, -28, 2);
        world.carveCaves(new java.util.Random(7), 6, 30, -30);
        world.carveBox(-2, -30, -2, 2, -28, 2);
        settings = HoneypotSettings.defaults();
        engine = new HoneypotEngine(settings, new SplittableRandom(42));
        session = new HoneypotSession(UUID.randomUUID());
    }

    private Trap plantNow(long tick) {
        return engine.tryPlant(session, world, EX, EY, EZ, tick);
    }

    @Test
    @DisplayName("Ловушка ставится только в невидимый блок породы, в кольце радиусов, с подходящей рудой")
    void plantedTrapIsHiddenRockInShell() {
        long tick = 0;
        for (int i = 0; i < settings.maxActiveTraps(); i++) {
            Trap t = plantNow(tick);
            assertNotNull(t);
            tick += settings.plantIntervalTicks();
            double dist = Math.sqrt(t.pos().distanceSqToCenter(EX, EY, EZ));
            assertTrue(dist >= settings.minRadius() && dist <= settings.maxRadius(), "dist=" + dist);
            assertNotNull(world.hostKind(t.pos()));
            assertFalse(LineOfSight.isVisible(world, EX, EY, EZ, t.pos(), 40));
            assertTrue(t.fakeMaterial().startsWith("DEEPSLATE_"), t.fakeMaterial());
        }
        assertEquals(settings.maxActiveTraps(), session.activeTraps().size());
        assertNull(plantNow(tick + 10_000), "не больше maxActiveTraps одновременно");
    }

    @Test
    @DisplayName("Соблюдается интервал и минимальная дистанция между ловушками")
    void intervalAndSpacing() {
        assertNotNull(plantNow(0));
        assertNull(plantNow(settings.plantIntervalTicks() - 1));
        assertNotNull(plantNow(settings.plantIntervalTicks()));
        List<Trap> traps = session.activeTraps();
        double d2 = traps.get(0).pos().manhattan(traps.get(1).pos());
        assertTrue(Math.sqrt(Math.pow(traps.get(0).pos().x() - traps.get(1).pos().x(), 2)
                + Math.pow(traps.get(0).pos().y() - traps.get(1).pos().y(), 2)
                + Math.pow(traps.get(0).pos().z() - traps.get(1).pos().z(), 2)) >= settings.minSpacing(), "d=" + d2);
    }

    @Test
    @DisplayName("Копнул вплотную к ловушке, которую не мог видеть -> TRIGGERED")
    void digNextToHiddenTrapTriggers() {
        Trap t = plantNow(0);
        BlockPos neighbour = t.pos().offset(1, 0, 0);
        List<HoneypotEngine.Resolution> r = engine.onBlockBreak(session, world, EX, EY, EZ, neighbour, 5);
        assertEquals(1, r.size());
        assertEquals(TrapState.TRIGGERED, r.getFirst().state());
        assertTrue(session.activeTraps().isEmpty());
    }

    @Test
    @DisplayName("Ломание блока далеко от ловушки ничего не делает")
    void farBreakIgnored() {
        Trap t = plantNow(0);
        assertTrue(engine.onBlockBreak(session, world, EX, EY, EZ, t.pos().offset(2, 0, 0), 5).isEmpty());
        assertEquals(1, session.activeTraps().size());
    }

    @Test
    @DisplayName("Если ловушка стала видна честно — REVEALED, а не срабатывание")
    void visibleTrapIsRevealedNotTriggered() {
        Trap t = plantNow(0);
        // Dig a straight open corridor from the room to the trap (honest player walked there).
        BlockPos p = t.pos();
        world.carveBox(Math.min(0, p.x()), -30, 0, Math.max(0, p.x()), -28, 0);
        world.carveBox(p.x(), Math.min(-30, p.y() + 1), Math.min(0, p.z()), p.x(), Math.max(-28, p.y() + 1), Math.max(0, p.z()));
        world.setStone(p.x(), p.y(), p.z());
        double ex = p.x() + 0.5, ey = p.y() + 1 + 1.62, ez = p.z() + 0.5; // standing right on top of it
        world.setAir(p.x(), p.y() + 1, p.z());
        world.setAir(p.x(), p.y() + 2, p.z());
        List<HoneypotEngine.Resolution> r = engine.sweep(session, world, ex, ey, ez, 20);
        assertEquals(1, r.size());
        assertEquals(TrapState.REVEALED, r.getFirst().state());
    }

    @Test
    @DisplayName("Истечение по времени и уход далеко -> EXPIRED; изменённый мир -> INVALIDATED")
    void expiryAndInvalidation() {
        Trap a = plantNow(0);
        Trap b = plantNow(settings.plantIntervalTicks());
        world.setAir(b.pos().x(), b.pos().y(), b.pos().z()); // someone blew it up
        List<HoneypotEngine.Resolution> r = engine.sweep(session, world, EX, EY, EZ, settings.lifetimeTicks() + 1);
        assertEquals(TrapState.EXPIRED, r.stream().filter(x -> x.trap() == a).findFirst().orElseThrow().state());
        assertEquals(TrapState.INVALIDATED, r.stream().filter(x -> x.trap() == b).findFirst().orElseThrow().state());
        assertEquals(1, session.windowSize(), "INVALIDATED не попадает в статистику");
    }

    @Test
    @DisplayName("Вердикт: нужно >= minTriggers и доля >= minHitRatio")
    void verdictThresholds() {
        long tick = 0;
        for (int i = 0; i < settings.minTriggers(); i++) {
            assertFalse(session.isSuspicious(settings));
            Trap t = plantNow(tick);
            tick += settings.plantIntervalTicks();
            engine.onBlockBreak(session, world, EX, EY, EZ, t.pos().offset(0, 1, 0), tick);
        }
        assertTrue(session.isSuspicious(settings));
        // Dilute with many ignored (expired) traps: ratio falls below threshold.
        for (int i = 0; i < 17; i++) {
            plantNow(tick);
            tick += settings.lifetimeTicks() + 1;
            engine.sweep(session, world, EX, EY, EZ, tick);
        }
        assertEquals(20, session.windowSize());
        assertEquals(3, session.windowTriggers());
        assertFalse(session.isSuspicious(settings), "3/20 = 15% < 25%");
    }
}
