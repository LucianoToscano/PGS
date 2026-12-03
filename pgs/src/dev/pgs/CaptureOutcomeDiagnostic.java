package dev.pgs;
/** Independent diagnostic; does not trigger captures or update counters. */
final class CaptureOutcomeDiagnostic {
    enum Outcome { ATTEMPT, CONFIRMED, FLED, RETRY, CANCELLED, ERROR, UNKNOWN }
    static Outcome classify(String phase, int result) {
        if (phase == null) return Outcome.UNKNOWN;
        switch (phase) {
            case "queued": case "tap": case "encounter": case "berry":
            case "berry-result": case "throw": return Outcome.ATTEMPT;
            case "catch-result":
                if (result == 1) return Outcome.CONFIRMED;
                if (result == 3) return Outcome.FLED;
                if (result == 2 || result == 4) return Outcome.RETRY;
                return Outcome.UNKNOWN;
            case "caught": return Outcome.CONFIRMED;
            case "fled": return Outcome.FLED;
            case "stopped": case "gone": return Outcome.CANCELLED;
            case "error": return Outcome.ERROR;
            default: return Outcome.UNKNOWN;
        }
    }
    private CaptureOutcomeDiagnostic() {}
}
