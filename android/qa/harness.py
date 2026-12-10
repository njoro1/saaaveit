#!/usr/bin/env python3
"""
Saaaveit device harness - visual, interactive testing on a real Android device.

Usage:
  python android/qa/harness.py screenshot [--out PATH] [--serial SERIAL]
  python android/qa/harness.py observe [--serial SERIAL]
  python android/qa/harness.py dump [--serial SERIAL]
  python android/qa/harness.py tap X Y [--serial SERIAL]
  python android/qa/harness.py tap-text TEXT [--exact] [--index N] [--serial SERIAL]
  python android/qa/harness.py tap-id RESOURCE_ID [--index N] [--serial SERIAL]
  python android/qa/harness.py tap-desc DESC [--exact] [--index N] [--serial SERIAL]
  python android/qa/harness.py swipe X1 Y1 X2 Y2 [DURATION_MS] [--serial SERIAL]
  python android/qa/harness.py text TEXT [--serial SERIAL]
  python android/qa/harness.py key KEYCODE [--serial SERIAL]
  python android/qa/harness.py launch [--serial SERIAL]
  python android/qa/harness.py stop [--serial SERIAL]
  python android/qa/harness.py activity [--serial SERIAL]
  python android/qa/harness.py wait-text TEXT [--timeout SECS] [--serial SERIAL]
  python android/qa/harness.py wait-gone TEXT [--timeout SECS] [--serial SERIAL]

Screenshots are saved to android/qa/.harness/ and the path is printed.
Use the Read tool on the screenshot path to view it.
"""
from __future__ import annotations
import argparse, json, os, re, subprocess, sys, time, xml.etree.ElementTree as ET
from pathlib import Path

try:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    sys.stderr.reconfigure(encoding="utf-8", errors="replace")
except Exception:
    pass

ROOT = Path(__file__).resolve().parents[2]
HARNESS_DIR = Path(__file__).resolve().parent / ".harness"
SCREEN_DIR = HARNESS_DIR / "screens"
DUMP_PATH = HARNESS_DIR / "window_dump.xml"
PKG = "io.saaaveit.app"
ACTIVITY = "io.saaaveit.app.MainActivity"

def adb_cmd(serial=None):
    adb = os.environ.get("ADB", "")
    if not adb:
        local = Path(os.environ.get("LOCALAPPDATA", "")) / "Android" / "Sdk" / "platform-tools" / "adb.exe"
        adb = str(local) if local.exists() else "adb"
    cmd = [adb]
    if serial:
        cmd += ["-s", serial]
    return cmd

def run_adb(args, serial=None, capture=True, check=True, binary=False):
    cmd = adb_cmd(serial) + args
    r = subprocess.run(cmd, capture_output=capture, text=not binary, check=False)
    if check and r.returncode != 0:
        err = r.stderr if not binary else r.stderr.decode(errors="replace")
        out = r.stdout if not binary else r.stdout.decode(errors="replace")
        raise SystemExit(f"adb failed ({r.returncode}): {' '.join(cmd)}\n{out}\n{err}")
    return r

def ensure_dirs():
    SCREEN_DIR.mkdir(parents=True, exist_ok=True)

def screenshot(serial=None, out=None):
    ensure_dirs()
    if out is None:
        ts = time.strftime("%Y%m%d-%H%M%S")
        out = SCREEN_DIR / f"screen-{ts}.png"
    out = Path(out)
    out.parent.mkdir(parents=True, exist_ok=True)
    # exec-out is reliable on Windows; avoid shell redirection
    r = run_adb(["exec-out", "screencap", "-p"], serial=serial, binary=True)
    data = r.stdout
    # Some devices/windows pipes corrupt; fallback to file pull
    if not data.startswith(b"\x89PNG"):
        run_adb(["shell", "screencap", "-p", "/sdcard/__harness.png"], serial=serial)
        run_adb(["pull", "/sdcard/__harness.png", str(out)], serial=serial)
        run_adb(["shell", "rm", "-f", "/sdcard/__harness.png"], serial=serial, check=False)
    else:
        out.write_bytes(data)
    print(out)
    return out

HARNESS_A11Y_SERVICES = [
    "io.saaaveit.app/io.saaaveit.app.harness.HarnessAccessibilityService",
    "io.saaaveit.app/io.saaaveit.app.harness.HarnessAccessibilityServiceAlt",
]

