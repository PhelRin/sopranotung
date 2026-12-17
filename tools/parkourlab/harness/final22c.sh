#!/bin/bash
# final22c.sh: the shorter set for the last build: one #goto through the Lab, the levels that changed most, the Lab from its checkpoints
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/final22c.txt; : > $O
/root/harness/restart.sh > /root/harness/runs/final22c.restart 2>&1; tail -1 /root/harness/runs/final22c.restart >> $O
cd /root/harness
python3 drive.py through 0 26 1200 2>&1 | tail -1 >> $O
cp /root/harness/client.log /root/harness/runs/final22c.through.client.log
/root/harness/restart.sh > /root/harness/runs/final22c.restart2 2>&1
python3 drive.py level dam 400 2>&1 | tail -1 >> $O
python3 drive.py level chessharder 600 2 2>&1 | tail -2 >> $O
python3 repro.py 300 2>&1 | tail -1 >> $O
for l in endurance hell chesshard desert aqua candy chess; do python3 drive.py level $l 600 2>&1 | tail -1 >> $O; done
cp /root/harness/client.log /root/harness/runs/final22c.levels.client.log
/root/harness/collect.sh v22h 2 >> $O 2>&1
/root/harness/restart.sh > /root/harness/runs/final22c.restart3 2>&1
python3 drive.py through 0 26 1200 2>&1 | tail -1 >> $O
echo finished >> $O
