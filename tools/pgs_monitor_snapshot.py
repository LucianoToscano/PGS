"""Read-only monitor candidate; no network, device connection or remote commands."""
from dataclasses import dataclass
from typing import Optional

@dataclass(frozen=True)
class Snapshot:
    connected: bool
    sampled_ms: int
    session_active: bool
    observed_count: Optional[int]

def view(snapshot: Snapshot, now_ms: int, max_age_ms: int = 5000) -> dict:
    if max_age_ms < 0:
        raise ValueError("invalid age")
    if not snapshot.connected:
        return {"status": "disconnected", "count": None}
    if snapshot.sampled_ms < 0 or now_ms < snapshot.sampled_ms or now_ms - snapshot.sampled_ms > max_age_ms:
        return {"status": "stale", "count": None}
    count = snapshot.observed_count
    if type(count) is not int or count < 0:
        count = None
    return {"status": "active" if snapshot.session_active else "idle", "count": count}
