"""Plays the music box by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
Pins are set by tapping where a step and a note cross: the places are worked out from where the paper is on the screen, the way ui/Draw.kt's Sheet does it.
What the box holds is read from what the screen tells a screen reader ("종이 2: 핀 3개") and, in the debug build, from the app's own save.
Whether it sounds cannot be heard from here: the script checks that the app has a sound track going while it plays (dumpsys audio) and none once it has stopped,
and that the paper moves while it plays (two screenshots differ) and stands when it does not.
"""
import re, subprocess, sys, time
import xml.etree.ElementTree as ET
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.oreugol.debug"
OUT.mkdir(parents=True, exist_ok=True)
# As in ui/Draw.kt, in dp: the comb's height, a step's height, the margin with the beats' numbers, the margin on the other side; and where the paper rests (its first step this far below the teeth).
COMB, ROW, MARGIN, EDGE, REST, NOTES, STEPS = 66, 36, 30, 12, .75, 8, 32

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def grab(): return adb("exec-out", "screencap", "-p", raw=True)
def shot(name): (OUT / f"{name}.png").write_bytes(grab()); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true") if PKG.endswith(".debug") else ""
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the box: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.6)
def check(ok, what, seconds=8):
    """ok may be a function: it is then asked again for a few seconds."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok:
        shot("failed"); xml = screen(); (OUT / "failed.xml").write_text(xml, "utf-8")
        print("on the screen:", re.findall(r'(?:text|content-desc)="([^"]+)"', xml)[:40], "| saved:", book(), flush=True)
        raise SystemExit(what)
def node(words, xml=None):
    """The thing on the screen that says exactly these words, as the text of its line in the dump, or None."""
    m = re.search(rf'<node[^>]*(?:text|content-desc)="{re.escape(words)}"[^>]*>', xml or screen()); return m[0] if m else None
def box(words, xml=None):
    n = node(words, xml); m = n and re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    return tuple(int(m[k]) for k in (1, 2, 3, 4)) if m else None
def find(words, xml=None):
    b = box(words, xml); return ((b[0] + b[2]) / 2, (b[1] + b[3]) / 2) if b else None
def named(words, xml=None): return node(words, xml) is not None
def holder(words, mark, xml=None):
    """The thing with mark="true" (selected, checked, checkable) that says these words or holds what says them, or None.
    (Where a thing that can be chosen has its words on a part inside it, the mark is on the thing and the words on the part.)"""
    try: root = ET.fromstring(xml or screen())
    except ET.ParseError: return None
    for n in root.iter("node"):
        if n.get(mark) == "true" and any(words in (c.get("text"), c.get("content-desc")) for c in n.iter("node")): return n
    return None
def held(words, mark, xml=None):
    n = holder(words, mark, xml); m = n is not None and re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
    return tuple(int(m[k]) for k in (1, 2, 3, 4)) if m else None
def paper(xml=None):
    """The paper as the screen tells it: which strip, how many pins, and where it is."""
    m = re.search(r'content-desc="종이 (\d): 핀 (\d+)개"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return {"strip": int(m[1]), "pins": int(m[2]), "box": tuple(int(m[k]) for k in (3, 4, 5, 6))} if m else None
def pins(): return (paper() or {"pins": -1})["pins"]
D = int(re.search(r"(\d+)\s*$", sh("wm density").strip().splitlines()[-1])[1]) / 160
def cell(step, note, p=None):
    """Where step `step` and note `note` cross while the paper rests (not pushed, not playing)."""
    x0, y0, x1, y1 = (p or paper())["box"]; col = (x1 - x0 - (MARGIN + EDGE) * D) / NOTES
    return (x0 + MARGIN * D + col * (note + .5), y0 + (COMB + (step + REST) * ROW) * D)
def book():
    """What is written down: the strip on the table, and each strip's speed and pins (a set of (step, note))."""
    m = re.search(r'name="book">([^<]*)<', save())
    if not m or not m[1].startswith("1;"): return None
    p = m[1].split(";")
    def strip(s):
        speed, hexes = s.split("."); return {"speed": int(speed), "pins": {(i, n) for i in range(STEPS) for n in range(NOTES) if int(hexes[i * 2:i * 2 + 2], 16) >> n & 1}}
    return {"current": int(p[1]), "strips": [strip(s) for s in p[2:]]}
