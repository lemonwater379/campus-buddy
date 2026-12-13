package com.campusbuddy.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.MockedStatic;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real BuddyService and all its private collaborators; only the JDBC boundary is mocked.
 * TEST fixtures never access a network or a database. Infeasible syntactic paths stay visible.
 */
class BuddyServiceSignupTest {
    private Fixture f;
    private BuddyService service;

    @BeforeEach
    void setUp() throws Exception {
        f = new Fixture();
        service = new BuddyService(f.jdbc, 120, 8, 22);
    }

    private Map<String, Object> signup() { return signup(false, false); }
    private Map<String, Object> signup(boolean conflict, boolean conditions) {
        return service.signup(100L, 200L, conflict, conditions);
    }
    private void formal(Map<String, Object> result) {
        assertEquals("FORMAL", result.get("my_status"));
        assertEquals(501L, result.get("participation_id"));
        assertNotNull(f.own.get("joined_at"));
        assertNull(f.own.get("queued_at"));
        assertEquals(1L, f.events("SIGNUP_FORMAL"));
        assertTrue(((Number) result.get("formal")).intValue() <= ((Number) f.act.get("capacity")).intValue());
    }
    private void waiting(Map<String, Object> result, Integer rank) {
        assertEquals("WAITING", result.get("my_status"));
        assertEquals(rank, result.get("my_rank"));
        assertNotNull(f.own.get("queued_at"));
        assertNull(f.own.get("joined_at"));
        assertEquals(1L, f.events("SIGNUP_WAITING"));
        assertEquals(0, f.conflictQueries);
    }
    private void coded(String code, String message) {
        CodedException e = assertThrows(CodedException.class, this::signup);
        assertEquals(code, e.code());
        assertEquals(message, e.getMessage());
        assertEquals(0, f.partWrites());
    }
    private void validation() {
        ValidationException e = assertThrows(ValidationException.class, this::signup);
        assertEquals("请先确认已阅读参与条件", e.getMessage());
        assertEquals("请先确认已阅读参与条件", e.fieldErrors().get("conditions_confirmed"));
        assertEquals(0, f.partWrites());
    }
    private void idempotent(String status) {
        f.existing(status);
        f.act.put("conditions", "TEST explicit conditions");
        if ("WAITING".equals(status)) f.waitingBase = 1;
        if ("INVITED".equals(status)) f.reservedBase = 1;
        Map<String, Object> result = signup();
        assertEquals(status, result.get("my_status"));
        assertEquals(501L, result.get("participation_id"));
        assertEquals(0, f.writes.size());
        assertEquals(1, f.mutexWrites.size());
        assertEquals(0, f.conflictQueries);
        if ("INVITED".equals(status)) assertEquals(801L, result.get("invitation_id"));
    }

