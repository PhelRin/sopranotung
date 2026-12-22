#!/bin/bash
# scoutall.sh TAG [env...]: every level scouted offline, one after the other. /tmp/s.TAG.<level>.txt
T0=$1; shift; rm -f /tmp/s.$T0.*
for l in ${LV:-river snow candy chess dam aqua hell desert aqua3water chesshard endurance endurance2 wheat desert2 chessharder}; do T=300 /home/claude/work/scout.sh $l SCOUT_MS=200000 SOPRANO_SCOUT_LOG=1 "$@" > /tmp/s.$T0.$l.txt 2>&1; done; echo done > /tmp/s.$T0.done
