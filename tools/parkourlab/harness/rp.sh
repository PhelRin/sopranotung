#!/bin/bash
# rp.sh "<src>" "<dest>" "<start state or ->" "<variant or ->" [after] : replay one jump offline (PilotReplay). COURSE env picks the json
SP=/tmp/claude-0/-home-claude/cb579e63-ec3c-5b07-b794-3f646ed8a106/scratchpad
export PARKOURLAB_JSON=${COURSE:-$SP/lab/course.json} PILOT_REPLAY="$1>$2" PILOT_AFTER=${5:-3}
[ "$3" != "-" ] && export PILOT_START="$3"
[ "$4" != "-" ] && export PILOT_VARIANT="$4"
timeout 400 /root/harness/djt.sh baritone.pathing.calc.PilotReplay 2>&1 | grep -E "STDOUT|Exception|FAILURES" | sed 's/.*STDOUT\]: //' | sed 's/Controls\[forward=\([-0-9]*\), left=\([-0-9]*\), jump=\([a-z]*\), sprint=\([a-z]*\), moveYaw=\([-0-9.]*\), viewYaw=[-0-9.E]*\]/f\1 l\2 jump=\3 spr=\4 yaw \5/' | cut -c1-160
