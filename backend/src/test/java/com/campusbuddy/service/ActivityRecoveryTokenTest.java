package com.campusbuddy.service;

import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ActivityRecoveryTokenTest {
    @Test
    void canonicalSnapshotIgnoresMapOrderAndJdbcTimestampRepresentation() {
        var signer = new ConflictSnapshotToken();
        var time = LocalDateTime.of(2026, 12, 10, 10, 0);
        Map<String, Object> first = new LinkedHashMap<>();
        first.put("title", "学习组");
        first.put("start_time", Timestamp.valueOf(time));
        Map<String, Object> second = new LinkedHashMap<>();
        second.put("start_time", time);
        second.put("title", "学习组");
        assertEquals(signer.sign(List.of(first)), signer.sign(List.of(second)));
    }

    @Test
    void lengthPrefixesAndNullMarkersPreventAmbiguousSnapshots() {
        var signer = new ConflictSnapshotToken();
        Map<String, Object> absent = new LinkedHashMap<>();
        absent.put("value", null);
        assertNotEquals(signer.sign(List.of(absent)), signer.sign(List.of(Map.of("value", ""))));
        assertNotEquals(signer.sign(List.of(Map.of("left", "a:b", "right", "c"))),
                signer.sign(List.of(Map.of("left", "a", "right", "b:c"))));
    }

    @Test
    void forgedTokensAndTokensFromAnotherProcessAreRejected() {
        var signer = new ConflictSnapshotToken();
        var snapshot = List.<Map<String, Object>>of(Map.of("user_id", 1L, "activity_id", 2L));
        String token = signer.sign(snapshot);
        assertTrue(signer.matches(token, token));
        assertFalse(signer.matches(token, null));
        assertFalse(signer.matches(token, token + "x"));
        String altered = (token.startsWith("A") ? "B" : "A") + token.substring(1);
        assertFalse(signer.matches(token, altered));
        assertFalse(signer.matches(token, new ConflictSnapshotToken().sign(snapshot)));
    }
}
