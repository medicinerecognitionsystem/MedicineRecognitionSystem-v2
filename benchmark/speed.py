"""
Time one engine on eight photos, and measure the memory it needs.

    python benchmark/speed.py rapidocr            # large photos, the "test" group
    python benchmark/speed.py rapidocr english    # small ones from the web

Run one engine at a time with nothing else open: ``run_ocr.py`` also records
seconds, but over a long run other programs disturb them. For ``paddleocr-vl``
the memory belongs to ``llama-server``, so look it up there.
"""

import csv
import statistics
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

import cv2  # noqa: E402

from utils.ocr_engines import create_engine  # noqa: E402


def peak_memory_mb() -> float:
    if sys.platform != "win32":
        import resource

        peak = resource.getrusage(resource.RUSAGE_SELF).ru_maxrss
        return peak / (1024 * 1024 if sys.platform == "darwin" else 1024)
    import ctypes
    from ctypes import wintypes

    class Counters(ctypes.Structure):
        _fields_ = [("cb", wintypes.DWORD), ("PageFaultCount", wintypes.DWORD)] + [
            (name, ctypes.c_size_t)
            for name in ("PeakWorkingSetSize", "WorkingSetSize", "a", "b", "c", "d", "e", "f")
        ]

    counters = Counters(cb=ctypes.sizeof(Counters))
    kernel = ctypes.WinDLL("kernel32")
    kernel.GetCurrentProcess.restype = wintypes.HANDLE
    kernel.K32GetProcessMemoryInfo.argtypes = [
        wintypes.HANDLE, ctypes.POINTER(Counters), wintypes.DWORD,
    ]
    kernel.K32GetProcessMemoryInfo(
        kernel.GetCurrentProcess(), ctypes.byref(counters), counters.cb
    )
    return counters.PeakWorkingSetSize / 1024 / 1024


def main() -> None:
    name = sys.argv[1]
    group = sys.argv[2] if len(sys.argv) > 2 else "test"
    with open(ROOT / "dataset" / "labels.csv", encoding="utf-8", newline="") as file:
        photos = [row["photo"] for row in csv.DictReader(file) if row["group"] == group]
    photos = photos[:: len(photos) // 8][:8]
    images = [cv2.imread(str(ROOT / "dataset" / "photos" / photo)) for photo in photos]

    started = time.perf_counter()
    engine = create_engine(name)
    engine.readtext(cv2.resize(images[0], (320, 320)))
    ready = time.perf_counter() - started

    seconds = []
    for image in images:
        started = time.perf_counter()
        engine.readtext(image)
        seconds.append(time.perf_counter() - started)
    print(
        f"| {name} | {ready:.1f} | {statistics.median(seconds):.1f} "
        f"| {max(seconds):.1f} | {peak_memory_mb():.0f} |"
    )


if __name__ == "__main__":
    main()
