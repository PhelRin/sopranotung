#!/bin/bash
# compile sources of the dev worktree (/home/claude/dev) into its own out/ dirs, low priority, without touching the
# tree the game client runs from
R=/home/claude/dev
J=/root/.gradle/caches/modules-2/files-2.1
JU=$J/junit/junit/4.13.2/8ac9e16d933b6fb43bc7f576336b8f4d7eb5ba12/junit-4.13.2.jar:$J/org.hamcrest/hamcrest-core/1.3/42a25dc3219429f0e5d060061f71acb49bf010a0/hamcrest-core-1.3.jar
CP=$R/out/main:$(cat /root/harness/test.cp)
cd $R; mkdir -p out/main out/test
M=(); T=()
for f in "$@"; do case $f in src/test/*) T+=("$f");; *) M+=("$f");; esac; done
JC="nice -n 19 /root/jdk/jdk-25.0.1+8/bin/javac -nowarn -encoding UTF-8 -proc:none --release 25"
[ ${#M[@]} -gt 0 ] && { $JC -cp "$CP" -d out/main "${M[@]}" 2>&1 | grep -v "Picked up\|^Note:" ; [ ${PIPESTATUS[0]} = 0 ] || exit 1; }
[ ${#T[@]} -gt 0 ] && { $JC -cp "$R/out/test:$CP:$JU" -d out/test "${T[@]}" 2>&1 | grep -v "Picked up\|^Note:"; [ ${PIPESTATUS[0]} = 0 ] || exit 1; }
echo compiled