    @Test @DisplayName("TC-W01 P01 new FORMAL baseline")
    void TC_W01() {
        formal(signup());
        assertEquals(1L, f.writeCount("INSERT INTO participation("));
        assertEquals(2L, f.writeCount("INSERT INTO notification("));
        admissionOrder();
        assertEquals("INSERT INTO user_admission_lock(user_id) VALUES (?) " +
                "ON CONFLICT (user_id) DO UPDATE SET user_id=EXCLUDED.user_id", f.mutexWrites.get(0).sql);
        assertEquals(1, f.conflictQueries);
        assertTrue(f.writes.stream().filter(c -> c.sql.startsWith("INSERT INTO notification("))
                .allMatch(c -> c.args[4].toString().contains("TEST activity") && c.args[4].toString().contains("TEST location")));
    }
    @Test @DisplayName("TC-W02 P02 one expiry, one batch promote")
    void TC_W02() {
        f.expiredCount = 1;
        formal(signup());
        assertEquals(1L, f.events("INVITE_EXPIRED"));
        assertEquals(1L, f.writeCount("UPDATE invitation SET status='EXPIRED'"));
        assertEquals(1, f.promoteQueries);
    }
    @Test @DisplayName("TC-W03 P03 two expiries, one batch promote")
    void TC_W03() {
        f.expiredCount = 2;
        formal(signup());
        assertEquals(2L, f.events("INVITE_EXPIRED"));
        assertEquals(2L, f.writeCount("UPDATE invitation SET status='EXPIRED'"));
        assertEquals(1, f.promoteQueries);
    }
    @Test @DisplayName("TC-W04 P04 CANCELLED")
    void TC_W04() { f.act.put("status", "CANCELLED"); coded("ACTIVITY_CANCELLED", "活动已取消，无法报名"); }
    @Test @DisplayName("TC-W05 P05 READY")
    void TC_W05() { f.act.put("status", "READY"); coded("ACTIVITY_NOT_OPEN", "活动不在报名期"); }
    @Test @DisplayName("TC-W06 P06 deadline passed")
    void TC_W06() { f.act.put("deadline", f.now.minusSeconds(1)); coded("SIGNUP_DEADLINE_PASSED", "已过报名截止时间"); }
    @Test @DisplayName("TC-W07 P07 FORMAL idempotence before condition gate")
    void TC_W07() { idempotent("FORMAL"); }
    @Test @DisplayName("TC-W08 P08 WITHDRAWN reuse to FORMAL")
    void TC_W08() {
        f.existing("WITHDRAWN"); formal(signup());
        assertEquals(1L, f.writeCount("UPDATE participation SET status=?"));
        assertEquals(0L, f.writeCount("INSERT INTO participation("));
        assertEquals("WITHDRAWN", f.event("SIGNUP_FORMAL").args[4]);
    }
    @Test @DisplayName("TC-W09 P09 nonblank conditions not confirmed")
    void TC_W09() { f.act.put("conditions", "TEST read me"); validation(); }
    @Test @DisplayName("TC-W10 P10 full capacity inserts WAITING")
    void TC_W10() { f.formalBase = 2; waiting(signup(), 1); assertEquals(1L, f.writeCount("INSERT INTO participation(")); }
    @Test @DisplayName("TC-W11 P11 explicit confirmation event")
    void TC_W11() {
        formal(signup(false, true));
        assertEquals(1L, f.events("CONDITIONS_CONFIRMED"));
        assertTrue(f.event("CONDITIONS_CONFIRMED").args[6].toString().contains("conditions_confirmed=true; confirmed_at="));
    }
    @Test @DisplayName("TC-W12 P12 organizer signs up without duplicate notify")
    void TC_W12() {
        f.act.put("organizer_id", 200L); formal(signup());
        assertEquals(1L, f.writeCount("INSERT INTO notification("));
        assertFalse(f.writes.stream().filter(c -> c.sql.startsWith("INSERT INTO notification("))
                .findFirst().orElseThrow().args[4].toString().contains("联系组织者"));
    }
    @Test @DisplayName("TC-W13 P13 rank query omission fault injection")
    void TC_W13() {
        f.formalBase = 2; f.omitRank = true;
        Map<String, Object> result = signup();
        assertEquals("WAITING", result.get("my_status"));
        assertNull(result.get("my_rank"));
        assertTrue(f.writes.stream().anyMatch(c -> c.sql.startsWith("INSERT INTO notification(") && c.args[4].toString().contains("第 1 名")));
        assertEquals(0, f.conflictQueries);
    }
    @Test @DisplayName("TC-W14 P14 WITHDRAWN requeues with fresh time")
    void TC_W14() {
        f.existing("WITHDRAWN"); f.formalBase = 2;
        Object previous = f.own.get("queued_at");
        waiting(signup(), 1);
        assertNotEquals(previous, f.own.get("queued_at"));
        assertEquals(1L, f.writeCount("UPDATE participation SET status=?"));
        assertEquals("WITHDRAWN", f.event("SIGNUP_WAITING").args[4]);
    }
    @Test @DisplayName("TC-W15 P15 reapplication conditions rejection")
    void TC_W15() {
        f.existing("WITHDRAWN"); f.act.put("conditions", "TEST condition"); validation();
        assertEquals("WITHDRAWN", f.own.get("status"));
    }

