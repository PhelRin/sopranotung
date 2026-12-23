#!/bin/bash
# wet26.sh: the levels with water in them, a few times each, then section 25. results in runs/wet26.txt
echo $$ > /root/harness/runs/regression.pid
O=/root/harness/runs/wet26.txt; : > $O; cd /root/harness
./restart.sh > runs/wet26.restart 2>&1; tail -1 runs/wet26.restart >> $O; python3 drive.py cmd "#set chatDebug true"; sleep 1
python3 drive.py level aqua3water 120 10 2>&1 | grep level >> $O
python3 drive.py level desert 200 3 2>&1 | grep level >> $O
python3 drive.py section 24 120 3 2>&1 | grep '"s"' >> $O
cp client.log runs/wet26.client.log; echo finished >> $O
