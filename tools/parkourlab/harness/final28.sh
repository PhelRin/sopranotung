#!/bin/bash
# final28.sh TAG: the Lab in one go and section by section, the fifteen levels as maps nobody's recorded and then with their
# recordings, a fall back to the start every time, and the same glass (section 28) after dying on it
T=$1; O=/root/harness/runs/final28.$T.txt; : > $O
P="/root/harness/pristine/Parkour Lab/baritone/minecraft/overworld_384/routes.json"; cp /root/harness/pristine/routes.v23.json "$P"; chmod 644 "$P"
cd /root/harness; ./restart.sh > runs/final28.restart 2>&1; tail -1 runs/final28.restart >> $O
python3 drive.py cmd "#set chatDebug true"; sleep 1; python3 drive.py cmd "#set useRecordings false"; sleep 1
python3 drive.py through 0 28 1200 2>&1 | tail -1 >> $O
REC=false ./blind25.sh ${T}n
REC=true ./blind25.sh ${T}k
./same28.sh ${T}s
./collect.sh v28 1 >> $O 2>&1
echo finished >> $O
