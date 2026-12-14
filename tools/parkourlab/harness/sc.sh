#!/bin/bash
# sc.sh <sections> <outfile> : the scorecard for those sections, exact aim, traces of failed jumps. OLD=1 for the main tree's build
SP=/tmp/claude-0/-home-claude/cb579e63-ec3c-5b07-b794-3f646ed8a106/scratchpad
export PARKOURLAB_JSON=${COURSE:-$SP/lab/course.json} PARKOURLAB_SECTIONS=$1 PARKOURLAB_WARM_MS=${WARM:-20000} SCORECARD_EXACT=1 SCORECARD_TRACE=1
[ -n "$FALL" ] && export PARKOURLAB_MAX_FALL=$FALL
timeout 3000 /root/harness/djt.sh baritone.pathing.calc.ParkourLabScorecard > $2.raw 2>&1
sed 's/.*STDOUT\]: //' $2.raw | grep -v "movements considered\|Open set size\|PathNode map size\|nodes per second\|^ALTO CLEF\|Picked up" > $2
grep -E "^\| [0-9]|^OK|^Tests run" $2 | cut -c1-420
