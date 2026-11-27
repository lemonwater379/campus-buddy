package com.campusbuddy.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ApiSupportContractTest {
    private final ApiSupport support = new ApiSupport(new ObjectMapper());

    @Test
    void envelopeKeepsMessageAndProvidesDesignMsgAlias() {
        Map<String, Object> envelope = support.error("VALIDATION", "参数不正确", Map.of());
        assertEquals("参数不正确", envelope.get("msg"));
        assertEquals(envelope.get("message"), envelope.get("msg"));
        assertNotNull(envelope.get("traceId"));
    }

    @Test
    void serverTimeIncludesShanghaiOffset() {
        String serverTime = (String) support.ok(Map.of()).get("serverTime");
        assertEquals(ZoneOffset.ofHours(8), OffsetDateTime.parse(serverTime).getOffset());
    }

    @Test
    void allNestedIdentityValuesRemainPreciseStrings() {
        long largeId = 9007199254740993L;
        Object actual = ApiSupport.deepStringifyIds(Map.of(
                "decision_id", largeId, "actor_id", largeId, "decided_by", largeId,
                "decisionId", largeId, "evidence_ids", List.of(largeId),
                "items", List.of(Map.of("attendance_revision_id", largeId, "version", 2)),
                "total", 3, "score", 100));
        assertEquals(Map.of("decision_id", Long.toString(largeId), "actor_id", Long.toString(largeId),
                "decided_by", Long.toString(largeId), "decisionId", Long.toString(largeId),
                "evidence_ids", List.of(Long.toString(largeId)),
                "items", List.of(Map.of("attendance_revision_id", Long.toString(largeId), "version", 2)),
                "total", 3, "score", 100), actual);
    }
}
