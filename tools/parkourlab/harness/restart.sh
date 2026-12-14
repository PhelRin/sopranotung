#!/bin/bash
# restart.sh [repo dir]: stop the dev client, put the pristine routes back, start it again and wait until chat works
R=/home/claude/sopranotung
P=$(ps -eo pid,args | grep "[K]notClient" | awk '{print $1}')
[ -n "$P" ] && { kill $P; while kill -0 $P 2>/dev/null; do sleep 1; done; }
cp "/root/harness/pristine/Parkour Lab/baritone/minecraft/overworld_384/routes.json" "$R/fabric/run/client/saves/Parkour Lab/baritone/minecraft/overworld_384/routes.json"
[ -f /root/harness/client.log ] && cp /root/harness/client.log /root/harness/runs/prev.$(date +%H%M%S).client.log
rm -f $R/fabric/run/client/logs/latest.log
(GDIR=${1:-$R} setsid nohup /root/harness/client.sh "-PhWorld=Parkour Lab" > /root/harness/client.log 2>&1 &)
L=$R/fabric/run/client/logs/latest.log
for i in $(seq 1 400); do
  [ -f $L ] && grep -qE "logged in with entity id" $L && break
  grep -q "BUILD FAILED" /root/harness/client.log && { echo "BUILD FAILED"; grep -B2 -A12 "error:\|BUILD FAILED" /root/harness/client.log | head -40; exit 1; }
  sleep 3
done
sleep 8
for try in 1 2 3; do
  python3 /root/harness/drive.py cmd "/function parkourlab:cp/0"; sleep 2
  grep -q "Running function parkourlab:cp/0" $L && { echo "ready ($(grep -o 'ALTO CLEF: build [^ ]*' $L | head -1))"; exit 0; }
  DISPLAY=:99 xdotool key Escape; sleep 1
  DISPLAY=:99 xdotool mousemove 792 463 click 1; sleep 1
done
echo "chat not working"; exit 2
