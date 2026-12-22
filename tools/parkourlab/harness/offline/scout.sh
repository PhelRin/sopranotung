#!/bin/bash
# scout.sh <level> [env...]: ScoutDebug on a level (classes of /home/claude/dev/out)
L=$1; shift
env SCOUT_JSON=/home/claude/work/gen/levels/$L.json "$@" timeout ${T:-900} /root/harness/djt.sh baritone.pathing.calc.ScoutDebug -Xmx2500m 2>&1 | grep -v "Picked up\|WARNING\|^$" | sed 's/^\[.*STDOUT\]: //' | grep "SCOUT\|\[scout\]\|Exception\|at baritone\|Error"