    @Disabled("P16 infeasible: N19 sets FORMAL but N21 takes non-FORMAL and N24 takes WAITING; status is immutable")
    @Test @DisplayName("TC-W16 P16 infeasible syntactic basis vector") void TC_W16() {}
    @Disabled("P17 infeasible: N20 sets WAITING but N27 and N38 require FORMAL")
    @Test @DisplayName("TC-W17 P17 infeasible syntactic basis vector") void TC_W17() {}
    @Disabled("P18 infeasible: N19/N22 require FORMAL while N24 requires WAITING")
    @Test @DisplayName("TC-W18 P18 infeasible syntactic basis vector") void TC_W18() {}
    @Disabled("P19 infeasible: N13 empty existing list but N23 takes reuse; existing is not mutated")
    @Test @DisplayName("TC-W19 P19 infeasible syntactic basis vector") void TC_W19() {}
    @Disabled("P20 infeasible: N19 FORMAL conflicts with N24 WAITING and N27 non-FORMAL")
    @Test @DisplayName("TC-W20 P20 infeasible syntactic basis vector") void TC_W20() {}
    @Disabled("P21 infeasible: N13 empty list cannot take N23 reuse, and N19 FORMAL cannot skip N22")
    @Test @DisplayName("TC-W21 P21 infeasible syntactic basis vector") void TC_W21() {}
    @Disabled("P22 infeasible: N19 FORMAL cannot take N38 SIGNUP_WAITING, nor N24 WAITING")
    @Test @DisplayName("TC-W22 P22 infeasible syntactic basis vector") void TC_W22() {}

