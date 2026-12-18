package baritone.pathing.calc;

import baritone.api.utils.BetterBlockPos;
import baritone.pathing.tungsten.*;
import baritone.pathing.sim.PlayerSim;
import baritone.pathing.tungsten.JumpPolicy;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import org.junit.Assume;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;

// a jump on a course from a recording, searched on its own: CUBE_JSON=course.json CUBE_JUMP="sx sy sz lx ly lz floorY"
public class CubeDebug {
    @Test
    public void search() throws Exception {
        String json = System.getenv("CUBE_JSON"), jump = System.getenv("CUBE_JUMP");
        Assume.assumeTrue(json != null && (jump != null || System.getenv("CUBE_PAIRS") != null));
        adris.altoclef.util.helpers.ItemFixture.boot();
        VineLogPathTest.MapWorld w = new VineLogPathTest.MapWorld();
        for (JsonElement e : JsonParser.parseString(Files.readString(Path.of(json))).getAsJsonObject().getAsJsonArray("blocks")) {
            JsonArray b = e.getAsJsonArray();
            w.set(b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt(),
                    BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, "minecraft:" + b.get(3).getAsString(), false).blockState());
        }
        if (System.getenv("CUBE_KEYS") != null) {
            // a recording's own keys played through the sim: CUBE_KEYS="trace.csv fromTick toTick dx dz" (dx dz: where the
            // map was moved to). from the player's state at fromTick, every tick after with that tick's keys and yaw; the sim
            // and the recording side by side
            baritone.api.BaritoneAPI.getSettings().considerPotionEffects.value = false;
            String[] q = System.getenv("CUBE_KEYS").trim().split("\\s+");
            java.util.List<String> rows = Files.readAllLines(Path.of(q[0]));
            String[] head = rows.get(0).split(",");
            java.util.Map<String, Integer> col = new java.util.HashMap<>();
            for (int i = 0; i < head.length; i++) {
                col.put(head[i], i);
            }
            int from = Integer.parseInt(q[1]), to = Integer.parseInt(q[2]);
            double ox = Double.parseDouble(q[3]), oz = Double.parseDouble(q[4]);
            java.util.Map<Integer, String[]> byTick = new java.util.HashMap<>();
            for (String r : rows.subList(1, rows.size())) {
                String[] v = r.split(",", -1);
                if (v.length == head.length) {
                    byTick.put(Integer.parseInt(v[col.get("tick")]), v);
                }
            }
            java.util.function.BiFunction<String[], String, Double> num = (v, k) -> Double.parseDouble(v[col.get(k)]);
            String[] s0 = byTick.get(from);
            PlayerSim sim = new PlayerSim(PlayerSim.Params.vanilla(), new SafeCollision(w));
            sim.x = num.apply(s0, "x") + ox;
            sim.y = num.apply(s0, "y");
            sim.z = num.apply(s0, "z") + oz;
            sim.vx = num.apply(s0, "vx");
            sim.vy = num.apply(s0, "vy");
            sim.vz = num.apply(s0, "vz");
            sim.onGround = num.apply(s0, "onGround") == 1;
            sim.sprinting = num.apply(s0, "sprinting") == 1;
            for (int t = from + 1; t <= to; t++) {
                String[] v = byTick.get(t);
                if (v == null) {
                    break;
                }
                int fwd = (int) (num.apply(v, "forward") - num.apply(v, "back")), left = (int) (num.apply(v, "left") - num.apply(v, "right"));
                float yaw = (float) (double) num.apply(v, "yaw");
                Keys.step(sim, new PlayerSim.Controls(fwd, left, num.apply(v, "jump") == 1,
                        num.apply(v, "sprintKey") == 1 || num.apply(v, "sprinting") == 1, yaw));
                System.out.printf("CUBE t%d sim %.3f %.3f %.3f %s | rec %.3f %.3f %.3f %s | keys f%d l%d j%s y%.1f%n", t, sim.x, sim.y, sim.z, sim.onGround ? "g" : "a",
                        num.apply(v, "x") + ox, num.apply(v, "y"), num.apply(v, "z") + oz, num.apply(v, "onGround") == 1 ? "g" : "a", fwd, left, v[col.get("jump")], yaw);
            }
            return;
        }
        if (System.getenv("CUBE_REPLAY") != null) {
            // a run and a jump from exactly here, the way a player does it: CUBE_REPLAY="x y z vx vz tx tz runTicks"
            // (run at (tx, tz) with sprint for runTicks on the ground, then jump and keep running at it), every tick printed
            baritone.api.BaritoneAPI.getSettings().considerPotionEffects.value = false;
            String[] q = System.getenv("CUBE_REPLAY").trim().split("\\s+");
            baritone.pathing.sim.PlayerSim sim = new baritone.pathing.sim.PlayerSim(baritone.pathing.sim.PlayerSim.Params.vanilla(), new SafeCollision(w));
            sim.x = Double.parseDouble(q[0]);
            sim.y = Double.parseDouble(q[1]);
            sim.z = Double.parseDouble(q[2]);
            sim.vx = Double.parseDouble(q[3]);
            sim.vz = Double.parseDouble(q[4]);
            sim.vy = -0.0784;
            sim.onGround = true;
            sim.sprinting = true;
            double tx = Double.parseDouble(q[5]), tz = Double.parseDouble(q[6]);
            int run = Integer.parseInt(q[7]);
            // (CUBE_HOPS: how many times it comes down before it stops, hopping again each time; CUBE_MINY: how low)
            int hops = Integer.parseInt(System.getenv().getOrDefault("CUBE_HOPS", "1")), landings = 0;
            double minY = Double.parseDouble(System.getenv().getOrDefault("CUBE_MINY", "90"));
            for (int t = 0; t < 60; t++) {
                float yaw = baritone.pathing.tungsten.Keys.yaw(tx - sim.x, tz - sim.z);
                boolean hop = t >= run && sim.onGround;
                baritone.pathing.tungsten.Keys.step(sim, baritone.pathing.tungsten.Keys.run(yaw, hop));
                System.out.printf("CUBE t%d %.3f %.3f %.3f v(%.3f %.3f %.3f) %s%n", t, sim.x, sim.y, sim.z, sim.vx, sim.vy, sim.vz, sim.onGround ? "ground" : "");
                if (sim.onGround && t > run + 2 && ++landings >= hops || sim.y < minY) {
                    break;
                }
            }
            return;
        }
        if (System.getenv("CUBE_SHUFFLE") != null) {
            // a shuffle between two footholds: CUBE_SHUFFLE="x y z  cx cy cz  ax az  budget" (standing exactly at x y z, to
            // rest in the cell cx cy cz, aimed at ax az of it)
            baritone.api.BaritoneAPI.getSettings().considerPotionEffects.value = false;
            String[] q = System.getenv("CUBE_SHUFFLE").trim().split("\\s+");
            PlayerSim sim = new PlayerSim(PlayerSim.Params.vanilla(), new SafeCollision(w));
            sim.x = Double.parseDouble(q[0]);
            sim.y = Double.parseDouble(q[1]);
            sim.z = Double.parseDouble(q[2]);
            sim.vy = -0.0784;
            sim.onGround = true;
            Landing l = new Landing(Integer.parseInt(q[3]), Integer.parseInt(q[4]), Integer.parseInt(q[5])).aimed(Double.parseDouble(q[6]), Double.parseDouble(q[7]));
            long t0 = System.currentTimeMillis();
            // (SOPRANO_SHUFFLE_SPRINT: with sprinting, and only the block it starts on and the landing to stand on)
            boolean sprint = System.getenv("SOPRANO_SHUFFLE_SPRINT") != null;
            double sx = Math.floor(sim.x) + 0.5, sy = sim.y, sz = Math.floor(sim.z) + 0.5;
            if (System.getenv("SOPRANO_SHUFFLE_FROM") != null) {
                String[] f = System.getenv("SOPRANO_SHUFFLE_FROM").trim().split("\\s+");
                sx = Integer.parseInt(f[0]) + 0.5;
                sz = Integer.parseInt(f[1]) + 0.5;
            }
            double fsx = sx, fsz = sz;
            TungstenSearch.Plan plan = !sprint ? Shuffle.search(sim, l, Long.parseLong(q[8])) : Shuffle.search(sim, new Shuffle.Goal() {
                @Override
                public double floor() {
                    return l.floor();
                }

                @Override
                public boolean holds(double x, double y, double z) {
                    return l.holds(x, y, z);
                }

                @Override
                public boolean stand(double x, double y, double z) {
                    return Math.abs(y - sy) < 1.0E-6 && Math.abs(x - fsx) < 0.8 && Math.abs(z - fsz) < 0.8;
                }
            }, l.centerX(), l.centerZ(), Long.parseLong(q[8]), true);
            if (System.getenv("CUBE_EDGE_NEO") != null) {
                // (CUBE_EDGE_NEO: the jump round the end of a wall instead, from the same spot to the same landing)
                t0 = System.currentTimeMillis();
                plan = baritone.pathing.tungsten.EdgeNeo.search(sim, new Shuffle.Goal() {
                    @Override
                    public double floor() {
                        return l.floor();
                    }

                    @Override
                    public boolean holds(double x, double y, double z) {
                        return Math.abs(x - l.centerX()) < 0.79 && Math.abs(z - l.centerZ()) < 0.79;
                    }

                    @Override
                    public boolean stand(double x, double y, double z) {
                        return Math.abs(y - sy) < 1.0E-6 && Math.abs(x - fsx) < 0.8 && Math.abs(z - fsz) < 0.8;
                    }
                }, l.centerX(), l.centerZ());
            }
            System.out.println("CUBE shuffle " + (plan == null ? "none" : plan.ticks() + " ticks, " + plan.nodes() + " looked at, " + plan.simTicks() + " sim ticks")
                    + " in " + (System.currentTimeMillis() - t0) + " ms");
            if (plan != null) {
                int stride = System.getenv("CUBE_EDGE_NEO") != null ? 1 : 2;
                for (int i = 0; i + stride <= plan.ticks(); i += stride) {
                    SimState st = plan.states().get(i + stride);
                    PlayerSim.Controls c = plan.keys().get(i);
                    System.out.printf("CUBE t%d %.3f %.3f %.3f %s%s%s | f%d j%d yaw %.0f%n", i + 1, st.x, st.y, st.z, st.onGround ? "g" : "a", st.climbing ? " climb" : "",
                            st.horizontalCollision ? " H" : "", c.forward(), c.jump() ? 1 : 0, c.moveYaw());
                }
            }
            return;
        }
        if (System.getenv("CUBE_WATER") != null) {
            // CUBE_WATER="x y z  tx ty tz": out of the water block x y z to the landing tx ty tz, the way the planner tries it
            // (treading, and the rule from each moment of the bob), with what the rule says of each
            String[] q = System.getenv("CUBE_WATER").trim().split("\\s+");
            baritone.api.BaritoneAPI.getSettings().considerPotionEffects.value = false;
            baritone.api.BaritoneAPI.getSettings().maxFallHeightNoWater.value = 20;
            VineLogPathTest.Ctx ctx = new VineLogPathTest.Ctx(w);
            SafeCollision sw = new SafeCollision(w);
            BetterBlockPos a = new BetterBlockPos(Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2]));
            Landing l = TungstenJumps.landing(ctx, new BetterBlockPos(Integer.parseInt(q[3]), Integer.parseInt(q[4]), Integer.parseInt(q[5])));
            System.out.println("CUBE water: " + l);
            for (int spot = 0; spot < 2; spot++) {
                double[] at = JumpPolicy.treadSpot(spot, a.x + 0.5, a.z + 0.5, l);
                PlayerSim ws = new PlayerSim(PlayerSim.Params.vanilla(), sw);
                ws.x = at[0];
                ws.y = a.y + 0.2;
                ws.z = at[1];
                for (int t = 0; t < JumpPolicy.TREAD_SETTLE + JumpPolicy.TREAD_SWING; t++) {
                    if (t >= JumpPolicy.TREAD_SETTLE) {
                        JumpPolicy.Rollout r = JumpPolicy.rollout(ws.copy(), l, JumpPolicy.Variant.EDGE);
                        SimState e = r.states().get(r.states().size() - 1);
                        System.out.printf("CUBE   spot %d t%d from y %.3f vy %.3f: %s in %d ticks, ends %.3f %.3f %.3f %s%n", spot, t, ws.y, ws.vy,
                                r.ok() ? "ok" : r.why(), r.states().size() - 1, e.x, e.y, e.z, e.inWater ? "in water" : "");
                        if (System.getenv("CUBE_WATER_PATH") != null && t == Integer.parseInt(System.getenv("CUBE_WATER_PATH")) && spot == 0) {
                            for (int i = 0; i < r.states().size(); i += 2) {
                                SimState st = r.states().get(i);
                                System.out.printf("CUBE     %d %.3f %.3f %.3f v %.3f %.3f %.3f %s%n", i, st.x, st.y, st.z, st.vx, st.vy, st.vz, st.inWater ? "W" : "-");
                            }
                        }
                    }
                    if (!Keys.step(ws, JumpPolicy.tread(ws, at[0], at[1], l))) {
                        break;
                    }
                }
            }
            return;
        }
        if (System.getenv("CUBE_BOUNCE") != null) {
            // CUBE_BOUNCE="x y z  cx cy cz  sx sz": standing at x y z (feet), by way of the slime at sx sz, to the cell cx cy cz
            String[] q = System.getenv("CUBE_BOUNCE").trim().split("\\s+");
            baritone.api.BaritoneAPI.getSettings().considerPotionEffects.value = false;
            PlayerSim sim = new PlayerSim(PlayerSim.Params.vanilla(), new SafeCollision(w));
            sim.x = Double.parseDouble(q[0]);
            sim.y = Double.parseDouble(q[1]);
            sim.z = Double.parseDouble(q[2]);
            sim.vy = -0.0784;
            sim.onGround = true;
            int cx = Integer.parseInt(q[3]), cy = Integer.parseInt(q[4]), cz = Integer.parseInt(q[5]);
            double sy = sim.y, bx = Math.floor(sim.x) + 0.5, bz = Math.floor(sim.z) + 0.5;
            double floorY = System.getenv("CUBE_BOUNCE_FLOOR") != null ? Double.parseDouble(System.getenv("CUBE_BOUNCE_FLOOR")) : cy;
            Shuffle.Goal goal = new Shuffle.Goal() {
                @Override
                public double floor() {
                    return floorY;
                }

                @Override
                public boolean holds(double x, double y, double z) {
                    return Math.abs(x - (cx + 0.5)) < 0.79 && Math.abs(z - (cz + 0.5)) < 0.79;
                }

                @Override
                public boolean stand(double x, double y, double z) {
                    return Math.abs(y - sy) < 1.0E-6 && Math.abs(x - bx) < 2.6 && Math.abs(z - bz) < 2.6;
                }
            };
            long t0 = System.currentTimeMillis();
            // (two more numbers: the slime the second bounce is off)
            TungstenSearch.Plan plan = baritone.pathing.tungsten.BounceLeap.search(sim, goal, Double.parseDouble(q[6]), Double.parseDouble(q[7]), cx + 0.5, cz + 0.5,
                    q.length >= 10 ? new double[]{Double.parseDouble(q[8]), Double.parseDouble(q[9])} : null);
            System.out.println("CUBE bounce: " + (plan == null ? "none" : plan.ticks() + " ticks") + " in " + (System.currentTimeMillis() - t0) + " ms");
            if (plan != null) {
                for (int i = 0; i + 4 <= plan.ticks(); i += 4) {
                    SimState st = plan.states().get(i + 4);
                    System.out.printf("CUBE   t%d %.3f %.3f %.3f %s%n", i + 4, st.x, st.y, st.z, st.onGround ? "ground" : "air");
                }
            }
            return;
        }
        if (System.getenv("CUBE_LEG") != null) {
            // one leg of a way through cells the grid has no node for, searched key by key from standing exactly here:
            // CUBE_LEG="x y z  cx cy cz  ax az  stand|grab  budget [margin]" (the cell to end up at rest in, and where in it)
            baritone.api.BaritoneAPI.getSettings().considerPotionEffects.value = false;
            String[] q = System.getenv("CUBE_LEG").trim().split("\\s+");
            PlayerSim sim = new PlayerSim(PlayerSim.Params.vanilla(), new SafeCollision(w));
            sim.x = Double.parseDouble(q[0]);
            sim.y = Double.parseDouble(q[1]);
            sim.z = Double.parseDouble(q[2]);
            sim.vy = -0.0784;
            sim.onGround = true;
            int cx = Integer.parseInt(q[3]), cy = Integer.parseInt(q[4]), cz = Integer.parseInt(q[5]);
            Landing l = q[8].equals("grab") ? Landing.grab(cx, cy, cz) : new Landing(cx, cy, cz).aimed(Double.parseDouble(q[6]), Double.parseDouble(q[7]));
            double margin = q.length > 10 ? Double.parseDouble(q[10]) : 2.0;
            TungstenSearch.Region region = TungstenSearch.Region.around(sim.x, sim.z, l.centerX(), l.centerZ(), Math.min(sim.y, cy) - 1.5, margin);
            long t0 = System.currentTimeMillis();
            TungstenSearch.Plan plan = TungstenSearch.search(sim.copy(), l, region, Long.parseLong(q[9]), null);
            System.out.println("CUBE leg " + (plan == null ? "none" : plan.ticks() + " ticks, " + plan.nodes() + " nodes, " + plan.simTicks() + " sim ticks")
                    + " in " + (System.currentTimeMillis() - t0) + " ms");
            if (plan != null) {
                for (int i = 0; i < plan.ticks(); i++) {
                    SimState st = plan.states().get(i + 1);
                    PlayerSim.Controls c = plan.keys().get(i);
                    System.out.printf("CUBE t%d %.3f %.3f %.3f %s%s | f%d l%d j%s spr%s yaw %.1f%n", i, st.x, st.y, st.z, st.onGround ? "g" : "a", st.climbing ? " climb" : "",
                            c.forward(), c.left(), c.jump() ? 1 : 0, c.sprint() ? 1 : 0, c.moveYaw());
                }
            }
            return;
        }
        if (System.getenv("CUBE_SOLVE_AT") != null) {
            // the full search from exactly here: CUBE_SOLVE_AT="x y z tx ty tz" (a start where the player stood, to a landing)
            baritone.api.BaritoneAPI.getSettings().allowTungstenJumps.value = true;
            baritone.api.BaritoneAPI.getSettings().considerPotionEffects.value = false;
            String[] q = System.getenv("CUBE_SOLVE_AT").trim().split("\\s+");
            SafeCollision sw = new SafeCollision(w);
            VineLogPathTest.Ctx ctx = new VineLogPathTest.Ctx(w);
            baritone.pathing.sim.PlayerSim sim = new baritone.pathing.sim.PlayerSim(baritone.pathing.sim.PlayerSim.Params.vanilla(), sw);
            sim.x = Double.parseDouble(q[0]);
            sim.y = Double.parseDouble(q[1]);
            sim.z = Double.parseDouble(q[2]);
            sim.vy = -0.0784;
            sim.onGround = true;
            BetterBlockPos t = new BetterBlockPos(Integer.parseInt(q[3]), Integer.parseInt(q[4]), Integer.parseInt(q[5]));
            Landing l = TungstenJumps.landing(ctx, t);
            BetterBlockPos src = new BetterBlockPos((int) Math.floor(sim.x), (int) Math.floor(sim.y), (int) Math.floor(sim.z));
            for (long budget : new long[]{1_000_000, 3_000_000, 10_000_000}) {
                long t0 = System.currentTimeMillis();
                baritone.pathing.tungsten.TungstenSearch.Plan plan = baritone.pathing.tungsten.TungstenSearch.search(sim.copy(), l,
                        baritone.pathing.tungsten.NeoSearches.region(src, l), budget, null);
                System.out.println("CUBE solve at " + sim.x + " " + sim.z + " budget " + budget + ": " + (plan == null ? "none" : plan.ticks() + " ticks") + " in " + (System.currentTimeMillis() - t0) + " ms");
                if (plan != null && plan.ticks() > 0) {
                    break;
                }
            }
            return;
        }
        if (System.getenv("CUBE_PAIRS") != null) {
            // several pairs, ';' between: what the planner makes of each (CUBE_PAIR for one)
            baritone.api.BaritoneAPI.getSettings().allowTungstenJumps.value = true;
            baritone.api.BaritoneAPI.getSettings().maxFallHeightNoWater.value = Integer.parseInt(System.getenv().getOrDefault("CUBE_MAX_FALL", "8"));
            baritone.api.BaritoneAPI.getSettings().allowParkour.value = true;
            baritone.api.BaritoneAPI.getSettings().considerPotionEffects.value = false;
            baritone.api.BaritoneAPI.getSettings().allowBreak.value = false;
            baritone.api.BaritoneAPI.getSettings().allowPlace.value = false;
            baritone.api.BaritoneAPI.getSettings().allowParkourAscend.value = true;
            VineLogPathTest.Ctx ctx = new VineLogPathTest.Ctx(w);
            SafeCollision sw = new SafeCollision(w);
            for (String pair : System.getenv("CUBE_PAIRS").split(";")) {
                String[] q = pair.trim().split("\\s+");
                BetterBlockPos a = new BetterBlockPos(Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2]));
                BetterBlockPos b = new BetterBlockPos(Integer.parseInt(q[3]), Integer.parseInt(q[4]), Integer.parseInt(q[5]));
                double[] st = TungstenJumps.standAt(sw, a.x, a.y, a.z);
                Landing l = TungstenJumps.landing(ctx, b);
                String head = "CUBE " + a + " -> " + b + ":";
                System.out.println(head + " stand " + java.util.Arrays.toString(st) + " landing " + l
                        + " plain " + TungstenJumps.plainCandidate(ctx, a.x, a.y, a.z, b.x - a.x, b.y - a.y, b.z - a.z, true)
                        + " candidate " + TungstenJumps.candidate(ctx, a.x, a.y, a.z, b.x - a.x, b.y - a.y, b.z - a.z, true)
                        + " takeoff " + TungstenJumps.takeoff(ctx, a.x, a.y, a.z) + " destOk " + TungstenJumps.destOk(ctx, b.x, b.y, b.z));
                TungstenJumps.Jump j = TungstenJumps.between(ctx, a, b);
                System.out.println(head + " between " + (j == null ? "none" : j.cost() + " " + j.variant() + (j.plan() != null ? " (plan)" : "")));
                if (System.getenv("CUBE_HOP") != null && !Double.isNaN(st[2])) {
                    baritone.pathing.tungsten.TungstenSearch.Plan hp = baritone.pathing.tungsten.HopChain.plan(sw, a, st[2], l);
                    System.out.println(head + " hop chain " + (hp == null ? "none" : hp.ticks() + " ticks, ends " + hp.states().get(hp.states().size() - 1).x + " " + hp.states().get(hp.states().size() - 1).y + " " + hp.states().get(hp.states().size() - 1).z));
                }
                if (System.getenv("CUBE_SOLVE") != null && !Double.isNaN(st[2])) {
                    // the full search, the way the background does it (standing in src)
                    long t0 = System.currentTimeMillis();
                    double[] via = System.getenv("CUBE_VIA") == null ? null
                            : java.util.Arrays.stream(System.getenv("CUBE_VIA").trim().split("\\s+")).mapToDouble(Double::parseDouble).toArray();
                    // (CUBE_BY_SLIME: via is slime, one or two of them, the way a leap along the remembered way asks)
                    baritone.pathing.tungsten.TungstenSearch.Plan plan = System.getenv("CUBE_BY_SLIME") != null
                            ? baritone.pathing.tungsten.NeoSearches.solveBounce(sw, a, st[2], l, baritone.pathing.tungsten.NeoSearches.region(a, l), via)
                            : baritone.pathing.tungsten.NeoSearches.solve(sw, a, st[2], l, baritone.pathing.tungsten.NeoSearches.region(a, l), via);
                    System.out.println(head + " full search " + (plan == null ? "none" : plan.ticks() + " ticks") + " in " + (System.currentTimeMillis() - t0) + " ms");
                }
                if (q.length >= 8) {
                    // coming in from fx fz: the jump carrying that one's speed on
                    int sector = TungstenJumps.carrySector(Integer.parseInt(q[6]), Integer.parseInt(q[7]), a.x, a.z);
                    TungstenJumps.Jump cj = TungstenJumps.between(ctx, a, b, sector);
                    System.out.println(head + " carried (sector " + sector + ") " + (cj == null ? "none" : cj.cost() + " " + cj.variant()));
                    if (cj == null) {
                        for (JumpPolicy.Variant v : new JumpPolicy.Variant[]{new JumpPolicy.Variant(0, 0F), new JumpPolicy.Variant(1, 0F), new JumpPolicy.Variant(2, 0F), JumpPolicy.Variant.EDGE}) {
                            PlayerSim cs = new PlayerSim(PlayerSim.Params.vanilla(), sw);
                            cs.x = a.x + st[0];
                            cs.y = st[2];
                            cs.z = a.z + st[1];
                            double ang = sector * 2 * Math.PI / 16;
                            cs.vx = Math.cos(ang) * 0.24;
                            cs.vz = Math.sin(ang) * 0.24;
                            cs.vy = -0.0784;
                            cs.onGround = true;
                            cs.sprinting = true;
                            JumpPolicy.Rollout rr = JumpPolicy.rollout(cs, l, v);
                            System.out.println(head + "   " + v + ": ok " + rr.ok() + " " + rr.why() + " ends " + rr.states().get(rr.states().size() - 1));
                        }
                    }
                }
                if (j == null && !Double.isNaN(st[2]) && (System.getenv("CUBE_FORCE") != null || TungstenJumps.candidate(ctx, a.x, a.y, a.z, b.x - a.x, b.y - a.y, b.z - a.z, true))) {
                    // what the rule makes of it from standing, and the best it can do
                    PlayerSim sim = new PlayerSim(PlayerSim.Params.vanilla(), sw);
                    sim.x = a.x + st[0];
                    sim.y = st[2];
                    sim.z = a.z + st[1];
                    sim.vy = -0.0784;
                    sim.onGround = true;
                    JumpPolicy.Rollout r = JumpPolicy.best(sim, l);
                    System.out.println(head + " best " + (r == null ? "none" : r.variant() + " ok " + r.ok() + " ends " + r.states().get(r.states().size() - 1)));
                }
            }
            return;
        }
        String[] p = jump.trim().split("\\s+");
        BetterBlockPos src = new BetterBlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
        Landing land = new Landing(Integer.parseInt(p[3]), Integer.parseInt(p[4]), Integer.parseInt(p[5]));
        if (System.getenv("CUBE_LANDING_AS_PLANNED") != null) {
            // (the landing the planner would make of that cell: a slab's, a ladder's, a stair's)
            baritone.api.BaritoneAPI.getSettings().considerPotionEffects.value = false;
            land = TungstenJumps.landing(new VineLogPathTest.Ctx(w), new BetterBlockPos(land.x(), land.y(), land.z()));
        }
        double floorY = Double.parseDouble(p[6]);
        SafeCollision world = new SafeCollision(w);
        if (System.getenv("CUBE_BOXES") != null) {
            String[] q = System.getenv("CUBE_BOXES").trim().split("\\s+");
            int bx = Integer.parseInt(q[0]), by = Integer.parseInt(q[1]), bz = Integer.parseInt(q[2]);
            for (int x = bx - 1; x <= bx + 1; x++) {
                for (int y = by - 1; y <= by + 1; y++) {
                    for (int z = bz - 1; z <= bz + 1; z++) {
                        baritone.pathing.sim.BoxList b = new baritone.pathing.sim.BoxList();
                        world.boxes(x, y, z, b);
                        for (int i = 0; i < b.size(); i++) {
                            System.out.printf("CUBE box %d %d %d: %.3f %.3f %.3f .. %.3f %.3f %.3f%n", x, y, z, b.get(i, 0), b.get(i, 1), b.get(i, 2), b.get(i, 3), b.get(i, 4), b.get(i, 5));
                        }
                    }
                }
            }
        }
        if (System.getenv("CUBE_RUN") != null) {
            // x z yaw: sprint from rest at floorY, jump after N ticks
            String[] q = System.getenv("CUBE_RUN").trim().split("\\s+");
            baritone.pathing.sim.PlayerSim sim = new baritone.pathing.sim.PlayerSim(baritone.pathing.sim.PlayerSim.Params.vanilla(), world);
            sim.x = Double.parseDouble(q[0]);
            sim.z = Double.parseDouble(q[1]);
            sim.y = Double.parseDouble(p[6]);
            sim.vy = -0.0784;
            sim.onGround = true;
            float yaw = Float.parseFloat(q[2]);
            int jumpAt = Integer.parseInt(q[3]);
            for (int t = 0; t < 14; t++) {
                Keys.step(sim, new baritone.pathing.sim.PlayerSim.Controls(1, 0, t == jumpAt, true, yaw));
                System.out.printf("CUBE run %d %.3f %.3f %.3f v %.3f %.3f %.3f g%s h%s%n", t, sim.x, sim.y, sim.z, sim.vx, sim.vy, sim.vz, sim.onGround, sim.horizontalCollision);
            }
        }
        if (System.getenv("CUBE_PAIR") != null) {
            baritone.api.BaritoneAPI.getSettings().allowTungstenJumps.value = true;
            // the way the client has it for the levels
            baritone.api.BaritoneAPI.getSettings().allowNeos.value = true;
            baritone.api.BaritoneAPI.getSettings().allowMomentumJumps.value = true;
            baritone.api.BaritoneAPI.getSettings().allowClimbJumps.value = true;
            if (System.getenv("CUBE_MAX_FALL") != null) {
                baritone.api.BaritoneAPI.getSettings().maxFallHeightNoWater.value = Integer.parseInt(System.getenv("CUBE_MAX_FALL"));
            }
            baritone.api.BaritoneAPI.getSettings().allowParkour.value = true;
            baritone.api.BaritoneAPI.getSettings().considerPotionEffects.value = false;
            baritone.api.BaritoneAPI.getSettings().allowBreak.value = false;
            baritone.api.BaritoneAPI.getSettings().allowPlace.value = false;
            baritone.api.BaritoneAPI.getSettings().allowParkourAscend.value = true;
            VineLogPathTest.Ctx ctx = new VineLogPathTest.Ctx(w);
            BetterBlockPos dst = new BetterBlockPos(land.x(), land.y(), land.z());
            System.out.println("CUBE plain " + TungstenJumps.plainCandidate(ctx, src.x, src.y, src.z, dst.x - src.x, dst.y - src.y, dst.z - src.z, true)
                    + " candidate " + TungstenJumps.candidate(ctx, src.x, src.y, src.z, dst.x - src.x, dst.y - src.y, dst.z - src.z, true)
                    + " takeoff " + TungstenJumps.takeoff(ctx, src.x, src.y, src.z));
            TungstenJumps.Jump j = TungstenJumps.between(ctx, src, dst);
            System.out.println("CUBE between " + (j == null ? "none" : j.cost() + ""));
            if (System.getenv("CUBE_BUCKETS") != null) {
                ctx.tungsten().newSearch(10_000_000);
                long tb = System.nanoTime();
                for (int b = 0; b < TungstenJumps.BUCKETS; b++) {
                    TungstenJumps.Jump bj = TungstenJumps.get(ctx, src.x, src.y, src.z, b);
                    System.out.println("CUBE bucket " + b + ": " + (bj == null ? "-" : bj.dest() + " " + bj.cost()));
                }
                System.out.println("CUBE buckets took " + (System.nanoTime() - tb) / 1_000_000 + " ms, sim ticks " + (10_000_000 - ctx.tungsten().budgetLeft()));
            }
            if (System.getenv("CUBE_MOVES") != null) {
                baritone.utils.pathing.MutableMoveResult mr = new baritone.utils.pathing.MutableMoveResult();
                System.out.println("CUBE rim " + TungstenJumps.rimNode(ctx, src.x, src.y, src.z) + " water " + TungstenJumps.waterCell(ctx, src.x, src.y, src.z));
                for (baritone.pathing.movement.Moves m : baritone.pathing.movement.Moves.values()) {
                    if (m.tungsten) {
                        continue;
                    }
                    mr.reset();
                    m.apply(ctx, src.x, src.y, src.z, mr);
                    System.out.println("CUBE move " + m + " -> " + mr.x + " " + mr.y + " " + mr.z + " cost " + mr.cost);
                }
            }
            System.out.println("CUBE ground under start " + AbstractNodeCostSearch.groundUnder(ctx, src.x, src.y, src.z));
            long simBefore = baritone.pathing.sim.PlayerSim.ticks(), tPath = System.nanoTime();
            long missesBefore = baritone.pathing.movement.movements.PendingTables.misses();
            VineLogPathTest.Result r = VineLogPathTest.path(w, src, new baritone.api.pathing.goals.GoalBlock(dst), false);
            System.out.println("CUBE pending misses " + (baritone.pathing.movement.movements.PendingTables.misses() - missesBefore));
            for (int retry = 0; retry < Integer.parseInt(System.getenv().getOrDefault("CUBE_RETRIES", "0")) && !r.inGoal; retry++) {
                Thread.sleep(5000);
                r = VineLogPathTest.path(w, src, new baritone.api.pathing.goals.GoalBlock(dst), false);
                System.out.println("CUBE retry " + retry + " found " + r.found + " inGoal " + r.inGoal + " " + r.moves);
            }
            System.out.println("CUBE path sim ticks " + (baritone.pathing.sim.PlayerSim.ticks() - simBefore) + " in " + (System.nanoTime() - tPath) / 1_000_000 + " ms");
            if (TungstenJumps.PROFILE) {
                for (int k = 0; k < 2; k++) {
                    StringBuilder sb = new StringBuilder("CUBE profile " + (k == 0 ? "fail" : "ok  ") + ":");
                    for (int d = 0; d < 12; d++) {
                        sb.append(" dy").append(d - 8).append("=").append(TungstenJumps.PROFILE_CALLS[k][d]).append("/").append(TungstenJumps.PROFILE_TICKS[k][d]);
                    }
                    System.out.println(sb);
                }
                String[] names = {"rimwalk", "rule ok", "rule fail", "neo ok", "neo fail"};
                StringBuilder sb = new StringBuilder("CUBE parts:");
                for (int k = 0; k < 5; k++) {
                    sb.append(" ").append(names[k]).append("=").append(TungstenJumps.PROFILE_PARTS_N[k]).append("/").append(TungstenJumps.PROFILE_PARTS[k]);
                }
                System.out.println(sb);
                System.out.println("CUBE rimwalk walks " + baritone.pathing.tungsten.RimWalk.PROFILE[0] + " flights " + baritone.pathing.tungsten.RimWalk.PROFILE[1]
                        + " drives jump " + baritone.pathing.tungsten.RimWalk.PROFILE[2] + " walk " + baritone.pathing.tungsten.RimWalk.PROFILE[3]);
            }
            System.out.println("CUBE path found " + r.found + " inGoal " + r.inGoal + " " + r.moves + " " + r.positions);
            // what the executor sees each tick (a fresh context, no idea which way the path came in)
            VineLogPathTest.Ctx fresh = new VineLogPathTest.Ctx(w);
            for (int i = 0; i + 1 < r.positions.size(); i++) {
                if (r.moves.get(i).startsWith("TUNGSTEN")) {
                    TungstenJumps.Jump bj = TungstenJumps.between(fresh, r.positions.get(i), r.positions.get(i + 1));
                    System.out.println("CUBE recheck " + r.moves.get(i) + " " + r.positions.get(i) + " -> " + r.positions.get(i + 1) + ": " + (bj == null ? "NONE" : bj.cost()));
                }
            }
            return;
        }
        long t0 = System.currentTimeMillis();
        TungstenSearch.Plan plan = System.getenv("CUBE_NO_SEARCH") != null ? null : NeoSearches.solve(world, src, floorY, land, NeoSearches.region(src, land),
                p.length > 8 ? new double[]{Double.parseDouble(p[7]), Double.parseDouble(p[8])} : null);
        System.out.println("CUBE plan " + (plan == null ? "none" : plan.ticks() + " ticks") + " in " + (System.currentTimeMillis() - t0) + " ms");
        TungstenSearch.Plan walk = RimWalk.plan(world, src, floorY, land);
        System.out.println("CUBE rim walk " + (walk == null ? "none" : walk.ticks() + " ticks"));
        for (int rep = 0; rep < Integer.parseInt(System.getenv().getOrDefault("CUBE_REPS", "0")); rep++) {
            long tr = System.currentTimeMillis();
            Ledges.plan(world, src, floorY, land);
            System.out.println("CUBE warm-up ledges in " + (System.currentTimeMillis() - tr) + " ms");
        }
        long t1 = System.currentTimeMillis();
        baritone.pathing.sim.CollisionProvider forLedges = world;
        if (System.getenv("CUBE_BAD") != null) {
            // (CUBE_BAD=glass: blocks with that in their name put you back, the way the game tells a chain of ledges)
            String bad = System.getenv("CUBE_BAD");
            int r = (int) Ledges.REACH + 3;
            SnapshotCollision snap = new SnapshotCollision(world, src.x - r, src.y - 6, src.z - r, src.x + r, src.y + 5, src.z + r);
            snap.markBad((x, y, z) -> BuiltInRegistries.BLOCK.getKey(w.get0(x, y, z).getBlock()).getPath().contains(bad));
            forLedges = snap;
        }
        TungstenSearch.Plan ledges = Ledges.plan(forLedges, src, floorY, land);
        System.out.println("CUBE ledges " + (ledges == null ? "none" : ledges.ticks() + " ticks") + " in " + (System.currentTimeMillis() - t1) + " ms");
        if (plan == null) {
            plan = ledges;
        }
        if (plan != null) {
            for (int i = 0; i < plan.states().size(); i++) {
                System.out.println("CUBE  " + i + " " + plan.states().get(i) + (i < plan.keys().size() ? " " + plan.keys().get(i) : ""));
            }
        }
    }
}
