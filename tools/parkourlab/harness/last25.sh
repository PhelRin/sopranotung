#!/bin/bash
# last25.sh: all fifteen levels and the Lab's 26 sections, nothing remembered
/root/harness/blind25.sh F
echo $$ > /root/harness/runs/regression.pid
P="/root/harness/pristine/Parkour Lab/baritone/minecraft/overworld_384/routes.json"; F=/root/harness/pristine/routes.v23.json
trap 'cp $F "$P"; chmod 644 "$P"' EXIT
echo '{"trails":[],"learned":[],"jumps":{}}' > "$P"
/root/harness/collect.sh v25c 1 > /root/harness/runs/last25.txt 2>&1
echo finished >> /root/harness/runs/last25.txt