    @Test @DisplayName("TC-W23 OR WAITING idempotence") void TC_W23() { idempotent("WAITING"); }
    @Test @DisplayName("TC-W24 OR INVITED idempotence") void TC_W24() { idempotent("INVITED"); }
    @Test @DisplayName("TC-W25 conditions null") void TC_W25() { f.act.put("conditions", null); formal(signup()); }
    @Test @DisplayName("TC-W26 conditions blank") void TC_W26() { f.act.put("conditions", "   "); formal(signup()); }
    @Test @DisplayName("TC-W27 conditions type defensive fault injection") void TC_W27() { f.act.put("conditions", 7); formal(signup()); }
    @Test @DisplayName("TC-W28 conditions explicitly confirmed")
    void TC_W28() { f.act.put("conditions", "TEST read me"); formal(signup(false, true)); assertEquals(1L, f.events("CONDITIONS_CONFIRMED")); }
    @Test @DisplayName("TC-W29 queue prevents jumping a vacancy")
    void TC_W29() { f.waitingBase = 1; waiting(signup(), 2); assertEquals(0, f.formalBase); }
    @Test @DisplayName("TC-W30 EXPIRED record reuse")
    void TC_W30() { f.existing("EXPIRED"); formal(signup()); assertEquals("EXPIRED", f.event("SIGNUP_FORMAL").args[4]); }
    @Test @DisplayName("TC-W31 exact deadline second")
    void TC_W31() {
        LocalDateTime fixed = LocalDateTime.of(2030, 1, 2, 10, 0, 0);
        f.act.put("deadline", fixed);
        try (MockedStatic<LocalDateTime> clock = mockStatic(LocalDateTime.class, CALLS_REAL_METHODS)) {
            clock.when(LocalDateTime::now).thenReturn(fixed);
            coded("SIGNUP_DEADLINE_PASSED", "已过报名截止时间");
        }
    }
    @Test @DisplayName("TC-W32 effective reservations fill capacity")
    void TC_W32() { f.reservedBase = 2; waiting(signup(), 1); }
    @Test @DisplayName("TC-W33 time conflict explicitly confirmed with current snapshot")
    void TC_W33() {
        f.conflicts = List.of(f.conflict());
        ConflictException conflict = assertThrows(ConflictException.class, () -> signup(true, false));
        assertTrue(f.writes.isEmpty());
        Map<?, ?> data = (Map<?, ?>) conflict.data();
        assertEquals(true, data.get("confirm_required"));
        formal(service.signup(100L, 200L, true, false, data.get("conflictToken").toString()));
        assertEquals(2, f.conflictQueries);
    }
    @Test @DisplayName("TC-W34 removal restriction lifted")
    void TC_W34() { f.removalEvent = "MEMBER_REMOVAL_LIFTED"; formal(signup()); }
    @Test @DisplayName("TC-W35 formal signup notice promises change or cancellation updates")
    void TC_W35() {
        formal(signup());
        String content = f.writes.stream()
                .filter(c -> c.sql.startsWith("INSERT INTO notification("))
                .filter(c -> Long.valueOf(200L).equals(c.args[0]))
                .findFirst().orElseThrow().args[4].toString();
        assertTrue(content.contains("时间如有变动或取消会第一时间通知你。"), content);
        assertTrue(content.contains("组织者回复后会在通知里提醒你。"), content);
    }
    @Test @DisplayName("TC-W36 participant withdrawal notice includes activity time and location")
    void TC_W36() {
        f.existing("FORMAL");
        Map<String, Object> result = service.withdraw(501L, 200L, true, null);
        assertEquals("WITHDRAWN", result.get("status"));
        String content = f.writes.stream()
                .filter(c -> c.sql.startsWith("INSERT INTO notification("))
                .filter(c -> Long.valueOf(200L).equals(c.args[0]))
                .findFirst().orElseThrow().args[4].toString();
        assertAll(
                () -> assertTrue(content.contains("TEST activity"), content),
                () -> assertTrue(content.contains("时间 "), content),
                () -> assertTrue(content.contains("地点 TEST location"), content));
    }
    @Test @DisplayName("TC-W37 organizer self signup also receives change or cancellation explanation")
    void TC_W37() {
        f.act.put("organizer_id", 200L);
        formal(signup());
        String content = f.writes.stream()
                .filter(c -> c.sql.startsWith("INSERT INTO notification("))
                .findFirst().orElseThrow().args[4].toString();
        assertTrue(content.contains("时间如有变动或取消会第一时间通知你。"), content);
        assertFalse(content.contains("联系组织者"), content);
        assertEquals(1L, f.writeCount("INSERT INTO notification("));
    }

    @Test
    void mysqlSignupAcquiresAdmissionMutexWithAtomicUpsert() throws Exception {
        f = new Fixture("MySQL");
        service = new BuddyService(f.jdbc, 120, 8, 22);
        formal(signup());
        admissionOrder();
        assertEquals("INSERT INTO user_admission_lock(user_id) VALUES (?) " +
                "ON DUPLICATE KEY UPDATE user_id=user_id", f.mutexWrites.get(0).sql);
    }

    @Test
    void acceptAcquiresAdmissionMutexBeforeActivityAndConflictDecisions() {
        f.existing("INVITED");
        f.reservedBase = 1;
        f.conflicts = List.of(f.conflict());
        assertThrows(ConflictException.class, () -> service.respondInvitation(801L, 200L, true, false));
        admissionOrder();
        assertEquals(1, f.conflictQueries);
        assertTrue(f.writes.isEmpty());
        assertEquals("INVITED", f.own.get("status"));
    }

    @Test
    void rejectDoesNotAcquireAdmissionMutex() {
        f.existing("INVITED");
        f.invitationStatus = "INVALID";
        assertThrows(IllegalStateException.class, () -> service.respondInvitation(801L, 200L, false, false));
        assertEquals("SELECT participation_id FROM invitation WHERE id=?", f.queries.get(0).sql);
        assertTrue(f.mutexWrites.isEmpty());
        assertTrue(f.queries.stream().noneMatch(call -> call.sql.startsWith("SELECT id FROM app_user")));
        assertTrue(f.writes.isEmpty());
    }

