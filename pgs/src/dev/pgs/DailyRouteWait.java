package dev.pgs;

/** Give the player time to return to the map before counting down the route list. */
final class DailyRouteWait {
    enum State { WAIT_FOR_MAP, TRY_ROUTE, MAP_TIMEOUT, LIST_TIMEOUT }
    private long began, visibleSince;

    void begin(long now) { began = now; visibleSince = -1; }

    State sample(boolean mapVisible, long now) {
        if (!mapVisible || visibleSince < 0) {
            if (now - began >= 300_000L) return State.MAP_TIMEOUT;
            if (!mapVisible) { visibleSince = -1; return State.WAIT_FOR_MAP; }
            visibleSince = now;
        }
        return now - visibleSince >= 30_000L ? State.LIST_TIMEOUT : State.TRY_ROUTE;
    }
}
