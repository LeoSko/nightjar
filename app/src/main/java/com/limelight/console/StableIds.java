package com.limelight.console;

import java.util.HashMap;
import java.util.Map;

/** An adapter's stable ids: each key keeps the id it got first, so a refresh keeps the focused card focused. */
final class StableIds {
    private final Map<String, Long> ids = new HashMap<>();

    long of(String key) {
        Long id = ids.get(key);
        if (id == null) {
            id = (long) ids.size() + 1;
            ids.put(key, id);
        }
        return id;
    }
}