    @Test
    void signupMutexFailurePropagatesBeforeActivityReads() {
        f.failWritePrefix = "INSERT INTO user_admission_lock(";
        f.writeFailure = new CannotAcquireLockException("TEST mutex lock failed");
        assertSame(f.writeFailure, assertThrows(CannotAcquireLockException.class, this::signup));
        assertEquals(1, f.mutexWrites.size());
        assertEquals(1, f.queries.size());
        assertEquals("SELECT id FROM app_user WHERE id=? FOR SHARE", f.queries.get(0).sql);
        assertTrue(f.writes.isEmpty());
    }

    @Test
    void acceptMutexFailurePropagatesBeforeLocatorReads() {
        f.failWritePrefix = "INSERT INTO user_admission_lock(";
        f.writeFailure = new CannotAcquireLockException("TEST mutex lock failed");
        assertSame(f.writeFailure, assertThrows(CannotAcquireLockException.class,
                () -> service.respondInvitation(801L, 200L, true, false)));
        assertEquals(1, f.mutexWrites.size());
        assertEquals(1, f.queries.size());
        assertEquals("SELECT id FROM app_user WHERE id=? FOR SHARE", f.queries.get(0).sql);
        assertTrue(f.writes.isEmpty());
    }

    private void admissionOrder() {
        assertEquals("SELECT id FROM app_user WHERE id=? FOR SHARE", f.calls.get(0).sql);
        assertArrayEquals(new Object[]{200L}, f.calls.get(0).args);
        assertEquals(1, f.mutexWrites.size());
        Call mutex = f.mutexWrites.get(0);
        assertSame(mutex, f.calls.get(1));
        assertArrayEquals(new Object[]{200L}, mutex.args);
        int activityLock = f.calls.stream().map(Call::sql).toList()
                .indexOf("SELECT * FROM activity WHERE id=? FOR UPDATE");
        assertTrue(activityLock > 1);
        for (int callIndex = 0; callIndex < f.calls.size(); callIndex++) {
            String sql = f.calls.get(callIndex).sql;
            if (sql.startsWith("SELECT COUNT(*) FROM participation")
                    || sql.startsWith("SELECT COUNT(*) FROM invitation")
                    || sql.startsWith("SELECT a.id AS activity_id")) assertTrue(callIndex > activityLock, sql);
        }
        assertTrue(f.queries.stream().noneMatch(call -> call.sql.equals("SELECT id FROM app_user WHERE id=? FOR UPDATE")));
    }

