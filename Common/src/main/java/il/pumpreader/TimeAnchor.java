package il.pumpreader;

/**
 * Works out when a glucose record was really measured. The pump returns its LAST record, which may be old,
 * and dates it only in minutes since the sensor session began. We learn the session start from records we
 * saw appear between two close polls; until then the measurement time is reported as unknown.
 */
final class TimeAnchor {
    static final long UNKNOWN = -1;
    private static final long MAX_GAP_MS = 4 * 60_000L;
    private int lastOffset = -1;
    private long lastPoll;
    private long start = Long.MAX_VALUE;

    /** @return measurement time on the same clock as {@code now}, or UNKNOWN. */
    long observe(int offsetMin, long now) {
        if (lastOffset >= 0 && offsetMin < lastOffset) {
            start = Long.MAX_VALUE;
            lastOffset = -1;
        }
        boolean appeared = lastOffset >= 0 && offsetMin > lastOffset && now - lastPoll <= MAX_GAP_MS;
        if (appeared) start = now - offsetMin * 60_000L;
        lastOffset = offsetMin;
        lastPoll = now;
        if (start == Long.MAX_VALUE) return UNKNOWN;
        return Math.min(now, start + offsetMin * 60_000L);
    }
}
