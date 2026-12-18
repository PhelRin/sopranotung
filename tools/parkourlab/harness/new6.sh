#!/bin/bash
# new6.sh TAG: the six levels recorded on 17 Dec, one go each, results in runs/new6.TAG.txt
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/new6.$1.txt; : > $O
:
cd /root/harness
for l in "endurance2 700" "desert2 300" "aqua3water 200" "wheat 200" "river 150" "snow 200"; do set -- $l; python3 drive.py level $1 $2 2>&1 | tail -1 >> $O; done
cp /root/harness/client.log ${O%.txt}.client.log
echo finished >> $O
