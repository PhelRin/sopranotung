package baritone.command.defaults;

import baritone.api.utils.BetterBlockPos;
import baritone.behavior.RouteMemory;
import java.util.List;
import java.util.zip.ZipFile;

// LearnDump <recording.zip> dx dz sx sy sz gx gy gz: the way a recording teaches, from start to goal (Lab coordinates)
public class LearnDump {
    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        String trace = null, blocks = null;
        try (ZipFile z = new ZipFile(a[0])) {
            for (var e : java.util.Collections.list(z.entries())) {
                if (e.getName().endsWith("trace.csv")) trace = new String(z.getInputStream(e).readAllBytes());
                if (e.getName().endsWith("blocks.json")) blocks = new String(z.getInputStream(e).readAllBytes());
            }
        }
        List<double[]> ticks = RoutesCommand.parse(trace);
        RoutesCommand.floating(ticks, blocks);
        int n = RouteMemory.learn(ticks, Integer.parseInt(a[1]), 0, Integer.parseInt(a[2]));
        System.out.println("cells " + n + ", trails " + RouteMemory.trailCount());
        RouteMemory.Guide g = RouteMemory.guide(new BetterBlockPos(Integer.parseInt(a[3]), Integer.parseInt(a[4]), Integer.parseInt(a[5])),
                new BetterBlockPos(Integer.parseInt(a[6]), Integer.parseInt(a[7]), Integer.parseInt(a[8])));
        if (g == null) { System.out.println("no guide"); return; }
        System.out.println("guide of " + g.length() + (g.reachesGoal() ? ", gets there" : ", stops short"));
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < g.length(); k++) {
            long c = g.cell(k);
            sb.append(net.minecraft.core.BlockPos.getX(c)).append(' ').append(net.minecraft.core.BlockPos.getY(c)).append(' ').append(net.minecraft.core.BlockPos.getZ(c)).append(k % 6 == 5 ? "\n" : " | ");
        }
        System.out.println(sb);
    }
}
