package com.example.usb

/** Ready-to-copy and shareable PC Companion commands and Python script matching pc_companion/usb_hub_pc.py. */
object PcReceiverScript {
    const val ADB_FORWARD_CMD =
        "adb forward tcp:28900 tcp:28900 && adb forward tcp:28901 tcp:28901 && adb forward tcp:28902 tcp:28902 && adb forward tcp:28903 tcp:28903 && adb reverse tcp:28904 tcp:28904"

    const val INSTALLER_PORT_URL = "http://127.0.0.1:28903/"

    const val POWERSHELL_BOOTSTRAP_CMD =
        "adb forward tcp:28903 tcp:28903; Invoke-WebRequest http://127.0.0.1:28903/download/usb_hub_pc_installer.zip -OutFile \$env:TEMP\\usb_hub.zip; Expand-Archive \$env:TEMP\\usb_hub.zip -DestinationPath \$env:TEMP\\usb_hub -Force; & \$env:TEMP\\usb_hub\\usb_hub_pc\\INSTALL_WINDOWS.bat"

    const val PIP_INSTALL_CMD =
        "pip install pynput mss Pillow vgamepad opencv-python numpy pyvirtualcam"

    const val CLI_RUN_CMD = "python usb_hub_pc.py --cli --display --vcam"

    val SCREEN_STREAMER_SNIPPET = """
import io, socket, struct, time
import mss
from PIL import Image

PORT, W, H, FPS, Q = 28902, 1280, 720, 30, 65
with mss.mss() as sct, socket.create_connection(("127.0.0.1", PORT), timeout=5) as s:
    s.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    while True:
        t0 = time.perf_counter()
        raw = sct.grab(sct.monitors[1])
        img = Image.frombytes("RGB", raw.size, raw.bgra, "raw", "BGRX")
        img.thumbnail((W, H), Image.BILINEAR)
        buf = io.BytesIO()
        img.save(buf, format="JPEG", quality=Q)
        jpg = buf.getvalue()
        s.sendall(struct.pack(">I", len(jpg)) + jpg)
        dt = time.perf_counter() - t0
        if dt < 1.0 / FPS:
            time.sleep(1.0 / FPS - dt)
""".trimIndent()

    val PYTHON_RECEIVER = """
# usb_hub_pc.py — مستقبل وتحكم فعلي + بث شاشة عبر USB
# ثبّت المتطلبات: pip install pynput mss Pillow vgamepad
import io, socket, struct, subprocess, threading, time
from pynput.mouse import Button as MBtn, Controller as MController
from pynput.keyboard import Key as KKey, Controller as KController
import mss
from PIL import Image
try:
    import vgamepad as vg
    HAS_VG = True
except Exception:
    HAS_VG = False

for p in (28900, 28901, 28902):
    subprocess.run(["adb", "forward", f"tcp:{p}", f"tcp:{p}"])

mouse, kb = MController(), KController()
cfg = {"w": 1280, "h": 720, "fps": 30, "q": 65}
xbox = vg.VX360Gamepad() if HAS_VG else None
ds4 = vg.VDS4Gamepad() if HAS_VG else None
prev_btn = 0

def rx(s, n):
    b = bytearray()
    while len(b) < n:
        c = s.recv(n - len(b))
        if not c: raise ConnectionError("closed")
        b.extend(c)
    return bytes(b)

def hid_loop():
    global prev_btn
    with socket.create_connection(("127.0.0.1", 28900)) as s:
        s.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        while True:
            m, v, pt, pl = struct.unpack(">BBBH", rx(s, 5))
            if m != 0x55: continue
            p = rx(s, pl) if pl else b""
            if pt == 0x01:
                btns, dx, dy, wv, wh = struct.unpack(">Bhhhh", p)
                if dx or dy: mouse.move(dx, dy)
                if wv or wh: mouse.scroll(wh, -wv)
                for bit, b in ((1, MBtn.left), (2, MBtn.right), (4, MBtn.middle)):
                    if (btns & bit) and not (prev_btn & bit): mouse.press(b)
                    elif not (btns & bit) and (prev_btn & bit): mouse.release(b)
                prev_btn = btns
            elif pt == 0x03:
                kb.type(p.decode("utf-8", errors="ignore"))
            elif pt == 0x05 and xbox:
                btns, hat, lx, ly, rx_, ry_, lt, rt = struct.unpack(">IBhhhhBB", p)
                xbox.reset()
                xbox.left_joystick(lx, -ly); xbox.right_joystick(rx_, -ry_)
                xbox.left_trigger(lt); xbox.right_trigger(rt); xbox.update()
            elif pt == 0x06:
                act, nx, ny = struct.unpack(">BHH", p)
                mon = mss.mss().monitors[1]
                mouse.position = (int(nx/10000*mon["width"]), int(ny/10000*mon["height"]))
                if act == 0: mouse.press(MBtn.left)
                elif act == 1: mouse.release(MBtn.left)
            elif pt == 0x08 and len(p) >= 6:
                cfg["w"], cfg["h"], cfg["fps"], cfg["q"] = struct.unpack(">HHBB", p[:6])

def screen_loop():
    with mss.mss() as sct, socket.create_connection(("127.0.0.1", 28902)) as s:
        while True:
            t0 = time.perf_counter()
            raw = sct.grab(sct.monitors[1])
            img = Image.frombytes("RGB", raw.size, raw.bgra, "raw", "BGRX")
            img.thumbnail((cfg["w"], cfg["h"]), Image.BILINEAR)
            buf = io.BytesIO(); img.save(buf, format="JPEG", quality=cfg["q"])
            jpg = buf.getvalue()
            s.sendall(struct.pack(">I", len(jpg)) + jpg)
            dt = time.perf_counter() - t0
            if dt < 1.0 / cfg["fps"]: time.sleep(1.0 / cfg["fps"] - dt)

threading.Thread(target=screen_loop, daemon=True).start()
hid_loop()
""".trimIndent()
}