def kept(n): b = book(); return b["strips"][n - 1] if b else None
def pid(): return sh(f"pidof {PKG}").strip()
def sounding():
    """Whether the app has a sound track that is started, by the phone's own account."""
    me = pid(); return bool(me) and any(f"/{me} " in l and "state:started" in l for l in sh("dumpsys audio").splitlines())
def look(at):
    """The picture of a part of the screen (x0, y0, x1, y1), row by row: the clock and what else the phone shows around the app are left out of it."""
    raw = adb("exec-out", "screencap", raw=True); w, h = int.from_bytes(raw[0:4], "little"), int.from_bytes(raw[4:8], "little"); head = len(raw) - w * h * 4
    x0, y0, x1, y1 = (int(v) for v in at); return b"".join(raw[head + (y * w + x0) * 4: head + (y * w + x1) * 4] for y in range(y0, y1, 3))
def moving(at, seconds=.8):
    """Whether the paper (its place on the screen is given: it cannot be asked for while the box plays) changes within a moment."""
    a = look(at); time.sleep(seconds); return a != look(at)
def start(fresh=False):
    """Starts the box: as it was left, or `fresh` with nothing written down at all (the debug build only). Gives the screen as it came up."""
    sh(f"am force-stop {PKG}")
    if fresh: subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'rm -f shared_prefs/play.xml'"], check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.oreugol.ui.MainActivity"); began = time.time(); xml = screen()
    while not paper(xml):
        if time.time() - began > 40: check(False, "the box came up")
        time.sleep(1); xml = screen()
    return xml

adb("install", "-r", DEBUG); sh("logcat -c")
# The first time: a tune lies on the first strip, the other strips are empty, and the box stands.
xml = start(fresh=True); p = paper(xml); shot("1-first")
check(p["strip"] == 1 and p["pins"] == 14, f"the first time the first strip holds a tune: {p}")
check(named("연주하기", xml) and not named("멈추기", xml), "the box stands, with the key to set it going")
check(holder("종이 1", "selected", xml) is not None and all(named(f"종이 {n}, 빈 종이", xml) for n in (2, 3, 4)), "four strips, the first on the table and the others empty")
check(holder("보통", "checked", xml) is not None and all(named(w, xml) for w in ("느리게", "빠르게", "곡 상자", "핀 모두 빼기", "놀이 방법")), "its speed and the buttons are there")
check(all(named(f"{w} 소리 듣기", xml) for w in ("낮은 도", "레", "미", "파", "솔", "라", "시", "높은 도")), "the comb has a tooth a note")

# An empty strip: pins go in where a step and a note cross, and come out again.
tap(find("종이 2, 빈 종이", xml)); p = paper(); check(p["strip"] == 2 and p["pins"] == 0 and named("칸을 눌러 핀을 꽂으세요"), f"the second strip is empty and says what to do: {p}")
tap(cell(0, 0, p)); check(lambda: pins() == 1, "a tap sets a pin")
if kept(2): check(kept(2)["pins"] == {(0, 0)} and book()["current"] == 1, f"it is the first step's low do, and it is written down: {kept(2)}")
check(not named("칸을 눌러 핀을 꽂으세요") and named("종이 2"), "the strip is no longer called empty")
tap(cell(0, 0, p)); check(lambda: pins() == 0, "a tap on a pin takes it out")
for step, note in ((0, 0), (2, 4), (4, 7), (5, 3)): tap(cell(step, note, p))
check(lambda: pins() == 4, "four pins set")
if kept(2): check(kept(2)["pins"] == {(0, 0), (2, 4), (4, 7), (5, 3)}, f"each where it was tapped: {sorted(kept(2)['pins'])}")
tap(find("솔 소리 듣기")); check(pins() == 4, "plucking a tooth by hand changes nothing on the paper"); shot("2-pins")
# The paper is pushed by hand: nothing is set or taken out by that, and it can be pushed all the way round.
x, y = cell(8, 3, p); sh(f"input swipe {int(x)} {int(y)} {int(x)} {int(y - 5 * ROW * D)} 600"); time.sleep(1.5)
check(pins() == 4, "pushing the paper sets no pin"); check(not moving(p["box"]), "and it stands where it was pushed to"); shot("3-pushed")
# A stroke across the paper is no tap either.
x, y = cell(8, 1, p); sh(f"input swipe {int(x)} {int(y)} {int(x + 4 * ROW * D)} {int(y)} 300"); time.sleep(.8); check(pins() == 4, "a stroke across the paper sets no pin")

