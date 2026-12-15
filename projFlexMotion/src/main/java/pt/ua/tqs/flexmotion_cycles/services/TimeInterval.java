package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

record TimeInterval(Instant start, Instant end) {

    TimeInterval clippedTo(TimeInterval bounds) {
        Instant from = start.isAfter(bounds.start) ? start : bounds.start;
        Instant to = end.isBefore(bounds.end) ? end : bounds.end;
        return new TimeInterval(from, to.isBefore(from) ? from : to);
    }

    Duration length() {
        return Duration.between(start, end);
    }

    static List<TimeInterval> merge(List<TimeInterval> intervals) {
        List<TimeInterval> merged = new ArrayList<>();
        intervals.stream().sorted(Comparator.comparing(TimeInterval::start)).forEach(next -> {
            int last = merged.size() - 1;
            if (last >= 0 && !next.start.isAfter(merged.get(last).end)) {
                TimeInterval current = merged.get(last);
                merged.set(last, new TimeInterval(current.start,
                        next.end.isAfter(current.end) ? next.end : current.end));
            } else {
                merged.add(next);
            }
        });
        return merged;
    }
}
