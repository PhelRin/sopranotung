#!/bin/bash
# scout.sh TAG [level timeout ...]: the recorded levels with nothing remembered, the way a new map is: an empty routes.json, the bot's
# own runs remembered as they are for a player. #goto the finish from the start. results in runs/scout.TAG.txt
echo $$ > /root/harness/runs/regression.pid
T=$1; shift
O=/root/harness/runs/scout.$T.txt; : > $O
W="/home/claude/sopranotung/fabric/run/client/saves/Parkour Lab/baritone/minecraft/overworld_384/routes.json"
P="/root/harness/pristine/Parkour Lab/baritone/minecraft/overworld_384/routes.json"
F=/root/harness/pristine/routes.v23.json # (never written: a run stopped half way through left the copy with nothing in it)
trap 'cp $F "$P"; chmod 644 "$P"' EXIT
echo '{"trails":[],"learned":[],"jumps":{}}' > "$P"
/root/harness/restart.sh > /root/harness/runs/scout.$T.restart 2>&1; tail -1 /root/harness/runs/scout.$T.restart >> $O
cp $F "$P"; chmod 644 "$P"
cd /root/harness
python3 drive.py cmd "#set chatDebug true"; sleep 1
python3 drive.py cmd "#set useRecordings ${REC:-false}"; sleep 1
L=("$@"); [ ${#L[@]} -eq 0 ] && L=("snow 240" "river 180" "candy 180" "aqua 240" "chess 240" "hell 240" "wheat 240" "desert2 240" "desert 240" "chesshard 240" "dam 240" "chessharder 300" "aqua3water 120" "endurance 400" "endurance2 400")
for l in "${L[@]}"; do set -- $l; echo "== $1" >> /root/harness/runs/scout.$T.marks; python3 drive.py level $1 $2 2>&1 | tail -1 >> $O; done

cp /root/harness/client.log /root/harness/runs/scout.$T.client.log
echo finished >> $O
