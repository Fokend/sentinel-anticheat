package dev.fokend.sentinel.honeypot;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LineOfSightTest {

    private SimWorld world;
    // Player stands in a 5x3x5 room x,z in [-2,2], y in [-30,-28]; eye at y = -30 + 1.62.
    private static final double EX = 0.5, EY = -28.38, EZ = 0.5;

    @BeforeEach
    void setUp() {
        world = new SimWorld();
        world.carveBox(-2, -30, -2, 2, -28, 2);
    }

    @Test
    @DisplayName("Блок стены комнаты, обращённый к игроку, виден")
    void wallOfRoomIsVisible() {
        assertTrue(LineOfSight.isVisible(world, EX, EY, EZ, new BlockPos(3, -29, 0), 40));
    }

    @Test
    @DisplayName("Блок, полностью закрытый породой, не виден никогда")
    void enclosedBlockIsNeverVisible() {
        BlockPos deep = new BlockPos(6, -29, 0);
        assertFalse(LineOfSight.isExposed(world, deep));
        assertFalse(LineOfSight.isVisible(world, EX, EY, EZ, deep, 40));
    }

    @Test
    @DisplayName("Руда у пещеры за стеной не видна (цель пещерного X-Ray)")
    void caveOreBehindWallIsHidden() {
        world.carveBox(8, -30, -1, 10, -28, 1); // separate cave, 5 blocks of rock in between
        BlockPos caveWall = new BlockPos(11, -29, 0);
        assertTrue(LineOfSight.isExposed(world, caveWall));
        assertFalse(LineOfSight.isVisible(world, EX, EY, EZ, caveWall, 40));
    }

    @Test
    @DisplayName("Стоит прорыть тоннель в пещеру — та же руда становится видимой")
    void caveOreBecomesVisibleOnceConnected() {
        world.carveBox(8, -30, -1, 10, -28, 1);
        world.carveBox(3, -30, 0, 7, -29, 0); // 1x2 tunnel room -> cave
        assertTrue(LineOfSight.isVisible(world, EX, EY, EZ, new BlockPos(11, -29, 0), 40));
    }

    @Test
    @DisplayName("Открытая грань за сплошной стеной не видна")
    void exposedFaceBehindWallIsNotVisible() {
        // A second room behind the solid wall x=3..4: block (7,-29,0) has an exposed face turned
        // towards the player, but every ray to it is blocked by that wall.
        world.carveBox(5, -30, -1, 6, -28, 1);
        assertFalse(LineOfSight.isVisible(world, EX, EY, EZ, new BlockPos(7, -29, 0), 40));
    }

    @Test
    @DisplayName("Дальше лимита дистанции — не видно")
    void beyondRange() {
        world.carveBox(3, -29, 0, 60, -29, 0);
        assertFalse(LineOfSight.isVisible(world, EX, EY, EZ, new BlockPos(61, -29, 0), 40));
        assertTrue(LineOfSight.isVisible(world, EX, EY, EZ, new BlockPos(30, -30, 0), 40));
    }
}
