#!/usr/bin/env python3
"""lvcp.py level cp timeout: a level from one of its checkpoints (the Lab's level/<name>/cp/<n>), then #goto its finish"""
import sys, time, re, json
import drive as d
lv, cp, t = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
d.cmd("#stop")
off = d.log_size()
d.cmd("/function parkourlab:level/%s" % lv); time.sleep(2.5)
txt = d.log_since(off)
m = re.search(r"The finish is at (-?\d+) (-?\d+) (-?\d+)", txt)
d.cmd("/function parkourlab:level/%s/cp/%d" % (lv, cp)); time.sleep(2.5)
off = d.log_size()
d.cmd("#goto %s %s %s" % m.groups())
t0 = time.time(); best = cp; falls = 0; done = False
while time.time() - t0 < t:
    time.sleep(2)
    txt = d.log_since(off)
    for c in re.finditer(r"checkpoint (\d+) of (\d+) at (\d+)s, falls so far (\d+)", txt):
        best = max(best, int(c.group(1))); falls = int(c.group(4))
    if "done! In" in txt:
        done = True; break
txt = d.log_since(off)
print(json.dumps({"level": lv, "from": cp, "done": done, "cp": best, "falls": falls, "s": round(time.time() - t0), "stepped off": txt.count("stepping off to be put back")}))
