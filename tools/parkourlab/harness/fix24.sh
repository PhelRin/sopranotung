#!/bin/bash
# fix24.sh: the put back rule by patch: the maps that rule touched, with nothing remembered, then older ones with their routes
/root/harness/blind.sh b "river 180" "candy 180" "chess 120" "dam 120" "snow 200" "desert 240"
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/fix24.txt; : > $O
/root/harness/restart.sh | tail -1 >> $O
cd /root/harness
for l in "desert 200" "candy 120" "river 120" "hell 200" "dam 200" "wheat 150"; do set -- $l; python3 drive.py level $1 $2 2>&1 | tail -1 >> $O; done
cp client.log runs/fix24.client.log
echo finished >> $O
