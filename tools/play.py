"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The moves made are read back from the app's own save, so a touch that only looks right does not pass.
What stands where is read from what the game tells a screen reader; the one way to fill the board is worked out here again, and it is checked that there is no other.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.gajireon.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="board" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def press(p, done, what, seconds=8):
    """Taps p and waits for done. The emulator now and then loses a tap while the game is still warming up: it is then tapped once more, and that is said."""
    tap(p)
    if not wait(done, seconds): print("a second tap for:", what, flush=True); tap(p)
    check(done, what, seconds)
BULB = "한 칸 채워 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="board" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.gajireon.ui.MainActivity"); began = time.time()
    while "번째 판" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps, and a touch or a save can then come seconds late.
    The game is started once the processors are mostly idle; after `limit` seconds it is started anyway. How idle they were is said either way."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)
settle(); start()



def find(words, xml=None):
    """The middle of the thing on the screen that says exactly these words, or None."""
    m = re.search(rf'(?:text|content-desc)="{re.escape(words)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return ((int(m[1]) + int(m[3])) / 2, (int(m[2]) + int(m[4])) / 2) if m else None
def key(k, xml=None):
    """The middle of the key of the number k."""
    m = re.search(rf'content-desc="숫자 {k}, [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return ((int(m[1]) + int(m[3])) / 2, (int(m[2]) + int(m[4])) / 2) if m else None
def board(xml=None):
    """The board as the screen tells it: its side, and for every cell its number (0 when empty), whether it is given, whether it is told as clashing, its small notes,
    whether it is the chosen one, and its middle. None once the board is done, or while the screen is not all there."""
    xml = xml or screen()
    m = re.search(r'content-desc="\d+번째 판, 가로세로 (\d+)칸, 빈칸 (\d+)개"', xml)
    if not m: return None
    n = int(m[1]); cells = {}
    for k in re.finditer(r'content-desc="(\d+)행 (\d+)열 (?:빈 칸(?:, 작게 ([\d ]+))?|(주어진|적은) (\d)(, 겹침)?)(, 고름)?"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        cells[(int(k[1]) - 1) * n + int(k[2]) - 1] = {"n": int(k[5] or 0), "given": k[4] == "주어진", "clash": bool(k[6]), "notes": [int(x) for x in (k[3] or "").split()], "chosen": bool(k[7]), "at": ((int(k[8]) + int(k[10])) / 2, (int(k[9]) + int(k[11])) / 2)}
    if len(cells) != n * n or sum(1 for c in cells.values() if not c["n"]) != int(m[2]): return None
    return n, [cells[c] for c in range(n * n)]
def peers(n):
    wide, tall = (2 if n == 4 else 3), (3 if n == 9 else 2)
    def box(c): return c // n // tall * (n // wide) + c % n // wide
    return [[p for p in range(n * n) if p != c and (p // n == c // n or p % n == c % n or box(p) == box(c))] for c in range(n * n)]
def fillings(n, held, near, most=2):
    """The ways to fill the board, no more of them than `most`: the empty cell with the fewest numbers still possible is tried first."""
    best, least = -1, n + 1
    for c in range(n * n):
        if held[c]: continue
        can = [k for k in range(1, n + 1) if all(held[p] != k for p in near[c])]
        if len(can) < least: best, least, numbers = c, len(can), can
    if best < 0: return [list(held)]
    found = []
    for k in numbers:
        held[best] = k; found += fillings(n, held, near, most - len(found)); held[best] = 0
        if len(found) >= most: break
    return found
def solved(b, what):
    """The one way to fill the board that is given; it is a failure if there is none or a second one."""
    n, cells = b; ways = fillings(n, [c["n"] if c["given"] else 0 for c in cells], peers(n))
    check(len(ways) == 1, f"{what}: the {sum(1 for c in cells if c['given'])} given numbers of the {n} by {n} board leave exactly one way to fill it, as counted here")
    return ways[0]
def put(cell, k, b):
    """Chooses a cell and presses the key of a number."""
    tap(b[1][cell]["at"]); tap(key(k))

shot("1-start")
b = wait(board, 10); check(b is not None, "the board tells a screen reader what stands in every cell")
n, cells = b; first = [c["n"] for c in cells]
check(n == 4 and sum(1 for c in cells if c["given"]) == 8 and all(c["given"] == bool(c["n"]) for c in cells), "the first board is four by four with eight numbers given")
sol = solved(b, "board 1"); empty = [c for c in range(n * n) if not cells[c]["given"]]; near = peers(n)
a = empty[0]
tap(cells[a]["at"]); check(lambda: (lambda x: x and x[1][a]["chosen"] and sum(1 for c in x[1] if c["chosen"]) == 1)(board()), f"a tap on the empty cell of row {a // n + 1}, column {a % n + 1} chooses it, and it alone", 8)
tap(key(sol[a]))
check(lambda: steps() == [f"{a}={sol[a]}"], f"the key {sol[a]} wrote that number there, and it was written down", 10)
check(lambda: (lambda x: x and x[1][a]["n"] == sol[a] and not x[1][a]["given"] and not any(c["clash"] for c in x[1]))(board()), "the cell is told as holding it, written and not given, and nothing clashes", 8)
# A number that stands in the row, column or box already: every cell there that holds it is told as clashing, and the game says so.
e = next(c for c in empty[1:] if any(first[p] for p in near[c])); twin = next(p for p in near[e] if first[p]); w = first[twin]
held = list(first); held[a] = sol[a]; twice = {e} | {p for p in near[e] if held[p] == w}
put(e, w, b)
check(lambda: steps() == [f"{a}={sol[a]}", f"{e}={w}"], f"a second {w} was written in row {e // n + 1}, column {e % n + 1}", 10)
xml = screen(); x = board(xml)
check(x is not None and {i for i, c in enumerate(x[1]) if c["clash"]} == twice and "같은 숫자가 겹친 칸이 있어요" in xml, f"the {len(twice)} cells that hold it within sight of one another are told as clashing, and the game says that numbers clash")
shot("2-clash")
press(again, lambda: steps() == [f"{a}={sol[a]}"], "the button took the second number back")
check(lambda: (lambda x: x and not x[1][e]["n"] and not any(c["clash"] for c in x[1]))(board()), "and nothing clashes any more", 8)
# The key of the number that stands in the chosen cell takes it away again.
put(a, sol[a], b); check(lambda: steps() == [f"{a}={sol[a]}", f"{a}=0"] and (lambda x: x and not x[1][a]["n"])(board()), "pressing the key of the number that stands there emptied the cell", 10)
press(again, lambda: steps() == [f"{a}={sol[a]}"], "and the button brought the number back")
# Small notes.
tap(find("작게 적기 켜기")); tap(cells[e]["at"]); xml = screen(); tap(key(1, xml)); tap(key(2, xml))
check(lambda: steps() == [f"{a}={sol[a]}", f"{e}~1", f"{e}~2"] and (lambda x: x and x[1][e]["notes"] == [1, 2] and not x[1][e]["n"])(board()), "with the pencil on, the keys 1 and 2 noted both small in the cell and left it empty", 10)
shot("notes"); tap(find("작게 적기 끄기"))
start(); check(lambda: steps() == [f"{a}={sol[a]}", f"{e}~1", f"{e}~2"] and (lambda x: x and x[1][a]["n"] == sol[a] and x[1][e]["notes"] == [1, 2])(board()), "the number and the notes are there again after a restart", 10)
b = board(); tap(b[1][e]["at"]); tap(find("고른 칸 지우기"))
check(lambda: (lambda x: x and x[1][e]["notes"] == [])(board()) and steps() == [f"{a}={sol[a]}", f"{e}~1", f"{e}~2", f"{e}=0"], "the rubber took both notes of the chosen cell away as one move", 10)
# The rest by the way worked out here, cell by cell.
for i, c in enumerate(empty[1:]):
    b = board()
    if b is None: break
    put(c, sol[c], b)
    if i == 2: shot("2-filling")
check(lambda: "다음 판으로" in screen() and "가지런히 채웠어요" in screen(), "every cell holds the number worked out here: the board is done, and the game says so", 12)
done = [s for s in steps() if "=" in s and not s.endswith("=0")]; check({int(s.split("=")[0]): int(s.split("=")[1]) for s in done} == {c: sol[c] for c in empty}, "and what was written down is that way of filling it")
time.sleep(2); shot("3-done")
tap(find("다음 판으로")); time.sleep(1.5); check(lambda: number() == 2, "the next board came")
def helped(times, what):
    """Presses help so many times, each press waiting for its number to be written down. Stops when the board is done."""
    for k in range(times):
        if "다음 판으로" in screen(): return k
        m = len(steps()); press(bulb, lambda: len(steps()) > m or "다음 판으로" in screen(), f"{what}: help filled cell {k + 1}", 10)
    return times

for number_, side in ((2, 4), (5, 6), (9, 6), (15, 9), (22, 9), (30, 9)):
    start(number_); b = wait(board, 10); check(b is not None and b[0] == side, f"board {number_} is {side} by {side}")
    # Eight numbers by help, or on the smallest boards all but two of them: the last one would end the board.
    sol = solved(b, f"board {number_}"); many = min(8, sum(1 for c in b[1] if not c["given"]) - 2); helped(many, f"board {number_}"); time.sleep(.8)
    x = board(); check(x is not None and sum(1 for c in x[1] if c["n"] and not c["given"]) == many and all(c["n"] in (0, sol[i]) for i, c in enumerate(x[1])), f"help wrote {many} numbers on board {number_}, each the one worked out here")
    shot(f"board-{number_:02d}")
# Help alone fills a board.
start(3); made = helped(30, "board 3")
check(lambda: "다음 판으로" in screen() and "가지런히 채웠어요" in screen(), f"help alone filled board 3 in {made} presses", 10)
time.sleep(2); shot("board-03-done")
start(14); tap(find("다 채운 판 보기")); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(21); shot(f"size-{size}")
    w, h = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * w, y * h))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 60 --pct-motion 30 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse"); sh("input keyevent 4")  # the monkey sometimes leaves the shade of the system, or a dialog opened from it, over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Gajireon:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.gajireon/.ui.MainActivity")
check(lambda: "com.jeiel85.gajireon/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(6); shot("5-release")
