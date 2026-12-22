#!/bin/bash
# three.sh: the levels with the most falls, three passes with nothing remembered, the game started afresh before each
for i in ${2:-1 2 3}; do /root/harness/scout.sh ${1:-h}$i "aqua3water 240" "river 400" "endurance2 900"; done
