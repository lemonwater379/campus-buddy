package com.campusbuddy.service;

import com.campusbuddy.controller.ApiSupport;
import com.campusbuddy.controller.ApiV1Controller;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CreditServiceSettlementTest {
    private static final LocalDateTime CUTOFF = LocalDateTime.of(2098, 6, 1, 10, 0, 0);
    private final ObjectMapper mapper = new ObjectMapper();
    private JdbcTemplate jdbc;
    private CreditService credit;
    private long userId;

    @BeforeEach
    void setUp() {
        String databaseUrl = System.getenv("CB_CREDIT_TEST_DB_URL");
        assertNotNull(databaseUrl, "Run only against the isolated credit test database");
        assertTrue(databaseUrl.startsWith("jdbc:mysql://127.0.0.1:3306/cb_governance_credit?"));
        var source = new DriverManagerDataSource(databaseUrl,
                System.getenv("CB_CREDIT_TEST_DB_USER"), System.getenv("CB_CREDIT_TEST_DB_PASSWORD"));
        jdbc = new JdbcTemplate(source);
        assertEquals("cb_governance_credit", jdbc.queryForObject("SELECT DATABASE()", String.class));
        credit = new CreditService(jdbc, new DataSourceTransactionManager(source), mapper, 10080);
        userId = newUser();
    }

    @Test
    void creditResponseCountsCurrentPendingFactsAndKeepsOwnerPagination() throws Exception {
        long first = attendance(userId, "PRESENT", CUTOFF, 0);
        long second = attendance(userId, "ABSENT_VERIFIED", CUTOFF, 1);
        long zeroDelta = attendance(userId, "EXEMPT", CUTOFF, 2);
        jdbc.update("UPDATE attendance SET finalized_at=NULL WHERE id=?", zeroDelta);
        long anotherUser = newUser();
        attendance(anotherUser, "PRESENT", CUTOFF, 3);
        JsonNode pending = response(userId, 1, 1);
        assertTrue(pending.has("pendingCount"), pending.toString());
        assertEquals(3, pending.get("pendingCount").asInt());
        assertEquals(1, response(anotherUser, 1, 1).get("pendingCount").asInt());
        assertTrue(credit.settleOne(first, CUTOFF.plusSeconds(1)));
        assertTrue(credit.settleOne(second, CUTOFF.plusSeconds(1)));
        JsonNode page = response(userId, 1, 1);
        assertEquals(90, page.get("score").asInt());
        assertEquals(1, page.get("pendingCount").asInt());
        assertEquals(2, page.get("entries").get("total").asInt());
        assertEquals(1, page.get("entries").get("items").size());
        assertEquals(1, response(userId, 2, 1).get("pendingCount").asInt());
        correct(first, "ABSENT_VERIFIED", CUTOFF.plusDays(7));
        assertEquals(2, response(userId, 1, 1).get("pendingCount").asInt());
    }

    @Test
    void directSettlementWaitsForNextSecondAndRemainsIdempotent() {
        long attendanceId = attendance(userId, "ABSENT_VERIFIED", CUTOFF, 0);
        assertFalse(credit.settleOne(attendanceId, CUTOFF.minusNanos(1)));
        assertFalse(credit.settleOne(attendanceId, CUTOFF));
        assertFalse(credit.settleOne(attendanceId, CUTOFF.plusNanos(999_999_999)));
        assertEquals(0, entryCount(attendanceId));
        assertTrue(credit.settleOne(attendanceId, CUTOFF.plusSeconds(1)));
        assertEquals(90, credit.currentScore(userId));
        assertFalse(credit.settleOne(attendanceId, CUTOFF.plusSeconds(2)));
        assertEquals(1, entryCount(attendanceId));
    }

    @Test
    void sweepSettlementWaitsForNextSecond() {
        long attendanceId = attendance(userId, "ABSENT_VERIFIED", CUTOFF, 0);
        credit.settleSweep(CUTOFF.plusNanos(999_999_999));
        assertEquals(0, entryCount(attendanceId));
        credit.settleSweep(CUTOFF.plusSeconds(1));
        assertEquals(1, entryCount(attendanceId));
        credit.settleSweep(CUTOFF.plusSeconds(2));
        assertEquals(1, entryCount(attendanceId));
    }

    @Test
    void correctionWaitsForNextSecondThenReplaysAndAuditsOnce() throws Exception {
        long earlier = attendance(userId, "PRESENT", CUTOFF, 0);
        long later = attendance(userId, "ABSENT_VERIFIED", CUTOFF, 1);
        assertTrue(credit.settleOne(earlier, CUTOFF.plusSeconds(1)));
        assertTrue(credit.settleOne(later, CUTOFF.plusSeconds(1)));
        assertEquals(90, credit.currentScore(userId));
        LocalDateTime revisedCutoff = CUTOFF.plusDays(7);
        long revisionId = correct(earlier, "ABSENT_VERIFIED", revisedCutoff);
        try (MockedStatic<LocalDateTime> clock = mockStatic(LocalDateTime.class, CALLS_REAL_METHODS)) {
            clock.when(LocalDateTime::now).thenReturn(revisedCutoff.plusNanos(999_999_999));
            assertFalse(credit.recalcUser(userId, revisionId));
            assertEquals(90, credit.currentScore(userId));
            clock.when(LocalDateTime::now).thenReturn(revisedCutoff.plusSeconds(1));
            assertTrue(credit.recalcUser(userId, revisionId));
            assertFalse(credit.recalcUser(userId, revisionId));
        }
        assertEquals(80, credit.currentScore(userId));
        assertEquals(0, response(userId, 1, 10).get("pendingCount").asInt());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM credit_recalc_history WHERE user_id=?",
                Integer.class, userId));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM attendance_revision WHERE attendance_id=?",
                Integer.class, earlier));
    }

    @Test
    void sweepRecalculationUsesItsCapturedBusinessTime() {
        long attendanceId = attendance(userId, "PRESENT", CUTOFF, 0);
        assertTrue(credit.settleOne(attendanceId, CUTOFF.plusSeconds(1)));
        LocalDateTime revisedCutoff = CUTOFF.plusDays(7);
        correct(attendanceId, "ABSENT_VERIFIED", revisedCutoff);
        try (MockedStatic<LocalDateTime> clock = mockStatic(LocalDateTime.class, CALLS_REAL_METHODS)) {
            clock.when(LocalDateTime::now).thenReturn(revisedCutoff.plusDays(1));
            credit.settleSweep(revisedCutoff.plusNanos(999_999_999));
            assertEquals(100, credit.currentScore(userId));
            clock.when(LocalDateTime::now).thenReturn(revisedCutoff.minusDays(1));
            credit.settleSweep(revisedCutoff.plusSeconds(1));
        }
        assertEquals(90, credit.currentScore(userId));
    }

    @Test
    void unresolvedAppealRemainsPendingAfterExpiry() throws Exception {
        long attendanceId = attendance(userId, "ABSENT_VERIFIED", CUTOFF, 0);
        long revisionId = jdbc.queryForObject("SELECT id FROM attendance_revision WHERE attendance_id=?",
                Long.class, attendanceId);
        jdbc.update("INSERT INTO governance_decision(decision_type,subject_user_id,attendance_revision_id) "
                + "VALUES ('ATTENDANCE',?,?)", userId, revisionId);
        long decisionId = jdbc.queryForObject("SELECT id FROM governance_decision WHERE attendance_revision_id=?",
                Long.class, revisionId);
        jdbc.update("INSERT INTO appeal(applicant_id,decision_id,reason) VALUES (?,?,'credit regression')",
                userId, decisionId);
        assertFalse(credit.settleOne(attendanceId, CUTOFF.plusSeconds(1)));
        credit.settleSweep(CUTOFF.plusSeconds(2));
        assertEquals(0, entryCount(attendanceId));
        JsonNode pending = response(userId, 1, 10);
        assertTrue(pending.has("pendingCount"), pending.toString());
        assertEquals(1, pending.get("pendingCount").asInt());
        jdbc.update("UPDATE appeal SET state='UPHELD' WHERE decision_id=?", decisionId);
        assertTrue(credit.settleOne(attendanceId, CUTOFF.plusSeconds(3)));
        assertEquals(0, response(userId, 1, 10).get("pendingCount").asInt());
    }

    private JsonNode response(long owner, int page, int pageSize) throws Exception {
        AuthService auth = mock(AuthService.class);
        when(auth.userId("Bearer credit-test")).thenReturn(owner);
        when(auth.me(owner)).thenReturn(Map.of("status", "ACTIVE"));
        var controller = new ApiV1Controller(jdbc, auth, mock(BuddyService.class),
                mock(IdempotencyService.class), new ApiSupport(mapper), mock(AttendanceService.class),
                credit, mock(GovernanceService.class));
        return mapper.readTree(controller.myCredit(page, pageSize, "Bearer credit-test").getBody()).get("data");
    }

    private long newUser() {
        String account = "cr_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        jdbc.update("INSERT INTO app_user(account,password_hash,nickname) VALUES (?,'test-only','信用回归')", account);
        return jdbc.queryForObject("SELECT id FROM app_user WHERE account=?", Long.class, account);
    }

    private long attendance(long owner, String result, LocalDateTime cutoff, int ordering) {
        String title = "[credit-regression]" + UUID.randomUUID().toString().substring(0, 12);
        LocalDateTime end = CUTOFF.minusDays(10).plusMinutes(ordering);
        jdbc.update("INSERT INTO activity(organizer_id,title,category,description,location,capacity,deadline,"
                        + "start_time,end_time,status) VALUES (?,?,'学习组','信用回归','测试地点',2,?,?,?,'ENDED')",
                owner, title, Timestamp.valueOf(end.minusHours(2)), Timestamp.valueOf(end.minusHours(1)), Timestamp.valueOf(end));
        long activityId = jdbc.queryForObject("SELECT id FROM activity WHERE title=?", Long.class, title);
        jdbc.update("INSERT INTO participation(activity_id,user_id,status) VALUES (?,?,'FORMAL')", activityId, owner);
        long participationId = jdbc.queryForObject("SELECT id FROM participation WHERE activity_id=? AND user_id=?",
                Long.class, activityId, owner);
        jdbc.update("INSERT INTO attendance(participation_id,activity_id,user_id,result,finalized_at) VALUES (?,?,?,?,?)",
                participationId, activityId, owner, result, Timestamp.valueOf(cutoff.minusDays(7)));
        long attendanceId = jdbc.queryForObject("SELECT id FROM attendance WHERE participation_id=?", Long.class, participationId);
        jdbc.update("INSERT INTO attendance_revision(attendance_id,version,result,reason,available_at,appeal_until) "
                        + "VALUES (?,1,?,'credit regression',?,?)", attendanceId, result,
                Timestamp.valueOf(cutoff.minusDays(7)), Timestamp.valueOf(cutoff));
        return attendanceId;
    }

    private long correct(long attendanceId, String result, LocalDateTime cutoff) {
        jdbc.update("UPDATE attendance SET result=?,version=version+1 WHERE id=?", result, attendanceId);
        jdbc.update("INSERT INTO attendance_revision(attendance_id,version,result,reason,available_at,appeal_until) "
                        + "SELECT id,version,?,'corrected fact',?,? FROM attendance WHERE id=?", result,
                Timestamp.valueOf(cutoff.minusDays(7)), Timestamp.valueOf(cutoff), attendanceId);
        return jdbc.queryForObject("SELECT id FROM attendance_revision WHERE attendance_id=? ORDER BY version DESC LIMIT 1",
                Long.class, attendanceId);
    }

    private int entryCount(long attendanceId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM credit_entry WHERE attendance_id=?", Integer.class, attendanceId);
    }
}
