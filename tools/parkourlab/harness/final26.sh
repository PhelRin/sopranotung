#!/bin/bash
# final26.sh: the fifteen levels with their recorded ways, the Lab as one #goto and from its checkpoints, and the Lab's sections
# with nothing remembered (nothing in v24 or v26 was tuned on those). results in runs/final26.txt
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/final26.txt; : > $O
P="/root/harness/pristine/Parkour Lab/baritone/minecraft/overworld_384/routes.json"; F=/root/harness/pristine/routes.v23.json
trap 'cp $F "$P"; chmod 644 "$P"' EXIT
cp $F "$P"; chmod 644 "$P"
cd /root/harness
/root/harness/restart.sh > runs/final26.restart 2>&1; tail -1 runs/final26.restart >> $O
python3 drive.py cmd "#set chatDebug true"; sleep 1; python3 drive.py level desert 200 2 2>&1 | grep level >> $O
for l in river snow candy chess dam aqua hell desert aqua3water wheat chesshard desert2 endurance endurance2 chessharder; do python3 drive.py level $l 500 2>&1 | tail -1 >> $O; done
cp client.log runs/final26.levels.client.log
/root/harness/restart.sh > runs/final26.restart2 2>&1
python3 drive.py through 0 27 1200 2>&1 | tail -1 >> $O
/root/harness/collect.sh v26a 1 >> $O 2>&1
echo '{"trails":[],"learned":[],"jumps":{}}' > "$P"
echo "nothing remembered:" >> $O
/root/harness/collect.sh v26b 1 >> $O 2>&1
/root/harness/blind25.sh T7
echo finished >> $O