# It plays: the key becomes the way to stop it, the paper moves, a sound track is going; stopped, the paper is back at its beginning.
key = find("연주하기"); tap(key); time.sleep(1.5)
check(moving(p["box"]), "the paper moves while the box plays"); check(sounding, "a sound track is going while it plays", 4); shot("4-playing")
x, y = cell(9, 5, p); sh(f"input swipe {int(x)} {int(y)} {int(x)} {int(y - 4 * ROW * D)} 300"); time.sleep(.5); tap(cell(9, 5, p)); time.sleep(.5); tap(key)
check(lambda: named("연주하기"), "the key stops it"); check(not moving(p["box"]), "the paper stands again")
check(pins() in (4, 5, 3), "a stroke along the moving paper does nothing, and a tap sets or takes out one pin where the paper is by then")
check(lambda: not sounding(), "the sound track is let go once the last note has died away", 8)
before = pins(); tap(cell(0, 0, p)); check(lambda: pins() == before - 1, "stopped, the paper is back at its beginning: the first step's pin is where it was"); tap(cell(0, 0, p))

# The speed belongs to the strip.
tap(find("빠르게")); check(lambda: holder("빠르게", "checked") is not None, "the speed can be chosen")
if kept(2): check(kept(2)["speed"] == 2 and kept(1)["speed"] == 1, "and it is this strip's own")

# Taking all the pins out is asked about first.
tap(find("핀 모두 빼기")); xml = screen(); check(named("핀을 모두 뺄까요?", xml) and named("그만두기", xml) and named("모두 빼기", xml), "taking all pins out is asked about first"); shot("5-clear")
tap(find("그만두기", xml)); check(lambda: pins() == before, "and can be called off")
tap(find("핀 모두 빼기")); tap(find("모두 빼기")); check(lambda: pins() == 0, "or done")
check('enabled="false"' in (node("핀 모두 빼기") or ""), "an empty strip has nothing to take out")
if kept(2): check(not kept(2)["pins"] and len(kept(1)["pins"]) == 14 and kept(2)["speed"] == 2, "only this strip was emptied, and it keeps its speed")

# The box of tunes: onto an empty strip at once, onto pins only after asking.
tap(find("곡 상자")); xml = screen(); check(all(named(w, xml) for w in ("작은 별", "환희의 송가", "프레르 자크", "닫기")), "the box of tunes lists them"); shot("6-tunes")
tap(find("환희의 송가", xml)); check(lambda: pins() == 15, "a tune goes onto an empty strip at once")
tap(find("곡 상자")); tap(find("프레르 자크")); xml = screen(); check(named("‘프레르 자크’ 옮겨 놓기", xml) and named("옮겨 놓기", xml), "over pins it asks first")
tap(find("그만두기", xml)); xml = screen(); check(named("작은 별", xml), "called off, the list is there again"); tap(find("닫기", xml)); check(pins() == 15, "and nothing has changed")
tap(find("곡 상자")); tap(find("프레르 자크")); tap(find("옮겨 놓기")); check(lambda: pins() == 14, "or the tune replaces them")
if kept(2): check((0, 0) in kept(2)["pins"] and (2, 1) in kept(2)["pins"] and (4, 2) in kept(2)["pins"] and kept(2)["speed"] == 1, "do re mi, at the tune's own speed")
tap(find("놀이 방법")); xml = screen(); check("칸을 누르면" in xml and named("닫기", xml), "how to play opens"); sh("input keyevent 4"); time.sleep(.6); check(not named("닫기"), "and the back key closes it")

