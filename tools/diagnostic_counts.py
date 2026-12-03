"""Offline, aggregate-only diagnostic preview; never exports log messages or settings."""
import argparse
from datetime import datetime
import io
import json
import re
import sys

MAX_BYTES = 2 * 1024 * 1024
MAX_ROWS = 30_000
MAX_LINE = 65_536
EVENTS = (
    "battle-ended", "disconnected", "export-complete", "export-error",
    "export-start", "heartbeat-expired", "panel-closed", "runtime-gates",
    "state-activation", "vgp",
)
ROW = re.compile(
    r"^(?P<retained>\[retained-context\] )?"
    r"(?P<time>[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}"
    r"\.[0-9]{3}(?:Z|[+-][0-9]{2}:[0-9]{2})) "
    r"\[(?P<kind>[a-z-]{1,40})\] "
)


def summarize(raw: bytes) -> dict:
    if not isinstance(raw, bytes) or len(raw) > MAX_BYTES:
        raise ValueError("Invalid or oversized diagnostic input")
    # Validate the entire encoding before producing any shareable output.
    raw.decode("utf-8", errors="strict")
    groups = {name: dict.fromkeys(EVENTS, 0) for name in ("current", "retained")}
    rows = unknown = malformed = 0
    for line in io.BytesIO(raw):
        rows += 1
        if rows > MAX_ROWS:
            raise ValueError("Too many diagnostic rows")
        if len(line) > MAX_LINE:
            malformed += 1
            continue
        match = ROW.match(line.decode("utf-8"))
        if not match:
            malformed += 1
            continue
        try:
            datetime.fromisoformat(match["time"].replace("Z", "+00:00"))
        except ValueError:
            malformed += 1
            continue
        kind = match["kind"]
        if kind not in EVENTS:
            unknown += 1
            continue
        groups["retained" if match["retained"] else "current"][kind] += 1
    return {
        "format": "diagnostic-counts-v1",
        "rows": rows,
        "unknown": unknown,
        "malformed": malformed,
        "events": groups,
        "interpretation": "Observed log rows only; not verified actions, causes or device health.",
    }


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", help="Local UTF-8 text log")
    args = parser.parse_args(argv)
    try:
        with open(args.input, "rb") as source:
            result = summarize(source.read(MAX_BYTES + 1))
    except (OSError, ValueError):
        # Do not echo user paths or input bytes into shareable output.
        print("Diagnostic unavailable: unreadable or invalid input.", file=sys.stderr)
        return 2
    print(json.dumps(result, sort_keys=True, ensure_ascii=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
