#!/bin/bash
# routes24.sh: all fifteen levels with their recorded ways, then the Lab's section 15 five times. results in runs/routes24.txt
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/routes24.txt; : > $O
/root/harness/restart.sh > /root/harness/runs/routes24.restart 2>&1; tail -1 /root/harness/runs/routes24.restart >> $O
cd /root/harness
python3 drive.py cmd "#set chatDebug true"; sleep 1
for l in river snow candy chess dam aqua hell desert aqua3water wheat chesshard desert2 endurance endurance2 chessharder; do python3 drive.py level $l 500 2>&1 | tail -1 >> $O; done
cp /root/harness/client.log /root/harness/runs/routes24.client.log
python3 drive.py section 14 200 5 2>&1 | tail -5 >> $O
echo finished >> $O
