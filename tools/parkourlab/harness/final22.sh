#!/bin/bash
# final22.sh: the checks for the v22 build (the user's settings), one after the other, results in /root/harness/runs/final22.txt
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/final22.txt; : > $O
/root/harness/restart.sh > /root/harness/runs/final22.restart 2>&1; tail -1 /root/harness/runs/final22.restart >> $O
cd /root/harness
python3 drive.py level dam 400 2>&1 | tail -1 >> $O
python3 drive.py level chessharder 600 3 2>&1 | tail -3 >> $O
python3 repro.py 300 2>&1 | tail -1 >> $O
for l in aqua candy chess hell endurance chesshard; do python3 drive.py level $l 600 2>&1 | tail -1 >> $O; done
python3 drive.py level desert 300 2>&1 | tail -1 >> $O
cp /root/harness/client.log /root/harness/runs/final22.levels.client.log
/root/harness/collect.sh v22f 1 >> $O 2>&1
/root/harness/restart.sh > /root/harness/runs/final22.restart2 2>&1
python3 drive.py through 0 26 1200 2>&1 | tail -1 >> $O
cp /root/harness/client.log /root/harness/runs/final22.through.client.log
CAM_YAW=140 /root/harness/collect.sh v22fcam 1 >> $O 2>&1
echo finished >> $O
