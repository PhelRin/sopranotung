#!/bin/bash
# final24.sh: what v24 must not have broken: all fifteen levels with their recorded ways, the Lab as one #goto, the Lab from its
# checkpoints. then all fifteen again with nothing remembered (scout.sh). results in runs/final24.txt, runs/scout.g.txt
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/final24.txt; : > $O
/root/harness/restart.sh > /root/harness/runs/final24.restart 2>&1; tail -1 /root/harness/runs/final24.restart >> $O
cd /root/harness
python3 drive.py cmd "#set chatDebug true"; sleep 1
for l in river snow candy chess dam aqua hell desert aqua3water wheat chesshard desert2 endurance endurance2 chessharder; do python3 drive.py level $l 500 2>&1 | tail -1 >> $O; done
cp /root/harness/client.log /root/harness/runs/final24.levels.client.log
/root/harness/restart.sh > /root/harness/runs/final24.restart2 2>&1
python3 drive.py through 0 26 1200 2>&1 | tail -1 >> $O
cp /root/harness/client.log /root/harness/runs/final24.through.client.log
/root/harness/collect.sh v24a 1 >> $O 2>&1
echo finished >> $O
