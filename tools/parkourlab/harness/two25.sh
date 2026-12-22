#!/bin/bash
# two25.sh TAG...: blind25.sh once for each tag
for t in "$@"; do /root/harness/blind25.sh $t; done
