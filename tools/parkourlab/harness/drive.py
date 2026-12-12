#!/usr/bin/env python3
"""Parkour harness: drives the dev client (client.sh) on DISPLAY :99 through xdotool and reads its log.

It types into chat like a player, so the bot runs exactly as it does in game. Results come from the Lab's own chat lines
("Section done", a level's "checkpoint N of M" and "done!"). PARKOURLAB_JSON points at gen.py's course.json.

  drive.py cmd "<chat text>"              type a chat line (a command or #command)
  drive.py section N [timeout_s] [runs]    from checkpoint N, #goto checkpoint N+1, wait for "Section done", report
  drive.py course FIRST LAST [timeout_s]   every section from FIRST to LAST once
  drive.py level NAME [timeout_s] [runs]   one of the recorded levels (parkourlab:level/NAME), #goto its finish
  drive.py shot out.png                    screenshot of the game window
"""
import json, os, re, subprocess, sys, time

ENV = dict(os.environ, DISPLAY=":99")
REPO = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
LOG = os.environ.get("HLOG", os.path.join(REPO, "fabric", "run", "client", "logs", "latest.log"))
COURSE = os.environ.get("PARKOURLAB_JSON", "course.json")  # tools/parkourlab/gen.py writes it


def x(*a):
    return subprocess.run(["xdotool", *a], env=ENV, capture_output=True, text=True).stdout.strip()


def window():
    for name in ("Minecraft", "minecraft"):
        w = x("search", "--name", name)
        if w:
            return w.split()[0]
    return None


def cmd(text):
    w = window()
    if w:
        x("windowactivate", "--sync", w)
    x("key", "t")
    time.sleep(0.4)
    x("type", "--delay", "15", text)
    time.sleep(0.1)
    x("key", "Return")
    time.sleep(0.3)


def log_size():
    try:
        return os.path.getsize(LOG)
    except OSError:
        return 0


def log_since(off):
    with open(LOG, "rb") as f:
        if os.path.getsize(LOG) < off:
            off = 0  # the game started a new log (it does at midnight): everything in it is new
        f.seek(off)
        return f.read().decode("utf-8", "replace")


def cps():
    c = json.load(open(COURSE))
    return {cp["id"]: (cp["x"], cp["y"], cp["z"]) for cp in c["checkpoints"]}


def section(n, timeout, runs):
    cp = cps()
    tx, ty, tz = cp[n + 1]
    results = []
    for r in range(runs):
        cmd("#stop")
        time.sleep(0.5)
        cmd("/function parkourlab:cp/%d" % n)
        time.sleep(2.0)
        off = log_size()
        cmd("#goto %d %d %d" % (tx, ty, tz))
        t0 = time.time()
        res = None
        while time.time() - t0 < timeout:
            time.sleep(1.0)
            m = re.search(r"Section done: checkpoint (\d+) in ([\d.]+)s \((\d+) ticks\), falls this section: (\d+)", log_since(off))
            if m and int(m.group(1)) == n + 1:
                res = {"run": r, "ok": True, "s": float(m.group(2)), "falls": int(m.group(4))}
                break
        if res is None:
            res = {"run": r, "ok": False, "s": timeout}
        results.append(res)
        print(json.dumps(res), flush=True)
    cmd("#stop")
    return results


def level(name, timeout, runs):
    results = []
    for r in range(runs):
        cmd("#stop")
        time.sleep(0.5)
        off = log_size()
        cmd("/function parkourlab:level/%s" % name)
        time.sleep(2.5)
        m = re.search(r"The finish is at (-?\d+) (-?\d+) (-?\d+)", log_since(off))
        if not m:
            print(json.dumps({"run": r, "error": "no finish in chat"}), flush=True)
            continue
        off = log_size()
        cmd("#goto %s %s %s" % m.groups())
        t0 = time.time()
        best, total, done, falls = 0, None, False, 0
        while time.time() - t0 < timeout:
            time.sleep(2.0)
            txt = log_since(off)
            for c in re.finditer(r"checkpoint (\d+) of (\d+) at (\d+)s, falls so far (\d+)", txt):
                best, total, falls = max(best, int(c.group(1))), int(c.group(2)), int(c.group(4))
            d = re.search(r"done! In (\d+)s with (\d+) falls", txt)
            if d:
                done, falls = True, int(d.group(2))
                break
        res = {"run": r, "level": name, "done": done, "cp": best, "of": total, "falls": falls, "s": round(time.time() - t0)}
        results.append(res)
        print(json.dumps(res), flush=True)
    cmd("#stop")
    return results


def course(first, last, timeout):
    out = []
    for n in range(first, last + 1):
        out += section(n, timeout, 1)
    return out


if __name__ == "__main__":
    if sys.argv[1] == "cmd":
        cmd(sys.argv[2])
    elif sys.argv[1] == "section":
        section(int(sys.argv[2]), float(sys.argv[3]) if len(sys.argv) > 3 else 180, int(sys.argv[4]) if len(sys.argv) > 4 else 1)
    elif sys.argv[1] == "course":
        course(int(sys.argv[2]), int(sys.argv[3]), float(sys.argv[4]) if len(sys.argv) > 4 else 180)
    elif sys.argv[1] == "level":
        level(sys.argv[2], float(sys.argv[3]) if len(sys.argv) > 3 else 600, int(sys.argv[4]) if len(sys.argv) > 4 else 1)
    elif sys.argv[1] == "shot":
        subprocess.run(["import", "-window", "root", sys.argv[2]], env=ENV)
