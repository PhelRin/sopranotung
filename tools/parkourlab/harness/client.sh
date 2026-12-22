#!/bin/bash
# start the dev client on display :99 (Xvfb), logging to /root/harness/client.log
export SOPRANO_TIME_LOG=1 SOPRANO_NEO_LOG=1 ${GUIDELOG:+SOPRANO_GUIDE_LOG=1} ${LEAPDBG:+SOPRANO_LEAP_DEBUG=1} ${FLOORLOG:+SOPRANO_FLOOR_LOG=1} ${ANODE:+SOPRANO_ASTAR_NODE=$ANODE} ${SIMDBG:+TUNGSTEN_SIM_DEBUG=1} ${SPRINTLOG:+SOPRANO_SPRINT_LOG=1} DISPLAY=:99 XDG_RUNTIME_DIR=/tmp/xdg
pgrep -x Xvfb >/dev/null || (Xvfb :99 -screen 0 1280x720x24 +extension GLX +render -nolisten tcp >/root/harness/xvfb.log 2>&1 &)
sleep 1
export JAVA_HOME=/root/jdk/jdk-25.0.1+8 PATH=/root/jdk/jdk-25.0.1+8/bin:$PATH
cd ${GDIR:-/home/claude/sopranotung}
exec ./gradlew -I /root/harness/init.gradle -Dorg.gradle.jvmargs=-Xmx1g --max-workers=1 :fabric:runClient "$@"
