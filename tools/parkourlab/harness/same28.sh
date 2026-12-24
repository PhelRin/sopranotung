#!/bin/bash
# same28.sh TAG [build]: the same glass (section 28) with nothing learned yet, the game started afresh. results in runs/same28.TAG.txt
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/same28.$1.txt; : > $O; cd /root/harness
P="/root/harness/pristine/Parkour Lab/baritone/minecraft/overworld_384/routes.json"; F=/root/harness/pristine/routes.v23.json
trap 'cp $F "$P"; chmod 644 "$P"' EXIT
echo '{"trails":[],"learned":[],"jumps":{}}' > "$P"
./restart.sh > runs/same28.restart 2>&1; tail -1 runs/same28.restart >> $O; python3 drive.py cmd "#set chatDebug true"; sleep 1; python3 drive.py cmd "#set useRecordings false"; sleep 1
[ -n "$2" ] && { python3 drive.py cmd "/function parkourlab:build"; sleep 60; }
# (onto the glass that puts you back first, three times over: what comes after knows what it did)
python3 drive.py cmd "/function parkourlab:cp/27"; sleep 4
for i in 1 2 3; do python3 drive.py cmd "#goto $((1955 + 3 * i)) 163 992"; sleep 9; python3 drive.py cmd "#stop"; sleep 3; done
python3 drive.py section 27 300 1 2>&1 | tail -1 >> $O
python3 drive.py shot runs/same28.$1.png
cp client.log runs/same28.$1.client.log; echo finished >> $O
