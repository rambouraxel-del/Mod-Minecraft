#!/usr/bin/env python3
"""In-game Triceratops AI scenarios on a dedicated server (no client needed).

Run from the project root with Java 25:
  python3 scripts/triceratops_scenarios.py

It starts `./gradlew runServer` on a superflat test world (run/triceratops-test-world,
recreated on each run), drives /triceratops commands through the console, waits for log
markers, restarts once to check save/reload, and prints a PASS/FAIL report. Logs are kept
in run/triceratops-scenarios.log.
"""
from __future__ import annotations

import argparse
import queue
import re
import shutil
import subprocess
import sys
import threading
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RUN = ROOT / "run"
WORLD = "triceratops-test-world"
READY = re.compile(r"Done \([\d.,]+s\)! For help")
LOG_FILE = RUN / "triceratops-scenarios.log"
HERD_RE = re.compile(r"Herd\[(\w+) males=(\d+) females=(\d+) dominant=([\w-]+)\]")


class Server:
    def __init__(self, command: list[str]):
        self.lines: list[str] = []
        self.q: queue.Queue[str] = queue.Queue()
        self.log = LOG_FILE.open("a", encoding="utf-8")
        self.p = subprocess.Popen(command, cwd=ROOT, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                  stderr=subprocess.STDOUT, text=True, bufsize=1)
        threading.Thread(target=self._read, daemon=True).start()

    def _read(self) -> None:
        assert self.p.stdout
        for line in self.p.stdout:
            self.log.write(line)
            self.log.flush()
            self.lines.append(line)
            self.q.put(line)

    def mark(self) -> int:
        return len(self.lines)

    def send(self, cmd: str) -> None:
        assert self.p.stdin
        self.p.stdin.write(cmd + "\n")
        self.p.stdin.flush()

    def wait(self, pattern: str, timeout: float, since: int = 0) -> re.Match | None:
        rx = re.compile(pattern)
        end = time.time() + timeout
        while time.time() < end:
            for line in self.lines[since:]:
                m = rx.search(line)
                if m:
                    return m
            if self.p.poll() is not None:
                return None
            time.sleep(0.5)
        return None

    def run(self, cmd: str, pattern: str, timeout: float = 20) -> re.Match | None:
        start = self.mark()
        self.send(cmd)
        return self.wait(pattern, timeout, start)

    def stop(self) -> None:
        self.send("stop")
        try:
            self.p.wait(timeout=120)
        except subprocess.TimeoutExpired:
            self.p.kill()
        self.log.close()


