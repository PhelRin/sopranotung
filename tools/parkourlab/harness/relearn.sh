#!/bin/bash
# relearn.sh: the dev client started on the v22 routes, the six new recordings learned again (with whatever the code
# now makes of them), and that kept as the pristine routes
H=/root/harness; W="/home/claude/sopranotung/fabric/run/client/saves/Parkour Lab/baritone/minecraft/overworld_384/routes.json"
cp $H/pristine/routes.v22.json "$H/pristine/Parkour Lab/baritone/minecraft/overworld_384/routes.json"
$H/restart.sh || exit 1
cd $H
for l in "desertlevel2 -744 0 287" "endurance2 -3633 0 281" "snow1 1477 0 1288" "waterpartaqua3 572 0 -637" "wheat6 -16317 0 -3716" "river1 -17959 0 1477"; do
  python3 drive.py cmd "#routes learn $l"; sleep 3
done
python3 drive.py cmd "#routes save"; sleep 4
grep "Learned\|learned\|cells" /home/claude/sopranotung/fabric/run/client/logs/latest.log | tail -8 | cut -c1-200
cp "$W" "$H/pristine/Parkour Lab/baritone/minecraft/overworld_384/routes.json"; ls -la "$W"
