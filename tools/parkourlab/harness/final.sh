#!/bin/bash
# final.sh: the checks for a release build, one after the other, results in /root/harness/runs/final.txt
O=/root/harness/runs/final.txt; : > $O
/root/harness/restart.sh > /root/harness/runs/final.restart 2>&1; tail -1 /root/harness/runs/final.restart >> $O
cd /root/harness
for l in aqua candy chess hell endurance chesshard chessharder; do python3 drive.py level $l 600 2>&1 | tail -1 >> $O; done
python3 drive.py level dam 240 2>&1 | tail -1 >> $O
python3 drive.py level desert 300 2>&1 | tail -1 >> $O
cp /root/harness/client.log /root/harness/runs/final.levels.client.log
/root/harness/collect.sh v21f 1 >> $O 2>&1
/root/harness/restart.sh > /root/harness/runs/final.restart2 2>&1
python3 drive.py through 0 26 1200 2>&1 | tail -1 >> $O
cp /root/harness/client.log /root/harness/runs/final.through.client.log
CAM_YAW=140 /root/harness/collect.sh v21fcam 1 >> $O 2>&1
echo finished >> $O
