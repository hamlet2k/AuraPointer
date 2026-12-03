"""Run a timed Aura motion-pointer test over an already paired ADB connection."""

import argparse
import json
import re
import shutil
import subprocess
import sys
import time


MOUSE = "Aura Pointer Development Mouse"
RUNNER = "dev.aurapointer.prototype.test/dev.aurapointer.MotionTestRunner"
# Three button bits followed by two signed, relative 8-bit axes.
DESCRIPTOR = bytes.fromhex(
    "05 01 09 02 A1 01 09 01 A1 00 05 09 19 01 29 03 15 00 25 01 "
    "95 03 75 01 81 02 95 01 75 05 81 03 05 01 09 30 09 31 15 81 "
    "25 7F 75 08 95 02 81 06 C0 C0"
)


def write_command(stream, **command):
    stream.write(json.dumps({"id": 1, **command}) + "\n")
    stream.flush()


def run_test(adb, seconds):
    with subprocess.Popen(adb + ["shell", "-T", "hid", "-"], stdin=subprocess.PIPE,
                          text=True) as mouse:
        try:
            write_command(mouse.stdin, command="register", name=MOUSE, vid=0x1209,
                          pid=1, bus="usb", descriptor=list(DESCRIPTOR))
            for _ in range(12):
                info = subprocess.check_output(adb + ["shell", "dumpsys", "input"],
                                               text=True, errors="replace", timeout=8)
                devices = re.split(r"(?m)^  Device \d+: ", info)
                if mouse.poll() is None and any(
                    entry.startswith(MOUSE + "\n") and "    Cursor Input Mapper:" in entry
                    for entry in devices
                ):
                    break
                time.sleep(.25)
            else:
                raise RuntimeError("Android did not register the development mouse.")

            command = adb + ["shell", "am", "instrument", "-w", "-r", "-e", "seconds",
                             str(seconds), RUNNER]
            with subprocess.Popen(command, stdout=subprocess.PIPE, text=True,
                                  errors="replace") as sensor:
                reports = 0
                samples = 0
                success = False
                try:
                    for line in sensor.stdout:
                        if line.startswith("INSTRUMENTATION_STATUS: motion="):
                            dx, dy = map(int, line.partition("=")[2].split())
                            # Cap a single sample so a discontinuity cannot fling the cursor.
                            dx = max(-127, min(127, dx))
                            dy = max(-127, min(127, dy))
                            write_command(mouse.stdin, command="report",
                                          report=[0, dx & 255, dy & 255])
                            reports += 1
                        elif line.startswith("INSTRUMENTATION_STATUS: samples="):
                            samples = int(line.partition("=")[2])
                            print(f"Samples {samples}, movement reports {reports}", flush=True)
                        elif line.startswith("INSTRUMENTATION_CODE:"):
                            success = line.strip().endswith(": -1")
                        elif line.startswith(("INSTRUMENTATION_FAILED:", "INSTRUMENTATION_RESULT:")):
                            print(line.strip(), flush=True)
                finally:
                    if sensor.poll() is None:
                        sensor.terminate()
                if not success or samples == 0:
                    raise RuntimeError("Motion test ended without a successful sensor result.")
        finally:
            mouse.stdin.close()
            try:
                mouse.wait(timeout=3)
            except subprocess.TimeoutExpired:
                mouse.terminate()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default=shutil.which("adb") or "adb")
    parser.add_argument("--serial", required=True)
    parser.add_argument("--seconds", type=int, default=120)
    args = parser.parse_args()
    if not 1 <= args.seconds <= 600:
        parser.error("--seconds must be between 1 and 600")
    try:
        run_test([args.adb, "-s", args.serial], args.seconds)
    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as exc:
        sys.exit(str(exc))
