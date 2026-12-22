#!/bin/bash
# final25.sh: the fifteen levels with their recorded ways, the Lab as one #goto and from its checkpoints, and the Lab's sections
# with nothing remembered (nothing in v24 or v25 was tuned on those). results in runs/final25.txt
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/final25.txt; : > $O
P="/root/harness/pristine/Parkour Lab/baritone/minecraft/overworld_384/routes.json"; F=/root/harness/pristine/routes.v23.json
trap 'cp $F "$P"; chmod 644 "$P"' EXIT
cp $F "$P"; chmod 644 "$P"
cd /root/harness
/root/harness/restart.sh > runs/final25.restart 2>&1; tail -1 runs/final25.restart >> $O
python3 drive.py cmd "#set chatDebug true"; sleep 1
for l in river snow candy chess dam aqua hell desert aqua3water wheat chesshard desert2 endurance endurance2 chessharder; do python3 drive.py level $l 500 2>&1 | tail -1 >> $O; done
cp client.log runs/final25.levels.client.log
/root/harness/restart.sh > runs/final25.restart2 2>&1
python3 drive.py through 0 26 1200 2>&1 | tail -1 >> $O
/root/harness/collect.sh v25a 1 >> $O 2>&1
echo '{"trails":[],"learned":[],"jumps":{}}' > "$P"
echo "nothing remembered:" >> $O
/root/harness/collect.sh v25b 1 >> $O 2>&1
echo finished >> $O
