#!/bin/bash
# fin27b.sh TAG: slime first, the Lab in one go, then the fifteen twice
T=$1; O=/root/harness/runs/final27.$T.txt; : > $O
P="/root/harness/pristine/Parkour Lab/baritone/minecraft/overworld_384/routes.json"; cp /root/harness/pristine/routes.v23.json "$P"; chmod 644 "$P"
REC=true /root/harness/scout.sh ${T}s "river 200" "river 200" "river 200" "river 200" "river 200"
cd /root/harness; ./restart.sh > runs/final27.restart 2>&1; tail -1 runs/final27.restart >> $O
python3 drive.py cmd "#set chatDebug true"; sleep 1; python3 drive.py cmd "#set useRecordings true"; sleep 1
python3 drive.py through 0 27 1200 2>&1 | tail -1 >> $O
REC=true ./blind25.sh ${T}k
REC=false ./blind25.sh ${T}n
echo finished >> $O
