#!/bin/bash
# blind.sh TAG [level timeout ...]: the recorded levels with nothing remembered: no learned ways, and the bot's own runs not
# remembered either (useRouteMemory false). #goto the finish from the start. results in runs/blind.TAG.txt
echo $$ > /root/harness/runs/regression.pid
T=$1; shift
O=/root/harness/runs/blind.$T.txt; : > $O
W="/home/claude/sopranotung/fabric/run/client/saves/Parkour Lab/baritone/minecraft/overworld_384/routes.json"
P="/root/harness/pristine/Parkour Lab/baritone/minecraft/overworld_384/routes.json"
cp "$P" /root/harness/pristine/routes.full.json
echo '{"trails":[],"learned":[],"jumps":{}}' > "$P"
/root/harness/restart.sh > /root/harness/runs/blind.$T.restart 2>&1; tail -1 /root/harness/runs/blind.$T.restart >> $O
cp /root/harness/pristine/routes.full.json "$P"
cd /root/harness
python3 drive.py cmd "#set useRouteMemory false"; sleep 2
L=("$@"); [ ${#L[@]} -eq 0 ] && L=("snow 240" "river 180" "candy 180" "aqua 240" "chess 240" "hell 240" "wheat 240" "desert2 240" "desert 240" "chesshard 240" "dam 240" "chessharder 300" "aqua3water 120" "endurance 400" "endurance2 400")
for l in "${L[@]}"; do set -- $l; echo "== $1" >> /root/harness/runs/blind.$T.marks; python3 drive.py level $1 $2 2>&1 | tail -1 >> $O; done
python3 drive.py cmd "#set useRouteMemory true"; sleep 1
cp /root/harness/client.log /root/harness/runs/blind.$T.client.log
echo finished >> $O
