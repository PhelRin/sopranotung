#!/bin/bash
# final23b.sh: after the water fix: old Desert, old Endurance twice, the water levels, then the Lab as one #goto and from its checkpoints
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/final23b.txt; : > $O
/root/harness/restart.sh > /root/harness/runs/final23b.restart 2>&1; tail -1 /root/harness/runs/final23b.restart >> $O
cd /root/harness
python3 drive.py level desert 300 2>&1 | tail -1 >> $O
python3 drive.py level aqua3water 200 2 2>&1 | tail -2 >> $O
python3 drive.py level aqua 300 2>&1 | tail -1 >> $O
python3 drive.py level endurance 600 2 2>&1 | tail -2 >> $O
python3 drive.py level desert2 300 2>&1 | tail -1 >> $O
cp /root/harness/client.log /root/harness/runs/final23b.levels.client.log
/root/harness/restart.sh > /root/harness/runs/final23b.restart2 2>&1
python3 drive.py through 0 26 1200 2>&1 | tail -1 >> $O
cp /root/harness/client.log /root/harness/runs/final23b.through.client.log
/root/harness/collect.sh v23b 1 >> $O 2>&1
echo finished >> $O