def ensure_accessibility(serial=None):
    # The debug build ships two identical accessibility services (primary +
    # Alt) because reinstalling while one is bound leaves a DEAD connection
    # record in system_server that blocks rebinds of that component until
    # reboot. Enabling both means whichever component is not wedged binds.
    r = run_adb(["shell", "settings", "get", "secure", "enabled_accessibility_services"], serial=serial, check=False)
    current = (r.stdout or "").strip()
    if current in ("null", ""):
        current = ""
    services = [s for s in current.split(":") if s]
    missing = [s for s in HARNESS_A11Y_SERVICES if s not in services]
    if missing:
        services.extend(missing)
        run_adb(["shell", "settings", "put", "secure", "enabled_accessibility_services", ":".join(services)], serial=serial, check=False)
    run_adb(["shell", "settings", "put", "secure", "accessibility_enabled", "1"], serial=serial, check=False)

def rebind_accessibility(serial=None):
    # Force AccessibilityManagerService to re-evaluate bindings: clear the
    # enabled list, then restore it. Never force-stop the app here -- that
    # puts the package in stopped state and is what wedges bindings.
    run_adb(["shell", "settings", "put", "secure", "enabled_accessibility_services", "null"], serial=serial, check=False)
    run_adb(["shell", "settings", "put", "secure", "accessibility_enabled", "0"], serial=serial, check=False)
    time.sleep(1.5)
    run_adb(["shell", "settings", "put", "secure", "enabled_accessibility_services", ":".join(HARNESS_A11Y_SERVICES)], serial=serial, check=False)
    run_adb(["shell", "settings", "put", "secure", "accessibility_enabled", "1"], serial=serial, check=False)
    time.sleep(2)

DUMP_REQUEST = "files/harness_dump_request"
DUMP_OUTPUT = "files/window_dump.xml"

def _a11y_dump_once(serial=None, timeout=8.0):
    run_adb(["shell", "run-as", PKG, "rm", "-f", DUMP_OUTPUT, DUMP_REQUEST], serial=serial, check=False)
    run_adb(["shell", "run-as", PKG, "touch", DUMP_REQUEST], serial=serial, check=False)
    deadline = time.time() + timeout
    while time.time() < deadline:
        t = run_adb(["shell", "run-as", PKG, "test", "-f", DUMP_OUTPUT], serial=serial, check=False)
        if t.returncode == 0:
            c = run_adb(["shell", "run-as", PKG, "cat", DUMP_OUTPUT], serial=serial, check=False, binary=True)
            if c.returncode == 0 and c.stdout:
                DUMP_PATH.write_bytes(c.stdout)
                run_adb(["shell", "run-as", PKG, "rm", "-f", DUMP_REQUEST, DUMP_OUTPUT], serial=serial, check=False)
                return DUMP_PATH
        time.sleep(0.35)
    raise RuntimeError("accessibility dump timed out (service not bound?)")

def a11y_dump(serial=None, timeout=8.0):
    # Primary path: the debug accessibility service serializes the active
    # window to app-private storage when it sees the request file. This never
    # touches the UiAutomation bridge, whose wedged state on LG/API 28
    # ("null root node") otherwise needs a device reboot to clear.
    ensure_dirs()
    ensure_accessibility(serial)
    try:
        return _a11y_dump_once(serial, timeout)
    except RuntimeError:
        # Service not bound (e.g. after reinstall/force-stop wedged its
        # connection record). Relaunching clears stopped-state and the
        # settings toggle makes AccessibilityManagerService rebind -- no
        # reboot needed. Then try once more.
        run_adb(["shell", "am", "start", "-W", "-n", f"{PKG}/{ACTIVITY}"], serial=serial, check=False)
        rebind_accessibility(serial)
        return _a11y_dump_once(serial, timeout)

def _uiautomator_dump(serial=None, retries=2, delay=1.0):
    ensure_dirs()
    ensure_accessibility(serial)
    last_err = None
    for i in range(retries):
        r = run_adb(["shell", "uiautomator", "dump", "/sdcard/__uidump.xml"], serial=serial, check=False)
        out = (r.stdout or "") + (r.stderr or "")
        if "ERROR" not in out and r.returncode == 0:
            pr = run_adb(["pull", "/sdcard/__uidump.xml", str(DUMP_PATH)], serial=serial, check=False)
            run_adb(["shell", "rm", "-f", "/sdcard/__uidump.xml"], serial=serial, check=False)
            if pr.returncode == 0 and DUMP_PATH.exists():
                return DUMP_PATH
            last_err = (pr.stdout or "") + (pr.stderr or "")
        else:
            last_err = out.strip()
            ensure_accessibility(serial)
        if i < retries - 1:
            time.sleep(delay)
    raise RuntimeError(f"uiautomator dump failed after {retries} attempts: {last_err}")

def uidump(serial=None):
    try:
        return a11y_dump(serial)
    except Exception:
        return _uiautomator_dump(serial)

