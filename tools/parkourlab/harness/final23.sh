#!/bin/bash
# final23.sh: what v23 must not have broken: the nine older levels once each (Chess (harder) twice), the Lab as one #goto,
# the Lab from its checkpoints. results in runs/final23.txt
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/final23.txt; : > $O
/root/harness/restart.sh > /root/harness/runs/final23.restart 2>&1; tail -1 /root/harness/runs/final23.restart >> $O
cd /root/harness
python3 drive.py level dam 400 2>&1 | tail -1 >> $O
python3 drive.py level chessharder 600 2 2>&1 | tail -2 >> $O
for l in endurance hell chesshard desert aqua candy chess; do python3 drive.py level $l 600 2>&1 | tail -1 >> $O; done
cp /root/harness/client.log /root/harness/runs/final23.levels.client.log
/root/harness/restart.sh > /root/harness/runs/final23.restart2 2>&1
python3 drive.py through 0 26 1200 2>&1 | tail -1 >> $O
cp /root/harness/client.log /root/harness/runs/final23.through.client.log
/root/harness/collect.sh v23a 1 >> $O 2>&1
echo finished >> $O
