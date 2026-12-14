package baritone.pathing.calc;

import adris.altoclef.util.helpers.ItemFixture;
import baritone.api.BaritoneAPI;
import baritone.api.utils.BetterBlockPos;
import baritone.pathing.movement.CalculationContext;
import baritone.pathing.sim.PlayerSim;
import baritone.pathing.tungsten.JumpPilot;
import baritone.pathing.tungsten.JumpPolicy;
import baritone.pathing.tungsten.Keys;
import baritone.pathing.tungsten.Landing;
import baritone.pathing.tungsten.SafeCollision;
import baritone.pathing.tungsten.SimState;
import baritone.pathing.tungsten.TungstenJumps;
import baritone.pathing.tungsten.TungstenSearch;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import org.junit.Assume;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;

// one jump flown by JumpPilot against the sim with the aim as asked (Settings.exactAimInJumps: what the game does), from the
// state a [jump trace] in the game's log starts with. with the exact aim the game follows the sim to the last digit, so a
// jump that went wrong in game goes wrong the same way here, and a fix can be seen to fix it without the game.
//   PARKOURLAB_JSON=course.json PILOT_REPLAY="x,y,z>x,y,z" PILOT_START="x y z vx vy vz ground(1|0)" [PILOT_VARIANT="jumpAt aim back hop"]
// and then PILOT_AFTER ticks (default 20) of nothing pressed once it says DONE: what MovementTungsten's hand over leaves it to
public class PilotReplay {
    @Test
    public void replay() throws Exception {
        String json = System.getenv("PARKOURLAB_JSON"), jump = System.getenv("PILOT_REPLAY");
        Assume.assumeTrue(json != null && jump != null);
        ItemFixture.boot();
        BaritoneAPI.getSettings().considerPotionEffects.value = false;
        BaritoneAPI.getSettings().allowTungstenJumps.value = true;
        JsonObject course = JsonParser.parseString(Files.readString(Path.of(json))).getAsJsonObject();
        VineLogPathTest.MapWorld w = new VineLogPathTest.MapWorld();
        for (JsonElement e : course.getAsJsonArray("blocks")) {
            JsonArray b = e.getAsJsonArray();
            w.set(b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt(),
                    BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, "minecraft:" + b.get(3).getAsString(), false).blockState());
        }
        String[] ends = jump.split(">");
        BetterBlockPos src = pos(ends[0]), dest = pos(ends[1]);
        CalculationContext ctx = new VineLogPathTest.Ctx(w, false);
        Landing land = TungstenJumps.landing(ctx, dest);
        SafeCollision world = new SafeCollision(w);
        double[] st = TungstenJumps.standAt(world, src.x, src.y, src.z);
        PlayerSim real = new PlayerSim(PlayerSim.Params.vanilla(), world);
        String start = System.getenv("PILOT_START");
        if (start != null) {
            String[] q = start.trim().split("\\s+");
            real.x = Double.parseDouble(q[0]);
            real.y = Double.parseDouble(q[1]);
            real.z = Double.parseDouble(q[2]);
            real.vx = Double.parseDouble(q[3]);
            real.vy = Double.parseDouble(q[4]);
            real.vz = Double.parseDouble(q[5]);
            real.onGround = q.length > 6 && q[6].equals("1");
        } else {
            real.x = src.x + st[0];
            real.y = Double.isNaN(st[2]) ? src.y : st[2];
            real.z = src.z + st[1];
            real.vy = -0.0784;
            real.onGround = true;
        }
        JumpPolicy.Variant planned = JumpPolicy.Variant.EDGE;
        if (System.getenv("PILOT_VARIANT") != null) {
            String[] v = System.getenv("PILOT_VARIANT").trim().split("\\s+");
            planned = new JumpPolicy.Variant(Integer.parseInt(v[0]), Float.parseFloat(v[1]), Float.parseFloat(v[2]), v.length > 3 && v[3].equals("1"));
        }
        JumpPilot pilot = new JumpPilot(land, src.x + st[0], src.z + st[1], planned);
        TungstenJumps.Jump j = TungstenJumps.between(ctx, src, dest);
        if (j != null) {
            pilot.fallback(j.plan());
        }
        System.out.println("REPLAY " + src + " -> " + dest + " landing " + land + " planned " + planned + (j != null && j.plan() != null ? " (with a searched plan)" : ""));
        boolean done = false, searched = false;
        String why = null;
        for (int t = 0; t < 300 && !done && why == null; t++) {
            JumpPilot.Decision d = pilot.tick(real);
            System.out.println("  " + t + " " + SimState.of(real) + " " + d.status() + " " + (d.keys() == null ? "" : d.keys()) + (pilot.following() ? " plan" : ""));
            if (d.status() == JumpPilot.Status.DONE) {
                done = true;
            } else if (d.status() == JumpPilot.Status.STUCK && !searched) {
                searched = true;
                TungstenSearch.Plan plan = TungstenSearch.search(real, land, JumpPilot.region(real, land), 3_000_000, null);
                if (plan == null) {
                    why = "stuck and the search found nothing";
                } else {
                    pilot.follow(plan);
                }
            } else if (d.status() != JumpPilot.Status.PRESS) {
                why = d.why();
            } else if (!Keys.step(real, d.keys())) {
                why = "sim stopped (" + real.failure() + ")";
            }
        }
        if (!done) {
            System.out.println("RESULT failed: " + (why == null ? "timed out" : why));
            return;
        }
        int after = Integer.parseInt(System.getenv().getOrDefault("PILOT_AFTER", "20"));
        boolean stays = true;
        for (int t = 0; t < after; t++) {
            Keys.step(real, Keys.release(0F));
            SimState s = SimState.of(real);
            boolean here = land.grab() ? land.gripping(s) || s.onGround && land.holds(s.x, s.y, s.z) : land.holds(s.x, s.y, s.z);
            // (a ladder lets us down it with nothing held: still on it lower down is still held)
            here |= land.grab() && s.climbing;
            System.out.println("  +" + t + " " + s + (here ? "" : " GONE"));
            stays &= here;
        }
        System.out.println("RESULT done" + (stays ? ", and stays" : ", then LEFT the landing with nothing held"));
    }

    private static BetterBlockPos pos(String s) {
        String[] p = s.split(",");
        return new BetterBlockPos(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()));
    }
}