def parse_bounds(s):
    m = re.findall(r"\[(\d+),(\d+)\]", s or "")
    if len(m) != 2: return None
    (x1,y1),(x2,y2) = [(int(a),int(b)) for a,b in m]
    return {"x1":x1,"y1":y1,"x2":x2,"y2":y2,"cx":(x1+x2)//2,"cy":(y1+y2)//2,"w":x2-x1,"h":y2-y1}

def elements(serial=None):
    p = uidump(serial)
    tree = ET.parse(p)
    out = []
    for node in tree.iter("node"):
        b = parse_bounds(node.attrib.get("bounds"))
        if not b: continue
        e = {
            "text": node.attrib.get("text",""),
            "desc": node.attrib.get("content-desc",""),
            "id": node.attrib.get("resource-id",""),
            "class": node.attrib.get("class",""),
            "clickable": node.attrib.get("clickable") == "true",
            "enabled": node.attrib.get("enabled") == "true",
            "scrollable": node.attrib.get("scrollable") == "true",
            "focused": node.attrib.get("focused") == "true",
            **b,
        }
        if e["text"] or e["desc"] or e["id"] or e["clickable"] or e["scrollable"]:
            out.append(e)
    return out

def find_elements(text=None, rid=None, desc=None, exact=False, serial=None):
    els = elements(serial)
    def match(e):
        ok = True
        if text is not None:
            t = e["text"]
            ok = ok and (t == text if exact else text.lower() in t.lower())
        if rid is not None:
            ok = ok and (e["id"] == rid or e["id"].endswith("/"+rid) or rid in e["id"])
        if desc is not None:
            d = e["desc"]
            ok = ok and (d == desc if exact else desc.lower() in d.lower())
        return ok
    return [e for e in els if match(e)]

def tap_xy(x,y,serial=None):
    run_adb(["shell","input","tap",str(int(x)),str(int(y))], serial=serial)
    print(f"tapped {int(x)} {int(y)}")

def cmd_tap(args):
    tap_xy(args.x,args.y,args.serial)

def cmd_tap_match(args, mode):
    kw = {"serial": args.serial, "exact": args.exact, "rid": None, "text": None, "desc": None}
    if mode == "text": kw["text"] = args.value
    if mode == "id": kw["rid"] = args.value
    if mode == "desc": kw["desc"] = args.value
    matches = find_elements(**kw)
    if not matches:
        raise SystemExit(f"no match for {mode}={args.value!r}")
    idx = args.index
    if idx < 0 or idx >= len(matches):
        raise SystemExit(f"index {idx} out of range, {len(matches)} matches")
    e = matches[idx]
    tap_xy(e["cx"], e["cy"], args.serial)
    print(json.dumps({"matched": e, "count": len(matches)}, ensure_ascii=False))

def cmd_swipe(args):
    dur = str(args.duration)
    run_adb(["shell","input","swipe",str(args.x1),str(args.y1),str(args.x2),str(args.y2),dur], serial=args.serial)
    print(f"swiped {args.x1},{args.y1}->{args.x2},{args.y2} {dur}ms")

def cmd_text(args):
    # adb input text has limited charset; use keyevents for spaces/some chars
    t = args.value
    # simple replacement for spaces
    parts = t.split(" ")
    for i,p in enumerate(parts):
        if p:
            # Quote for the device shell: run_adb passes arguments through
            # `adb shell`, which would otherwise treat ?, &, ;, | and globs
            # specially and truncate URLs.
            safe = p.replace("'", "'\\''")
            run_adb(["shell","input","text",f"'{safe}'"], serial=args.serial)
        if i != len(parts)-1:
            run_adb(["shell","input","keyevent","62"], serial=args.serial) # SPACE
    print("text sent")

def cmd_key(args):
    run_adb(["shell","input","keyevent",str(args.value)], serial=args.serial)
    print(f"keyevent {args.value}")

def cmd_launch(args):
    run_adb(["shell","am","start","-W","-n",f"{PKG}/{ACTIVITY}"], serial=args.serial)
    print("launched")

def cmd_stop(args):
    run_adb(["shell","am","force-stop",PKG], serial=args.serial)
    print("stopped")

def cmd_activity(args):
    r = run_adb(["shell","dumpsys","activity","activities"], serial=args.serial)
    # find resumed/mResumed
    for line in r.stdout.splitlines():
        if "mResumedActivity" in line or "topResumedActivity" in line or "ResumedActivity" in line:
            print(line.strip())
            return
    print("(no resumed activity line found)")

def cmd_wait(args, gone=False):
    deadline = time.time() + args.timeout
    while time.time() < deadline:
        matches = find_elements(text=args.value, exact=args.exact, serial=args.serial)
        if gone and not matches:
            print("gone"); return
        if (not gone) and matches:
            print(json.dumps({"found": len(matches), "first": matches[0]}, ensure_ascii=False)); return
        time.sleep(0.7)
    raise SystemExit(f"timeout waiting for {'absence of' if gone else ''} {args.value!r}")

def compact_ui(els):
    lines = []
    for e in els:
        label = e["text"] or e["desc"] or e["id"].rsplit("/",1)[-1] or e["class"].rsplit(".",1)[-1]
        label = re.sub(r"\s+"," ",label).strip()
        if not label: continue
        flags = []
        if e["clickable"]: flags.append("click")
        if e["scrollable"]: flags.append("scroll")
        if e["focused"]: flags.append("focus")
        f = (" ["+",".join(flags)+"]") if flags else ""
        lines.append(f"- {label}{f} @ ({e['cx']},{e['cy']}) {e['w']}x{e['h']} id={e['id']}")
    # dedupe while preserving order
    seen=set(); out=[]
    for l in lines:
        if l in seen: continue
        seen.add(l); out.append(l)
    return out[:120]

def cmd_dump(args):
    els = elements(args.serial)
    print(f"dump: {DUMP_PATH}")
    for l in compact_ui(els):
        print(l)

def cmd_observe(args):
    shot = screenshot(args.serial)
    print(f"screenshot: {shot}")
    try:
        els = elements(args.serial)
        print(f"dump: {DUMP_PATH}")
        print("--- ui ---")
        for l in compact_ui(els):
            print(l)
    except Exception as e:
        print(f"dump: FAILED ({e})")
        print("--- ui ---")
        print("(window dump unavailable; use screenshot for visual inspection)")

def main():
    p = argparse.ArgumentParser()
    sub = p.add_subparsers(dest="cmd", required=True)
    def add_serial(sp):
        sp.add_argument("--serial", default=os.environ.get("ANDROID_SERIAL"))

    sp=sub.add_parser("screenshot"); add_serial(sp); sp.add_argument("--out"); sp.set_defaults(fn=lambda a: print(screenshot(a.serial,a.out)))
    sp=sub.add_parser("observe"); add_serial(sp); sp.set_defaults(fn=cmd_observe)
    sp=sub.add_parser("dump"); add_serial(sp); sp.set_defaults(fn=cmd_dump)
    sp=sub.add_parser("tap"); add_serial(sp); sp.add_argument("x",type=int); sp.add_argument("y",type=int); sp.set_defaults(fn=cmd_tap)
    sp=sub.add_parser("tap-text"); add_serial(sp); sp.add_argument("value"); sp.add_argument("--exact",action="store_true"); sp.add_argument("--index",type=int,default=0); sp.set_defaults(fn=lambda a: cmd_tap_match(a,"text"))
    sp=sub.add_parser("tap-id"); add_serial(sp); sp.add_argument("value"); sp.add_argument("--exact",action="store_true"); sp.add_argument("--index",type=int,default=0); sp.set_defaults(fn=lambda a: cmd_tap_match(a,"id"))
    sp=sub.add_parser("tap-desc"); add_serial(sp); sp.add_argument("value"); sp.add_argument("--exact",action="store_true"); sp.add_argument("--index",type=int,default=0); sp.set_defaults(fn=lambda a: cmd_tap_match(a,"desc"))
    sp=sub.add_parser("swipe"); add_serial(sp); sp.add_argument("x1",type=int); sp.add_argument("y1",type=int); sp.add_argument("x2",type=int); sp.add_argument("y2",type=int); sp.add_argument("duration",type=int,nargs="?",default=300); sp.set_defaults(fn=cmd_swipe)
    sp=sub.add_parser("text"); add_serial(sp); sp.add_argument("value"); sp.set_defaults(fn=cmd_text)
    sp=sub.add_parser("key"); add_serial(sp); sp.add_argument("value"); sp.set_defaults(fn=cmd_key)
    sp=sub.add_parser("launch"); add_serial(sp); sp.set_defaults(fn=cmd_launch)
    sp=sub.add_parser("stop"); add_serial(sp); sp.set_defaults(fn=cmd_stop)
    sp=sub.add_parser("activity"); add_serial(sp); sp.set_defaults(fn=cmd_activity)
    sp=sub.add_parser("wait-text"); add_serial(sp); sp.add_argument("value"); sp.add_argument("--exact",action="store_true"); sp.add_argument("--timeout",type=float,default=15); sp.set_defaults(fn=lambda a: cmd_wait(a, gone=False))
    sp=sub.add_parser("wait-gone"); add_serial(sp); sp.add_argument("value"); sp.add_argument("--exact",action="store_true"); sp.add_argument("--timeout",type=float,default=15); sp.set_defaults(fn=lambda a: cmd_wait(a, gone=True))

    args = p.parse_args()
    args.fn(args)

if __name__ == "__main__":
    main()
