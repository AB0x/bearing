"""Two emulators run the real app: pair by typing the code, find each other over Bluetooth, then over the internet with satellite positions."""
import re, subprocess, time, sys, os
A = "com.ab0x.bearing"; D = ["emulator-5554", "emulator-5556"]; os.makedirs("shots", exist_ok=True)
def adb(d, *a, raw=False): r = subprocess.run(["adb", "-s", d, *a], capture_output=True, timeout=120); return r.stdout if raw else r.stdout.decode(errors="ignore")
def pic(name):
    for d in D: open(f"shots/{name}_{d[-4:]}.png", "wb").write(adb(d, "exec-out", "screencap", "-p", raw=True))
def nodes(d):
    for _ in range(6):
        adb(d, "shell", "uiautomator", "dump", "/sdcard/u.xml"); x = adb(d, "shell", "cat", "/sdcard/u.xml")
        if "<node" in x: return [(m[1] or m[2], tuple(map(int, m[3].split(",")))) for m in ((None, *t) for t in ((t[0], t[1], ",".join(t[2:])) for t in re.findall(r'text="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)))]
        time.sleep(1)
    return []
def tap(d, label, last=False):
    for _ in range(7):
        now = nodes(d); stuck = [p for t, p in now if t == "Close app"]
        if stuck: x = stuck[0]; adb(d, "shell", "input", "tap", str((x[0] + x[2]) // 2), str((x[1] + x[3]) // 2)); time.sleep(4); continue
        for t, (a, b, c, e) in (now[::-1] if last else now):
            if t == label: adb(d, "shell", "input", "tap", str((a + c) // 2), str((b + e) // 2)); time.sleep(1.5); return True
        adb(d, "shell", "input", "swipe", "500", "1700", "500", "1100", "200"); time.sleep(1)
    print("not found:", label, [n[0] for n in nodes(d)][:30]); return False
for d in D:
    adb(d, "install", "-r", "app-release.apk"); adb(d, "shell", "cmd", "bluetooth_manager", "enable"); adb(d, "shell", "settings", "put", "global", "hide_error_dialogs", "1"); adb(d, "shell", "cmd", "uimode", "night", "yes")
    for p in "CAMERA RECORD_AUDIO ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION NEARBY_WIFI_DEVICES BLUETOOTH_SCAN BLUETOOTH_ADVERTISE BLUETOOTH_CONNECT UWB_RANGING POST_NOTIFICATIONS".split(): adb(d, "shell", "pm", "grant", A, "android.permission." + p)
    adb(d, "logcat", "-c"); adb(d, "shell", "am", "start", "-W", "-n", A + "/.MainActivity")
time.sleep(20)
a, b = D
tap(a, "Add someone"); tap(b, "Add someone")
code = ""
for _ in range(6):
    code = next((t for t, _ in nodes(a) if re.fullmatch(r"[0-9A-Z]{5} [0-9A-Z]{5}", t)), "").replace(" ", "")
    if code: break
    time.sleep(3)
print("code read:", bool(code))
tap(b, "Enter their code"); tap(b, "Their code", True); adb(b, "shell", "input", "text", code); time.sleep(1); pic("typed")
tap(a, "They have entered it"); adb(b, "shell", "input", "keyevent", "66"); time.sleep(12); pic("bluetooth")
for d in D: adb(d, "shell", "am", "start", "-n", A + "/.MainActivity", "--es", "screen", "DATA")
time.sleep(4); pic("bluetooth_data")
for d in D: adb(d, "shell", "am", "start", "-n", A + "/.MainActivity", "--es", "screen", "FIND")
time.sleep(3)
# Online: B stands 300 m east and 100 m north of A, much further than the Bluetooth guess says.
def geo():
    adb(a, "emu", "geo", "fix", "46.700000", "24.700000", "620"); adb(b, "emu", "geo", "fix", "46.702966", "24.700903", "620")
for d in D: tap(d, "Online")
for _ in range(25): geo(); time.sleep(1)
pic("online")
for d in D: adb(d, "shell", "am", "start", "-n", A + "/.MainActivity", "--es", "screen", "DATA")
for _ in range(5): geo(); time.sleep(1)
pic("online_data")
for d in D: adb(d, "shell", "am", "start", "-n", A + "/.MainActivity", "--es", "screen", "FIND")
time.sleep(3); tap(a, "Ring their phone"); time.sleep(5); pic("ring")
adb(b, "shell", "input", "keyevent", "HOME"); time.sleep(3); adb(b, "shell", "cmd", "statusbar", "expand-notifications"); time.sleep(2); pic("away")
for d in D:
    open(f"shots/crash_{d[-4:]}.txt", "w").write(adb(d, "logcat", "-d", "-b", "crash")); open(f"shots/log_{d[-4:]}.txt", "w").write("\n".join(l for l in adb(d, "logcat", "-d").splitlines() if re.search(r"Bearing|ab0x|FATAL", l))[-20000:])
