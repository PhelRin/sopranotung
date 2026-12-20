#!/usr/bin/env python3
"""repro.py: the user's sequence: in the air over the level, then the level started over, then #goto. args: timeout"""
import sys, time, re, json
import drive as d
t = int(sys.argv[1]) if len(sys.argv) > 1 else 300
d.cmd("#stop")
d.cmd("/function parkourlab:level/chessharder"); time.sleep(2)
off = d.log_size()
d.cmd("/tp @s 1125 140 1220")
time.sleep(3.2)
d.cmd("/function parkourlab:level/chessharder")
time.sleep(2.5)
txt = d.log_since(off)
print([l[-140:] for l in txt.split("\n") if "put us back" in l])
m = re.search(r"The finish is at (-?\d+) (-?\d+) (-?\d+)", txt)
off = d.log_size()
d.cmd("#goto %s %s %s" % m.groups())
t0 = time.time(); best = 0; falls = 0; done = False
while time.time() - t0 < t:
    time.sleep(2)
    txt = d.log_since(off)
    for c in re.finditer(r"checkpoint (\d+) of (\d+) at (\d+)s, falls so far (\d+)", txt):
        best = max(best, int(c.group(1))); falls = int(c.group(4))
    if "done! In" in txt:
        done = True; break
txt = d.log_since(off)
print(json.dumps({"done": done, "cp": best, "falls": falls, "s": round(time.time() - t0), "stepped off": txt.count("stepping off to be put back")}))
