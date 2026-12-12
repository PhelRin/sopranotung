package baritone.pathing.calc;

import adris.altoclef.util.helpers.ItemFixture;
import baritone.api.BaritoneAPI;
import baritone.api.utils.BetterBlockPos;
import baritone.pathing.movement.CalculationContext;
import baritone.pathing.sim.PlayerSim;
import baritone.pathing.tungsten.SafeCollision;
import baritone.pathing.tungsten.JumpPolicy;
import baritone.pathing.tungsten.Landing;
import baritone.pathing.tungsten.SimState;
import baritone.pathing.tungsten.TungstenJumps;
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

// every variant of the rule for one jump off a course file, from where the planner stands us, and where each one ends:
// VARIANT_DEBUG=x,y,z>x,y,z with PARKOURLAB_JSON. for working out why the rule has nothing for a jump a player makes
public class VariantDebug {
    @Test
    public void debug() throws Exception {
        String json = System.getenv("PARKOURLAB_JSON"), jump = System.getenv("VARIANT_DEBUG");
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
        System.out.println("landing " + land + " standAt " + st[0] + " " + st[1] + " " + st[2]);
        PlayerSim start = new PlayerSim(PlayerSim.Params.vanilla(), world);
        start.x = src.x + st[0];
        start.y = Double.isNaN(st[2]) ? src.y : st[2];
        start.z = src.z + st[1];
        start.vy = -0.0784;
        start.onGround = true;
        if (System.getenv("VARIANT_START") != null) {
            // from a state in flight (or swimming): VARIANT_START="x y z vx vy vz", what JumpPilot checks with bestFrom
            String[] q = System.getenv("VARIANT_START").trim().split("\\s+");
            PlayerSim f = new PlayerSim(PlayerSim.Params.vanilla(), world);
            f.x = Double.parseDouble(q[0]); f.y = Double.parseDouble(q[1]); f.z = Double.parseDouble(q[2]);
            f.vx = Double.parseDouble(q[3]); f.vy = Double.parseDouble(q[4]); f.vz = Double.parseDouble(q[5]);
            JumpPolicy.Memo memo = new JumpPolicy.Memo();
            memo.phase = JumpPolicy.Phase.AIR;
            memo.peakY = f.y;
            JumpPolicy.Rollout r = JumpPolicy.rollout(f.copy(), land, JumpPolicy.Variant.EDGE, memo);
            System.out.println("from the state: ok " + r.ok() + " " + r.why() + " ticks " + r.ticks());
            for (int i = 0; i < r.states().size(); i++) {
                System.out.println("    " + i + " " + r.states().get(i) + (i < r.keys().size() ? " " + r.keys().get(i) : ""));
            }
            return;
        }
        for (JumpPolicy.Variant v : JumpPolicy.variants(start, land)) {
            JumpPolicy.Rollout r = JumpPolicy.rollout(start.copy(), land, v);
            SimState top = null;
            for (SimState s : r.states()) {
                if (top == null || s.y > top.y) top = s;
            }
            System.out.println(String.format("%-24s ok %-5s %-28s ticks %3d end %s", v, r.ok(), r.why(), r.ticks(), r.states().isEmpty() ? "-" : r.last()));
            if (v.toString().equals(System.getenv("VARIANT_TICKS"))) {
                for (int i = 0; i < r.states().size(); i++) {
                    System.out.println("    " + i + " " + r.states().get(i) + (i < r.keys().size() ? " " + r.keys().get(i) : ""));
                }
            }
        }
    }

    private static BetterBlockPos pos(String s) {
        String[] p = s.split(",");
        return new BetterBlockPos(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()));
    }
}
