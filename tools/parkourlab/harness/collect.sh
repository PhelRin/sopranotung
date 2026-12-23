#!/bin/bash
# collect.sh <tag> <n>: n whole-course runs, each from pristine routes; results and jump traces kept per run
tag=$1; n=${2:-3}
mkdir -p /root/harness/runs
for i in $(seq 1 $n); do
  [ "$i" = 1 ] && [ -n "$SKIP_FIRST_RESTART" ] || /root/harness/restart.sh > /root/harness/runs/$tag.$i.restart 2>&1
  python3 /root/harness/drive.py course 0 26 300 > /root/harness/runs/$tag.$i.txt 2>&1
  cp /root/harness/client.log /root/harness/runs/$tag.$i.client.log
  cp /home/claude/sopranotung/fabric/run/client/logs/latest.log /root/harness/runs/$tag.$i.latest.log
  echo "run $i: $(python3 -c "
import json,sys
r=[json.loads(l) for l in open('/root/harness/runs/$tag.$i.txt') if l.startswith('{')]
print(len(r),'sections', round(sum(x['s'] for x in r)),'s', sum(x.get('falls',0) for x in r),'falls; falls in', [(i+1,x.get('falls',0)) for i,x in enumerate(r) if x.get('falls',0) or not x['ok']], 'slow', [(i+1,round(x['s'])) for i,x in enumerate(r) if x['s']>30])
")"
done