# Kept: closed and opened again, the same strip is on the table with the same pins.
xml = start(); p = paper(xml); check(p["strip"] == 2 and p["pins"] == 14 and holder("종이 2", "selected", xml) is not None and named("종이 1", xml) and holder("보통", "checked", xml) is not None, f"what was made is kept: {p}")

# Out of sight, it is silent: left while it plays, the track stops, and back again the box stands.
tap(find("연주하기", xml)); check(sounding, "it plays", 4); sh("input keyevent 3"); check(lambda: not sounding(), "left while it plays, it is silent at once", 4)
sh(f"am start -W -n {PKG}/com.jeiel85.oreugol.ui.MainActivity"); check(lambda: named("연주하기"), "and back again, the box stands")

# Other shapes of screen: on its side, a short window, a narrow one, and large letters. Everything stays on the screen and a pin can still be set.
def fits(what, width, height):
    xml = start(); p = paper(xml); x0, y0, x1, y1 = p["box"]
    check(0 <= x0 < x1 <= width and 0 <= y0 < y1 <= height and y1 - y0 >= (COMB + 3 * ROW) * D, f"{what}: the paper is on the screen with room for some steps: {p['box']}")
    names = ["종이 1", "종이 2", "종이 3, 빈 종이", "종이 4, 빈 종이", "핀 모두 빼기", "놀이 방법", "곡 상자", "느리게", "보통", "빠르게", "연주하기"]
    # (The speeds are measured by the thing that is chosen, not by the letters on it.)
    spots = [held(w, "checkable", xml) if w in ("느리게", "보통", "빠르게") else box(w, xml) for w in names]
    for w, b in zip(names, spots): check(b and 0 <= b[0] < b[2] <= width and 0 <= b[1] < b[3] <= height and b[2] - b[0] >= 70 and b[3] - b[1] >= 70, f"{what}: {w} is on the screen and large enough to touch: {b}")
    over = [(a, b) for i, (a, s) in enumerate(zip(names, spots)) for b, t in list(zip(names, spots))[i + 1:] if s[0] < t[2] - 2 and t[0] < s[2] - 2 and s[1] < t[3] - 2 and t[1] < s[3] - 2]
    check(not over, f"{what}: none of them lies on another: {over}")
    had = p["pins"]; tap(cell(1, 6, p)); check(lambda: pins() == had + 1, f"{what}: a pin can still be set"); tap(cell(1, 6, p)); check(lambda: pins() == had, f"{what}: and taken out")
    shot(what.replace(" ", "-"))
sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(2); fits("on its side", 2400, 1080)
sh("settings put system user_rotation 0"); time.sleep(2)
sh("wm size 1080x1300"); time.sleep(2); fits("short window", 1080, 1300)
sh("wm size 720x1600"); time.sleep(2); fits("narrow window", 720, 1600)
sh("wm size reset; settings put system font_scale 1.3"); time.sleep(2); fits("large letters", 1080, 2400)
sh("settings put system font_scale 1.0")
log = adb("logcat", "-d", "-t", "4000"); check("no sound: the phone" not in log, "the phone gave the box a way to play")

# The release build: the shrunk app starts with its tune, plays with a sound track going, and stops.
adb("uninstall", PKG); adb("install", "-r", RELEASE); PKG = "com.jeiel85.oreugol"
xml = start(); p = paper(xml); check(p["strip"] == 1 and p["pins"] == 14, f"the release build starts with its tune: {p}")
key = find("연주하기", xml); tap(key); time.sleep(1.5); check(moving(p["box"]), "the release build plays"); check(sounding, "with a sound track going", 4); shot("9-release")
tap(key); check(lambda: named("연주하기"), "and stops")
tap(find("종이 3, 빈 종이")); p = paper(); tap(cell(3, 2, p)); check(lambda: pins() == 1, "a pin can be set in the release build")
log = adb("logcat", "-d", "-t", "4000"); bad = [l for l in log.splitlines() if "FATAL EXCEPTION" in l or ("AndroidRuntime" in l and "oreugol" in l) or "no sound: the phone" in l]
check(not bad, f"nothing crashed and the sound was there: {bad[:3]}")
print("all good", flush=True)
