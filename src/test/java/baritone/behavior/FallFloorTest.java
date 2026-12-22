package baritone.behavior;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;

// what one put back is taken to mean: that block and what it's joined to, not every block of its kind
public class FallFloorTest {

    private final Map<Long, Block> world = new HashMap<>();
    private final FallFloor.Blocks blocks = (x, y, z) -> world.getOrDefault(BlockPos.asLong(x, y, z), Blocks.AIR);

    @BeforeClass
    public static void registries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Before
    @After
    public void forget() {
        FallFloor.forget();
    }

    private long put(Block b, int x, int y, int z) {
        world.put(BlockPos.asLong(x, y, z), b);
        return BlockPos.asLong(x, y, z);
    }

    @Test
    public void aTreeBesideTheCourseIsNotTheLogInIt() {
        // CubeCraft's River: the logs of a tree put you back, a log of the course a block lower and four over doesn't
        for (int y = 88; y <= 93; y++) {
            put(Blocks.OAK_LOG, 10, y, 10);
        }
        put(Blocks.OAK_LOG, 14, 92, 10);
        assertTrue(FallFloor.learn(blocks, BlockPos.asLong(10, 93, 10), 94));
        assertTrue(FallFloor.deadly(Blocks.OAK_LOG, 10, 94, 10));
        assertTrue(FallFloor.deadly(Blocks.OAK_LOG, 10, 91, 10));
        assertFalse(FallFloor.deadly(Blocks.OAK_LOG, 14, 93, 10));
    }

    @Test
    public void aFloorIsAllOfIt() {
        for (int x = 0; x < 40; x++) {
            for (int z = 0; z < 40; z++) {
                put(Blocks.SAND, x, 30 + (x / 10), z);
            }
        }
        assertTrue(FallFloor.learn(blocks, BlockPos.asLong(35, 33, 5), 34));
        assertTrue(FallFloor.deadly(Blocks.SAND, 0, 31, 39));
        assertFalse(FallFloor.deadly(Blocks.SAND, 60, 31, 39));
    }

    @Test
    public void threeSeparateOnesAreTheKind() {
        for (int i = 0; i < 5; i++) {
            put(Blocks.SAND, i * 5, 30, 0);
        }
        FallFloor.learn(blocks, BlockPos.asLong(0, 30, 0), 31);
        FallFloor.learn(blocks, BlockPos.asLong(5, 30, 0), 31);
        assertFalse(FallFloor.deadly(Blocks.SAND, 20, 31, 0));
        FallFloor.learn(blocks, BlockPos.asLong(10, 30, 0), 31);
        assertTrue(FallFloor.deadly(Blocks.SAND, 20, 31, 0));
        // until one of them turns out to be fine
        FallFloor.fine(Blocks.SAND, BlockPos.asLong(15, 30, 0));
        assertFalse(FallFloor.deadly(Blocks.SAND, 20, 31, 0));
        assertTrue(FallFloor.deadly(Blocks.SAND, 5, 31, 0));
    }

    @Test
    public void whatWasFineStaysFine() {
        long start = put(Blocks.CLAY, 0, 94, 0);
        put(Blocks.CLAY, 0, 94, 1);
        FallFloor.fine(Blocks.CLAY, start);
        // sent back to the start of the level from there (a way out of a practice mode): nothing to learn
        assertFalse(FallFloor.learn(blocks, start, 95));
        assertFalse(FallFloor.deadly(Blocks.CLAY, 0, 95, 0));
        // and the block next to it putting us back doesn't take it along
        assertTrue(FallFloor.learn(blocks, BlockPos.asLong(0, 94, 1), 95));
        assertTrue(FallFloor.deadly(Blocks.CLAY, 0, 95, 1));
        assertFalse(FallFloor.deadly(Blocks.CLAY, 0, 95, 0));
    }

    @Test
    public void aFloorThatStepsUpIsOneFloor() {
        // River's glass, a block higher every ten: put back off the low end of it, the high end's the same river
        for (int x = 0; x < 40; x++) {
            for (int z = 0; z < 8; z++) {
                put(Blocks.GLASS, x, 30 + (x / 10), z);
            }
        }
        // (a block or two on their own don't do that: the next one up may well be the course's)
        put(Blocks.OAK_LOG, 0, 50, 0);
        put(Blocks.OAK_LOG, 1, 51, 0);
        assertTrue(FallFloor.learn(blocks, BlockPos.asLong(2, 30, 2), 31));
        assertTrue(FallFloor.deadly(Blocks.GLASS, 38, 34, 6));
        assertTrue(FallFloor.learn(blocks, BlockPos.asLong(0, 50, 0), 51));
        assertFalse(FallFloor.deadly(Blocks.OAK_LOG, 1, 52, 0));
    }

    @Test
    public void aPullBackIsNotAPutBack() {
        // the server puts us right where we were a moment ago: about the move, not the log we'd got to. twice, it's the log
        FallFloor.been(35.5, 94.0, 98.5);
        FallFloor.been(35.7, 94.4, 98.2);
        long log = BlockPos.asLong(39, 93, 97);
        assertTrue(FallFloor.pulledBack(35.5, 94.0, 98.5, log));
        assertFalse(FallFloor.pulledBack(35.5, 94.0, 98.5, log));
        // and back to a checkpoint we weren't on just now
        assertFalse(FallFloor.pulledBack(14.5, 95.0, 101.5, BlockPos.asLong(40, 93, 97)));
    }

    @Test
    public void notStillOnTheBlockWeWerePutBackFrom() {
        // the tick after a teleport the game still says which block we stood on before it
        assertTrue(FallFloor.under(new BlockPos(10, 63, 10), 10.5, 64, 10.5));
        assertTrue(FallFloor.under(new BlockPos(10, 63, 10), 11.29, 64.5, 10.5));
        assertFalse(FallFloor.under(new BlockPos(1578, 33, 1353), 1572.5, 37, 1354.5));
        assertFalse(FallFloor.under(new BlockPos(10, 60, 10), 10.5, 64, 10.5));
    }
}