    @Test @DisplayName("TC-E01 missing activity propagates EmptyResultDataAccessException")
    void TC_E01() {
        f.queryFailure = new EmptyResultDataAccessException(1);
        f.failQueryPrefix = "SELECT * FROM activity WHERE id=? FOR UPDATE";
        assertSame(f.queryFailure, assertThrows(EmptyResultDataAccessException.class, this::signup));
        assertEquals(1, f.mutexWrites.size());
        assertTrue(f.writes.isEmpty());
    }
    @Test @DisplayName("TC-E02 ConflictException carries normalized conflict data")
    void TC_E02() {
        f.conflicts = List.of(f.conflict());
        ConflictException e = assertThrows(ConflictException.class, this::signup);
        assertEquals("报名时间与已有活动冲突", e.getMessage());
        assertTrue(e.data() instanceof Map<?, ?>);
        Map<?, ?> data = (Map<?, ?>) e.data();
        assertTrue(data.get("conflicts") instanceof List<?>);
        Map<?, ?> conflict = (Map<?, ?>) ((List<?>) data.get("conflicts")).get(0);
        assertEquals(900L, conflict.get("activity_id"));
        assertEquals(f.now.plusDays(2).toString(), conflict.get("start_time"));
        assertTrue(f.writes.isEmpty());
    }
    @Test @DisplayName("TC-E03 removed user remains restricted")
    void TC_E03() { f.removalEvent = "MEMBER_REMOVED"; coded("MEMBER_REMOVED_RESTRICTED", "你已被组织者移出该活动，限制未解除前不能重新报名"); }
    @Test @DisplayName("TC-E04 lock query database failure propagates")
    void TC_E04() {
        f.queryFailure = new DataAccessResourceFailureException("TEST database unavailable");
        assertSame(f.queryFailure, assertThrows(DataAccessResourceFailureException.class, this::signup));
        assertEquals(1, f.queries.size()); assertTrue(f.writes.isEmpty());
        assertTrue(f.mutexWrites.isEmpty());
    }
    @Test @DisplayName("TC-E05 participation insert failure stops events and notifications")
    void TC_E05() {
        f.failWritePrefix = "INSERT INTO participation(";
        f.writeFailure = new DataIntegrityViolationException("TEST participation insert failed");
        assertSame(f.writeFailure, assertThrows(DataIntegrityViolationException.class, this::signup));
        assertEquals(0L, f.writeCount("INSERT INTO participation_events("));
        assertEquals(0L, f.writeCount("INSERT INTO notification("));
    }
    @Test @DisplayName("TC-E06 event write failure stops notifications, no rollback claim")
    void TC_E06() {
        f.failWritePrefix = "INSERT INTO participation_events(";
        f.writeFailure = new DataAccessResourceFailureException("TEST event write failed");
        assertSame(f.writeFailure, assertThrows(DataAccessResourceFailureException.class, this::signup));
        assertEquals(1, f.partWrites()); assertEquals(0L, f.writeCount("INSERT INTO notification("));
    }
    @Test @DisplayName("TC-E07 detail failure after write propagates, no mocked rollback claim")
    void TC_E07() {
        f.failDetail = true;
        DataAccessResourceFailureException e = assertThrows(DataAccessResourceFailureException.class, this::signup);
        assertEquals("TEST detail read failed", e.getMessage());
        assertEquals(1, f.partWrites()); assertEquals(2L, f.writeCount("INSERT INTO notification("));
    }
    @Test @DisplayName("TC-E08 expiry lookup failure propagates")
    void TC_E08() {
        f.expiredCount = 1; f.failExpiry = true;
        DataAccessResourceFailureException e = assertThrows(DataAccessResourceFailureException.class, this::signup);
        assertEquals("TEST expiry lookup failed", e.getMessage());
        assertEquals(0, f.partWrites()); assertEquals(0, f.promoteQueries);
    }

    private record Call(String sql, Object[] args) {}
    private static final class Fixture {
        final LocalDateTime now = LocalDateTime.now().withNano(0);
        final Map<String, Object> act = new LinkedHashMap<>();
        Map<String, Object> own;
        final List<Call> calls = new ArrayList<>();
        final List<Call> queries = new ArrayList<>();
        final List<Call> writes = new ArrayList<>();
        final List<Call> mutexWrites = new ArrayList<>();
        final JdbcTemplate jdbc;
        int formalBase, waitingBase, reservedBase, expiredCount, conflictQueries, promoteQueries, fullActivityReads;
        boolean omitRank, failDetail, failExpiry;
        String removalEvent, failWritePrefix, failQueryPrefix;
        String invitationStatus = "PENDING";
        RuntimeException queryFailure, writeFailure;
        List<Map<String, Object>> conflicts = List.of();

