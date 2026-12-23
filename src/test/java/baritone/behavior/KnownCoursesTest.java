/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package baritone.behavior;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import baritone.api.utils.BetterBlockPos;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

// a made up course: gold blocks a jump apart, zigzagging over a floor of glass that puts you back, with one miss onto the glass in the
// recording of it. known by its blocks wherever it's built, and not mistaken for another
public class KnownCoursesTest {

    private static final int PADS = 16, Y = 60;

    private Path dir;
    private final Map<Long, Block> world = new HashMap<>();

    private static int padX(int i) {
        return 3 * i;
    }

    private static int padZ(int i) {
        return i % 3 == 0 ? 2 : i % 5 == 0 ? -1 : 0;
    }

    @Before
    public void record() throws Exception {
        adris.altoclef.util.helpers.ItemFixture.boot();
        StringBuilder trace = new StringBuilder("tick,ms,world,x,y,z,vx,vy,vz,yaw,pitch,onGround,hCollision,sprinting,sneaking,forward,back,left,right,jump,shift,"
                + "sprintKey,health,movement,src,dest,pathIndex,pathSize,climbing\n");
        int[] t = {0};
        for (int i = 0; i < PADS; i++) {
            if (i > 0) {
                if (i == 6) {
                    fly(trace, t, padX(i - 1), Y, padZ(i - 1), padX(i) - 1, Y - 4, padZ(i)); // (missed, and put back)
                    stand(trace, t, padX(i) - 1, Y - 4, padZ(i));
                    stand(trace, t, padX(i - 1), Y, padZ(i - 1));
                }
                fly(trace, t, padX(i - 1), Y, padZ(i - 1), padX(i), Y, padZ(i));
            }
            stand(trace, t, padX(i), Y, padZ(i));
        }
        StringBuilder blocks = new StringBuilder("{\"palette\":[\"minecraft:gold_block\",\"minecraft:glass\"],\"worlds\":[\"minecraft:overworld\"],\"blocks\":[");
        for (int i = 0; i < PADS; i++) {
            put(blocks, padX(i), Y - 1, padZ(i), 0);
        }
        for (int x = -5; x <= 3 * PADS + 5; x++) {
            for (int z = -8; z <= 8; z++) {
                put(blocks, x, Y - 5, z, 1);
            }
        }
        blocks.setLength(blocks.length() - 1);
        dir = Files.createTempDirectory("known-courses");
        Path rec = Files.createDirectories(dir.resolve("recordings").resolve("made-up"));
        Files.writeString(rec.resolve("meta.json"), "{\"name\":\"made-up\"}");
        Files.writeString(rec.resolve("trace.csv"), trace);
        Files.writeString(rec.resolve("blocks.json"), blocks + "]}");
        KnownCourses.setDirectory(dir.resolve("recordings"));
    }

    @After
    public void forget() {
        KnownCourses.setDirectory(null);
    }

    private static void stand(StringBuilder trace, int[] t, int x, int y, int z) {
        for (int k = 0; k < 6; k++) {
            tick(trace, t, x, y, z, true);
        }
    }

    private static void fly(StringBuilder trace, int[] t, int x, int y, int z, int tx, int ty, int tz) {
        for (int k = 1; k < 14; k++) {
            double f = k / 14.0;
            tick(trace, t, x + (tx - x) * f, y + (ty - y) * f + 4 * f * (1 - f), z + (tz - z) * f, false);
        }
    }

    private static void tick(StringBuilder trace, int[] t, double x, double y, double z, boolean ground) {
        trace.append(t[0]).append(',').append(50 * t[0]++).append(",0,").append(x + 0.5).append(',').append(y).append(',').append(z + 0.5)
                .append(",0,0,0,0,0,").append(ground ? 1 : 0).append(",0,0,0,0,0,0,0,0,0,0,20.0,,,,-1,0,0\n");
    }

    private void put(StringBuilder blocks, int x, int y, int z, int kind) {
        blocks.append('[').append(x).append(',').append(y).append(',').append(z).append(',').append(kind).append(",0],");
        world.put(BlockPos.asLong(x, y, z), kind == 0 ? Blocks.GOLD_BLOCK : Blocks.GLASS);
    }

    private KnownCourses.Course at(int dx, int dz) {
        return KnownCourses.at((x, y, z) -> world.getOrDefault(BlockPos.asLong(x - dx, y, z - dz), Blocks.AIR),
                new BetterBlockPos(padX(0) + dx, Y, padZ(0) + dz), new BetterBlockPos(padX(PADS - 1) + dx, Y, padZ(PADS - 1) + dz));
    }

    @Test
    public void knownInAnotherCopyOfTheMap() {
        for (int[] d : new int[][]{{0, 0}, {3000, -7001}, {-517, 64}}) {
            KnownCourses.Course c = at(d[0], d[1]);
            assertNotNull("at " + d[0] + " " + d[1], c);
            for (int i = 0; i < PADS; i++) {
                assertTrue("pad " + i, c.cells().contains(BlockPos.asLong(padX(i) + d[0], Y, padZ(i) + d[1])));
            }
        }
    }

    @Test
    public void whatAMissCameDownOnIsNotCourse() {
        KnownCourses.Course c = at(1000, 1000);
        assertNotNull(c);
        assertTrue(c.floors().contains(Blocks.GOLD_BLOCK));
        assertFalse(c.floors().contains(Blocks.GLASS));
        assertFalse(c.cells().contains(BlockPos.asLong(padX(6) - 1 + 1000, Y - 4, padZ(6) + 1000)));
        for (long[] way : c.ways()) {
            for (long cell : way) {
                assertEquals(Y, BlockPos.getY(cell));
            }
        }
    }

    @Test
    public void anotherCourseOfTheSameBlocksIsNotIt() {
        Map<Long, Block> other = new HashMap<>();
        for (int i = 0; i < PADS; i++) {
            other.put(BlockPos.asLong(4 * i, Y - 1, i % 2), Blocks.GOLD_BLOCK);
        }
        assertNull(KnownCourses.at((x, y, z) -> other.getOrDefault(BlockPos.asLong(x, y, z), Blocks.AIR), new BetterBlockPos(0, Y, 0), new BetterBlockPos(4 * (PADS - 1), Y, 1)));
    }

    @Test
    public void keptBesideTheRecordings() {
        assertNotNull(at(0, 0));
        assertTrue(Files.isRegularFile(dir.resolve("known-courses.json")));
        KnownCourses.setDirectory(dir.resolve("recordings")); // (as good as a restart)
        assertNotNull(at(0, 0));
    }
}
