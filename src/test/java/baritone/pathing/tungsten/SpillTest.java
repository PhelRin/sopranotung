package baritone.pathing.tungsten;

import baritone.pathing.sim.BoxList;
import baritone.pathing.sim.CollisionProvider;
import baritone.pathing.sim.PlayerSim;
import org.junit.Test;

import java.util.Random;

import static org.junit.Assert.assertEquals;

// looking only as far round the player as the blocks stick out of their cells (CollisionProvider.spill) is looking at the
// same blocks: run into and over a mess of full blocks, slabs, fences and thin walls, tick for tick the same
public class SpillTest {

    // the same world without saying how far its blocks stick out: a whole cell further every way
    private record Unsaid(CollisionProvider w) implements CollisionProvider {
        @Override
        public void boxes(int x, int y, int z, BoxList out) {
            w.boxes(x, y, z, out);
        }

        @Override
        public boolean plain(int x, int y, int z) {
            return w.plain(x, y, z);
        }

        @Override
        public float friction(int x, int y, int z) {
            return w.friction(x, y, z);
        }
    }

    @Test
    public void theSameTickForTick() {
        Random r = new Random(5);
        for (int world = 0; world < 60; world++) {
            int seed = r.nextInt();
            CollisionProvider mess = new CollisionProvider() {
                @Override
                public void boxes(int x, int y, int z, BoxList out) {
                    int h = (x * 73856093 ^ y * 19349663 ^ z * 83492791 ^ seed) * 0x9E3779B9 >>> 24;
                    if (y == 0 && h < 200 || h < 24) {
                        out.add(x, y, z, x + 1, y + 1, z + 1);
                    } else if (h < 34) {
                        out.add(x, y, z, x + 1, y + 0.5, z + 1);
                    } else if (h < 46) {
                        out.add(x + 0.375, y, z + 0.375, x + 0.625, y + 1.5, z + 0.625);
                    } else if (h < 54) {
                        out.add(x + 0.4375, y, z, x + 0.5625, y + 1, z + 1);
                    }
                }

                @Override
                public boolean plain(int x, int y, int z) {
                    return true;
                }
            };
            SnapshotCollision snap = new SnapshotCollision(mess, -30, -6, -30, 30, 12, 30);
            CollisionProvider[] said = {snap, new InflatedCollision(snap, 0.03, 0.02, 1, 3)};
            for (CollisionProvider w : said) {
                PlayerSim a = new PlayerSim(PlayerSim.Params.vanilla(), w), b = new PlayerSim(PlayerSim.Params.vanilla(), new Unsaid(w));
                a.x = b.x = r.nextDouble();
                a.z = b.z = r.nextDouble();
                a.y = b.y = 5;
                float yaw = 0;
                for (int t = 0; t < 400; t++) {
                    if (r.nextInt(12) == 0) {
                        yaw = r.nextFloat() * 360;
                    }
                    PlayerSim.Controls k = new PlayerSim.Controls(1, r.nextInt(3) - 1, r.nextInt(4) > 0, r.nextBoolean(), yaw, yaw);
                    assertEquals(Keys.step(a, k), Keys.step(b, k));
                    assertEquals(a.x, b.x, 0);
                    assertEquals(a.y, b.y, 0);
                    assertEquals(a.z, b.z, 0);
                    assertEquals(a.vx, b.vx, 0);
                    assertEquals(a.vy, b.vy, 0);
                    assertEquals(a.vz, b.vz, 0);
                    assertEquals(a.onGround, b.onGround);
                    if (a.y < -5 || Math.abs(a.x) > 28 || Math.abs(a.z) > 28) {
                        break;
                    }
                }
            }
        }
    }
}
