#!/bin/bash
# the dev client on a virtual display (Xvfb :99), for drive.py. needs Xvfb, mesa's GL and lavapipe Vulkan (26.3 picks
# whichever works), xdotool, and JAVA_HOME pointing at a JDK 25.
#   client.sh "-PhWorld=Parkour Lab"      starts straight into that world (from fabric/run/client/saves)
# REPO is the checkout to run (default: the one this script is in), so an older build can be run against the same world
export DISPLAY=:99 XDG_RUNTIME_DIR=${XDG_RUNTIME_DIR:-/tmp/xdg}
mkdir -p "$XDG_RUNTIME_DIR" && chmod 700 "$XDG_RUNTIME_DIR"
HERE=$(cd "$(dirname "$0")" && pwd)
REPO=${REPO:-$(cd "$HERE/../../.." && pwd)}
pgrep -x Xvfb >/dev/null || (Xvfb :99 -screen 0 1280x720x24 +extension GLX +render -nolisten tcp >/tmp/xvfb.log 2>&1 &)
sleep 1
export PATH=$JAVA_HOME/bin:$PATH
cd "$REPO"
exec ./gradlew -I "$HERE/init.gradle" -Dorg.gradle.jvmargs=-Xmx1g --max-workers=1 :fabric:runClient "$@"