def herds(server: Server) -> list[tuple[str, int, int, str]]:
    start = server.mark()
    server.send("triceratops herds")
    m = server.wait(r"\[Triceratops\] Herds: \d+.*", 15, start)
    return [(h[0], int(h[1]), int(h[2]), h[3]) for h in HERD_RE.findall(m.group(0))] if m else []


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--command", default="./gradlew runServer --no-daemon -q")
    args = ap.parse_args()
    RUN.mkdir(exist_ok=True)
    LOG_FILE.write_text("")
    (RUN / "eula.txt").write_text("eula=true\n")
    props = {
        "level-name": WORLD, "level-seed": "42", "level-type": "minecraft:flat", "online-mode": "false",
        "server-ip": "127.0.0.1", "server-port": "33490", "spawn-protection": "0", "spawn-monsters": "false",
        "difficulty": "normal", "view-distance": "4", "simulation-distance": "4",
        "pause-when-empty-seconds": "-1",
    }
    (RUN / "server.properties").write_text("".join(f"{k}={v}\n" for k, v in props.items()))
    shutil.rmtree(RUN / WORLD, ignore_errors=True)
    results: list[tuple[str, bool, str]] = []

    def record(name: str, ok: bool, detail: str = "") -> None:
        results.append((name, ok, detail))
        print(("PASS " if ok else "FAIL ") + name + (f" — {detail}" if detail else ""), flush=True)

    cmd = args.command.split()
    s = Server(cmd)
    if not s.wait(READY.pattern, 600):
        print("Server did not start; see", LOG_FILE)
        return 2
    for c in ["gamerule doDaylightCycle false", "time set day", "gamerule doMobSpawning false",
              "forceload add -48 -48 48 48", "forceload add 152 -16 216 16", "triceratops debug on"]:
        s.send(c)
    time.sleep(3)
    # A pond west of the herd area for drinking.
    s.send("fill -30 -61 -6 -20 -61 6 minecraft:water")

    # --- 1. Herd formation and dispersal -------------------------------------------------
    s.run("execute positioned 0 -60 0 run triceratops group 5 7", r"Spawned 5 males and 7 females", 20)
    time.sleep(25)
    hs = herds(s)
    sizes_ok = bool(hs) and all(m <= 3 and f <= 5 for _, m, f, _ in hs)
    dominants_ok = all((d != "-") == (m > 0) for _, m, _, d in hs)
    members = sum(m + f for _, m, f, _ in hs)
    record("herd formation: composition within 1-3 males / <=5 females", sizes_ok, str(hs))
    record("herd formation: one dominant per herd with males", dominants_ok)
    record("herd formation: adults grouped", members >= 8, f"{members}/12 in herds")
    before_reload = sorted((m, f) for _, m, f, _ in hs)

    # --- 2. Dominance: challenge chances and a duel ----------------------------------------
    m = s.run("execute positioned 0 -60 0 run triceratops challenge", r"challenge roll (.*)", 15)
    record("challenge roll runs for subordinates", bool(m), m.group(1).strip() if m else "no output")
    dm = s.run("execute positioned 0 -60 0 run triceratops duel", r"challenge: \w+ \(\w+\) challenges dominant", 15)
    record("duel starts", bool(dm))
    res = s.wait(r"\[Triceratops\] duel in Herd\[.*winner=(\w+) loser=(\w+) \(loser health ([\d.]+)\)", 90, s.mark() - 50)
    record("duel ends with a winner, loser alive", bool(res) and float(res.group(3)) >= 1.0,
           res.group(0).split("] ", 1)[-1] if res else "no result in 90 s")
    if res:
        loser_hp = float(res.group(3))
        record("loser stopped near the 20% surrender threshold", loser_hp <= 0.2 * 80 + 8, f"loser HP {loser_hp}")
    # Severely hurt dominant: chance should rise to ~35% (modulated by challenger state/odds).
    s.send("execute positioned 0 -60 0 run triceratops info")
    time.sleep(2)

    # --- 3. Predators: lone hurt adult, then a herd ----------------------------------------
    s.run("execute positioned 180 -60 0 run triceratops spawn female 1", r"Spawned 1 female", 15)
    time.sleep(3)
    s.send("execute positioned 180 -60 0 run triceratops wound severe")
    time.sleep(1)
    start = s.mark()
    s.send("execute positioned 180 -60 0 run triceratops predator zombie 3")
    flee = s.wait(r"threat=[\d.]+ allies=0\.00 health=0\.\d+ -> FLEE", 30, start)
    record("lone severely hurt adult flees 3 zombies", bool(flee), flee.group(0) if flee else "")
    start = s.mark()
    s.send("execute positioned 0 -60 0 run triceratops predator ravager 1")
    fight = s.wait(r"allies=[1-9][\d.]* health=[\d.]+ -> FIGHT", 30, start)
    record("herd defends against a ravager", bool(fight), fight.group(0) if fight else "")
    time.sleep(40)
    s.send("kill @e[type=minecraft:ravager]")
    s.send("kill @e[type=minecraft:zombie]")
    time.sleep(2)
    hs_after = herds(s)
    s.send("save-all flush")
    time.sleep(3)
    s.stop()

    # --- 4. Save / reload ------------------------------------------------------------------
    s2 = Server(cmd)
    if not s2.wait(READY.pattern, 600):
        record("reload: server restarts", False)
    else:
        s2.send("forceload add -48 -48 48 48")
        time.sleep(8)
        hs2 = herds(s2)
        a = sorted((m, f) for _, m, f, _ in hs_after)
        b = sorted((m, f) for _, m, f, _ in hs2)
        record("reload: herds and dominants restored", a == b and all((d != "-") == (m > 0) for _, m, _, d in hs2),
               f"before {a} after {b}")
        # --- 5. Load: several herds ---------------------------------------------------------
        for i, x in enumerate(range(-40, 41, 40)):
            for z in (-40, 40):
                s2.send(f"execute positioned {x} -60 {z} run triceratops group 3 5")
        time.sleep(30)
        m = s2.run("tick query", r"(Average time per tick|Server is running).*", 15)
        tail = "".join(s2.lines[-8:])
        mspt = re.search(r"Average time per tick: ([\d.]+)ms", tail)
        record("load: ~50 adults, tick time measured", bool(mspt), (mspt.group(0) if mspt else tail.strip()[-200:]))
        s2.stop()
    passed = sum(ok for _, ok, _ in results)
    print(f"\n{passed}/{len(results)} checks passed. Log: {LOG_FILE}")
    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())