        Fixture() throws Exception {
            this("PostgreSQL");
        }
        Fixture(String databaseProduct) throws Exception {
            act.put("id", 100L); act.put("status", "OPEN"); act.put("capacity", 2);
            act.put("deadline", now.plusDays(1)); act.put("start_time", now.plusDays(2));
            act.put("end_time", now.plusDays(2).plusHours(2)); act.put("organizer_id", 300L);
            act.put("title", "TEST activity"); act.put("location", "TEST location");
            act.put("description", "TEST description"); act.put("conditions", "");
            DataSource dataSource = mock(DataSource.class);
            Connection connection = mock(Connection.class);
            DatabaseMetaData metadata = mock(DatabaseMetaData.class);
            when(dataSource.getConnection()).thenReturn(connection);
            when(connection.getMetaData()).thenReturn(metadata);
            when(metadata.getDatabaseProductName()).thenReturn(databaseProduct);
            jdbc = mock(JdbcTemplate.class, inv -> {
                if ("getDataSource".equals(inv.getMethod().getName())) return dataSource;
                Object[] raw = inv.getRawArguments();
                if (raw.length == 0 || !(raw[0] instanceof String sql)) return Answers.RETURNS_DEFAULTS.answer(inv);
                Object[] params = raw[raw.length - 1] instanceof Object[] a ? a : new Object[0];
                return dispatch(inv.getMethod().getName(), sql, params);
            });
        }
        Map<String, Object> conflict() {
            return Map.of("activity_id", 900L, "title", "TEST overlap",
                    "start_time", Timestamp.valueOf(now.plusDays(2)), "end_time", now.plusDays(2).plusHours(1));
        }
        void existing(String status) {
            own = new LinkedHashMap<>();
            own.put("id", 501L); own.put("activity_id", 100L); own.put("user_id", 200L);
            own.put("status", status); own.put("updated_at", now.minusDays(1));
            own.put("queued_at", now.minusDays(1));
            own.put("joined_at", "FORMAL".equals(status) || "WITHDRAWN".equals(status) ? now.minusDays(1) : null);
        }
        int count(String status, int base) {
            return base + (own != null && status.equals(own.get("status")) ? 1 : 0);
        }
        long writeCount(String prefix) { return writes.stream().filter(c -> c.sql.startsWith(prefix)).count(); }
        int partWrites() { return (int) (writeCount("INSERT INTO participation(") + writeCount("UPDATE participation SET status=?")); }
        long events(String type) { return writes.stream().filter(c -> c.sql.startsWith("INSERT INTO participation_events(") && type.equals(c.args[3])).count(); }
        Call event(String type) { return writes.stream().filter(c -> c.sql.startsWith("INSERT INTO participation_events(") && type.equals(c.args[3])).findFirst().orElseThrow(); }
        Object dispatch(String method, String sql, Object[] args) {
            Call call = new Call(sql, args.clone());
            calls.add(call);
            if (method.equals("update")) {
                boolean mutexWrite = sql.startsWith("INSERT INTO user_admission_lock(");
                if (mutexWrite) mutexWrites.add(call);
                else writes.add(call);
                if (failWritePrefix != null && sql.startsWith(failWritePrefix)) throw writeFailure;
                if (mutexWrite) return 1;
                if (sql.startsWith("INSERT INTO participation(")) {
                    existing((String) args[2]); own.put("queued_at", args[3]); own.put("joined_at", args[4]); own.put("updated_at", args[5]);
                } else if (sql.startsWith("UPDATE participation SET status=?")) {
                    own.put("status", args[0]); own.put("queued_at", args[1]); own.put("joined_at", args[2]); own.put("updated_at", args[3]);
                }
                return 1;
            }
            queries.add(call);
            if (queryFailure != null && (failQueryPrefix != null ? sql.startsWith(failQueryPrefix)
                    : sql.startsWith("SELECT * FROM activity")
                    || sql.startsWith("SELECT id FROM app_user WHERE id=? FOR SHARE"))) throw queryFailure;
            if (method.equals("queryForMap")) {
                if (sql.equals("SELECT id FROM app_user WHERE id=? FOR SHARE")) return Map.of("id", args[0]);
                if (sql.equals("SELECT participation_id FROM invitation WHERE id=?")) return Map.of("participation_id", 501L);
                if (sql.equals("SELECT * FROM invitation WHERE id=? FOR UPDATE"))
                    return Map.of("id", 801L, "participation_id", 501L, "status", invitationStatus,
                            "expires_at", now.plusHours(1));
                if (sql.startsWith("SELECT activity_id FROM participation WHERE id=?"))
                    return Map.of("activity_id", 100L);
                if (sql.startsWith("SELECT * FROM participation WHERE id=? FOR UPDATE"))
                    return new LinkedHashMap<>(own);
                if (sql.startsWith("SELECT start_time FROM activity WHERE id=?"))
                    return Map.of("start_time", act.get("start_time"));
                if (sql.startsWith("SELECT organizer_id, title, location, start_time, end_time FROM activity"))
                    return new LinkedHashMap<>(act);
                if (sql.startsWith("SELECT * FROM activity")) {
                    fullActivityReads++;
                    if (failDetail && fullActivityReads == 3) throw new DataAccessResourceFailureException("TEST detail read failed");
                    return new LinkedHashMap<>(act);
                }
                if (sql.startsWith("SELECT capacity, deadline, status FROM activity")) { promoteQueries++; return new LinkedHashMap<>(act); }
                if (sql.startsWith("SELECT activity_id, user_id FROM participation")) return Map.of("activity_id", 100L, "user_id", 400L);
            }
            if (method.equals("queryForList")) {
                if (sql.startsWith("SELECT p.id, p.user_id FROM participation p JOIN app_user")) return List.of();
                if (sql.startsWith("SELECT i.id FROM invitation")) {
                    List<Map<String, Object>> result = new ArrayList<>();
                    for (int i = 0; i < expiredCount; i++) result.add(Map.of("id", 700L + i));
                    return result;
                }
                if (sql.startsWith("SELECT * FROM invitation WHERE id=?")) {
                    if (failExpiry) throw new DataAccessResourceFailureException("TEST expiry lookup failed");
                    return List.of(Map.of("id", args[0], "status", "PENDING", "participation_id", 600L + ((Number) args[0]).longValue()));
                }
                if (sql.startsWith("SELECT p.id, p.user_id FROM participation")) return List.of();
                if (sql.startsWith("SELECT event_type FROM participation_events")) return removalEvent == null ? List.of() : List.of(Map.of("event_type", removalEvent));
                if (sql.startsWith("SELECT * FROM participation WHERE activity_id=? AND user_id=?"))
                    return own == null ? List.of() : List.of(new LinkedHashMap<>(own));
                if (sql.startsWith("SELECT a.id AS activity_id")) { conflictQueries++; return conflicts; }
                if (sql.startsWith("SELECT id FROM participation WHERE activity_id=? AND status='WAITING'")) {
                    List<Map<String, Object>> queue = new ArrayList<>();
                    for (int i = 0; i < waitingBase; i++) queue.add(Map.of("id", 400L + i));
                    if (!omitRank && own != null && "WAITING".equals(own.get("status"))) queue.add(Map.of("id", 501L));
                    return queue;
                }
                if (sql.startsWith("SELECT * FROM invitation WHERE participation_id=?"))
                    return own != null && "INVITED".equals(own.get("status"))
                            ? List.of(Map.of("id", 801L, "expires_at", now.plusHours(1))) : List.of();
            }
            if (method.equals("queryForObject")) {
                if (sql.startsWith("SELECT MAX(id) FROM invitation WHERE participation_id=?")) return 801L;
                if (sql.startsWith("SELECT MAX(id) FROM activity_change_log")) return null;
                if (sql.startsWith("SELECT MAX(id) FROM participation_events")) return null;
                if (sql.startsWith("SELECT COUNT(*) FROM participation") && sql.contains("status='FORMAL'")) return count("FORMAL", formalBase);
                if (sql.startsWith("SELECT COUNT(*) FROM participation") && sql.contains("status='WAITING'")) return count("WAITING", waitingBase);
                if (sql.startsWith("SELECT COUNT(*) FROM invitation")) return reservedBase;
                if (sql.startsWith("SELECT id FROM participation WHERE activity_id=?")) return 501L;
                if (sql.startsWith("SELECT nickname FROM app_user")) return "TEST user";
                if (sql.startsWith("SELECT title FROM activity")) return "TEST activity";
            }
            throw new AssertionError("Unstubbed JDBC call: " + method + " " + sql + " " + Arrays.toString(args));
        }
    }
}
