#!/bin/bash
# run one JUnit class against the dev worktree's out/ classes (over the main tree's build), low priority
R=/home/claude/dev
J=/root/.gradle/caches/modules-2/files-2.1
JU=$J/junit/junit/4.13.2/8ac9e16d933b6fb43bc7f576336b8f4d7eb5ba12/junit-4.13.2.jar:$J/org.hamcrest/hamcrest-core/1.3/42a25dc3219429f0e5d060061f71acb49bf010a0/hamcrest-core-1.3.jar
if [ -n "$OLD" ]; then CP=$R/out/test:/root/harness/oldclasses:$(cat /root/harness/test.cp):$JU; else CP=$R/out/test:$R/out/main:$(cat /root/harness/test.cp):$JU; fi
mkdir -p /tmp/jtcwd && cd /tmp/jtcwd
exec nice -n 19 /root/jdk/jdk-25.0.1+8/bin/java ${2:--Xmx1500m} -Dfile.encoding=UTF-8 --enable-native-access=ALL-UNNAMED -cp "$CP" org.junit.runner.JUnitCore "$1"
