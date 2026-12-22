#!/bin/bash
# rep24.sh: Desert and Snow with their recorded ways, three times each, after the scout was told to leave a recording alone; then
# all fifteen again with nothing remembered (scout.sh g)
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/rep24.txt; : > $O
/root/harness/restart.sh > /root/harness/runs/rep24.restart 2>&1; tail -1 /root/harness/runs/rep24.restart >> $O
cd /root/harness
python3 drive.py cmd "#set chatDebug true"; sleep 1
python3 drive.py level desert 400 3 2>&1 | tail -3 >> $O
python3 drive.py level snow 300 3 2>&1 | tail -3 >> $O
cp client.log runs/rep24.client.log
echo finished >> $O
exec /root/harness/scout.sh g "river 400" "snow 240" "candy 240" "chess 300" "dam 300" "aqua 300" "hell 400" "desert 400" "aqua3water 240" "wheat 600" "chesshard 500" "desert2 700" "endurance 900" "endurance2 900" "chessharder 900"
