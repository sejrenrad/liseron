"""Takes the screenshots of the README and the website, in the real app, on a running emulator.

Usage: python3 tools/screenshots.py app-debug.apk   (writes screenshots/*.webp)
The APK must be a debug one: the demo library is copied into its private folder.
If a step fails, screenshots-debug/ holds what was on the screen.
"""
import io, re, subprocess, sys, tarfile, time
import xml.etree.ElementTree as ET
from pathlib import Path
from PIL import Image, ImageStat
import demo_library
from demo_library import TOUR

ROOT = Path(__file__).parent.parent
OUT, DEBUG, DEMO = ROOT / "screenshots", ROOT / "screenshots-debug", ROOT / "_demo"
APP = "app.liseron"


def adb(*args, data=None, check=True):
    return subprocess.run(["adb", *args], input=data, stdout=subprocess.PIPE, check=check, timeout=90).stdout


def shell(cmd, **kw):
    return adb("shell", cmd, **kw).decode("utf-8", "replace")


def screen():
    return Image.open(io.BytesIO(adb("exec-out", "screencap", "-p"))).convert("RGB")


def settled(timeout=20):
    """Waits until two pictures in a row are the same."""
    end, before = time.time() + timeout, screen()
    while time.time() < end:
        time.sleep(.5)
        now = screen()
        if now.tobytes() == before.tobytes():
            return now
        before = now
    return before


def find(label):
    """Centre of the first element with this text or description, or None."""
    raw = shell("uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml; rm -f /sdcard/ui.xml", check=False)
    try:
        nodes = ET.fromstring(raw[raw.index("<?xml"):]).iter("node")
    except (ValueError, ET.ParseError):
        return None
    for n in nodes:
        if label in (n.get("text"), n.get("content-desc")):
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
            return (x1 + x2) // 2, (y1 + y2) // 2


def wait(label, timeout=30):
    end = time.time() + timeout
    while time.time() < end:
        if at := find(label):
            return at
        time.sleep(.4)
    raise TimeoutError(f"“{label}” never appeared")


def tap(at, hold=0):
    x, y = at
    shell(f"input swipe {x} {y} {x} {y} {hold}" if hold else f"input tap {x} {y}")


def start(**demo):
    """Starts the app on a fresh demo library and waits for its first screen."""
    shell(f"am force-stop {APP}")
    demo_library.build(DEMO, **demo)
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode="w") as t:
        for d in ("files", "shared_prefs"):
            t.add(DEMO / d, d)
    (DEMO / "demo.tar").write_bytes(buf.getvalue())
    adb("push", str(DEMO / "demo.tar"), "/data/local/tmp/demo.tar")
    shell(f"run-as {APP} rm -rf files shared_prefs")
    shell(f"cat /data/local/tmp/demo.tar | run-as {APP} tar -x -o")
    shell(f"am start -W -n {APP}/.MainActivity")
    return wait(TOUR)


def read(**demo):
    """Opens the book and waits for its first page."""
    tap(start(**demo))
    time.sleep(3)
    settled()


def below_text():
    return SIZE[0] // 2, int(SIZE[1] * .8)


def menus(then, *path):
    """Shows the reading menus, touches each button of [path], then waits for [then].

    The menus hide after 4 seconds, and finding a button can take longer: each round learns
    where one more button is, and touches the ones already known without looking for them.
    """
    known = []
    for _ in range(3 * len(path)):
        tap(below_text())
        time.sleep(.6)
        for at in known:
            tap(at)
            time.sleep(.4)
        if len(known) < len(path):
            at = find(path[len(known)])
            if not at:
                time.sleep(5)  # the menus are hidden again after this
                continue
            known.append(at)
            tap(at)
        if len(known) == len(path):
            try:
                return wait(then, 6)
            except TimeoutError:
                continue
        time.sleep(5)
    raise TimeoutError(f"{' > '.join(path)} did not open “{then}”")


def save(name, picture=None):
    picture = picture or settled()
    if max(ImageStat.Stat(picture).stddev) < 8:
        raise RuntimeError(f"{name}: the picture is blank")
    picture.resize((540, round(540 * picture.height / picture.width)), Image.LANCZOS).save(OUT / f"{name}.webp", quality=90, method=6)
    print(f"{name}.webp", flush=True)


def library():
    start()
    save("library")


def book():
    tap(start(), hold=1200)
    wait("Statut")
    save("book")


def reading():
    read()
    save("reading")


def contents():
    read()
    menus("Signets", "Sommaire")
    save("contents")


def display():
    read()
    menus("Thème", "Affichage")
    save("display")


def night():
    read(theme="NIGHT")
    tap(below_text())
    time.sleep(1)
    save("night", screen())


def stats():
    start()
    tap(wait("Menu"))
    tap(wait("Statistiques"))
    tap(wait("Semaine précédente"))
    wait("Jour par jour")
    save("stats")
    # The finished books are further down: check them without taking a picture.
    x, y = SIZE[0] // 2, SIZE[1]
    for _ in range(3):
        shell(f"input swipe {x} {int(y * .8)} {x} {int(y * .25)} 300")
    wait("Lu en 3 jours, 3 h 35 de lecture")


def replace():
    read(rule=("Passepartout", "Martin"))
    menus("Rechercher & remplacer", "Plus", "Rechercher et remplacer")
    save("replace")


def prepare(apk):
    adb("install", "-r", "-g", apk)
    for s in ("secure immersive_mode_confirmations confirmed", "global window_animation_scale 0", "global transition_animation_scale 0",
              "global animator_duration_scale 0", "global sysui_demo_allowed 1"):
        shell(f"settings put {s}")
    shell(f"cmd locale set-app-locales {APP} --user 0 --locales fr-FR", check=False)
    # A tidy status bar: same time, full battery, no notification.
    for c in ("enter", "clock -e hhmm 1000", "battery -e level 100 -e plugged false", "network -e mobile hide",
              "notifications -e visible false"):
        shell(f"am broadcast -a com.android.systemui.demo -e command {c}")


if __name__ == "__main__":
    for d in (OUT, DEBUG):
        d.mkdir(exist_ok=True)
    prepare(sys.argv[1])
    SIZE = screen().size
    failed = []
    for scene in (library, book, reading, contents, display, night, stats, replace):
        for attempt in (1, 2):
            try:
                scene()
                break
            except Exception as e:
                print(f"::warning::{scene.__name__}, attempt {attempt}: {e}", flush=True)
                screen().save(DEBUG / f"{scene.__name__}-{attempt}.png")
                (DEBUG / f"{scene.__name__}-{attempt}.txt").write_text(shell(
                    "uiautomator dump /sdcard/ui.xml; cat /sdcard/ui.xml; logcat -d -t 400", check=False), encoding="utf-8")
        else:
            failed.append(scene.__name__)
    if failed:
        sys.exit("Missing screenshots: " + ", ".join(failed))
