#!/bin/bash
# sec25.sh N RUNS: the Lab's section N+1 with nothing remembered, the game started afresh before each. results in runs/sec25.txt
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/sec25.txt; : > $O; cd /root/harness
P="/root/harness/pristine/Parkour Lab/baritone/minecraft/overworld_384/routes.json"; F=/root/harness/pristine/routes.v23.json
trap 'cp $F "$P"; chmod 644 "$P"' EXIT
echo '{"trails":[],"learned":[],"jumps":{}}' > "$P"
for i in $(seq 1 $2); do restart=1; /root/harness/restart.sh > runs/sec25.restart 2>&1; python3 drive.py cmd "#set chatDebug true"; sleep 1; python3 drive.py section $1 200 1 2>&1 | tail -1 >> $O; cp client.log runs/sec25.$i.client.log; done
echo finished >> $O
