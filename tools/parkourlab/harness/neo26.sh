#!/bin/bash
# neo26.sh RUNS: the neo row section over and over in one game, nothing remembered at the start. results in runs/neo26.txt
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/neo26.txt; : > $O; cd /root/harness
P="/root/harness/pristine/Parkour Lab/baritone/minecraft/overworld_384/routes.json"; F=/root/harness/pristine/routes.v23.json
trap 'cp $F "$P"; chmod 644 "$P"' EXIT
echo '{"trails":[],"learned":[],"jumps":{}}' > "$P"
./restart.sh > runs/neo26.restart 2>&1; tail -3 runs/neo26.restart >> $O; python3 drive.py cmd "#set chatDebug true"; sleep 1
for i in $(seq 1 $1); do for s in ${2:-26}; do echo -n "section $s: " >> $O; python3 drive.py section $s 120 1 2>&1 | tail -1 >> $O; done; done
cp client.log runs/neo26.client.log; echo finished >> $O
