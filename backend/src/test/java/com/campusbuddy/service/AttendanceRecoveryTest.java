package com.campusbuddy.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "ATTENDANCE_RECOVERY_ENABLED", matches = "true")
class AttendanceRecoveryTest {
    private static DriverManagerDataSource source;
    private static final LocalDateTime ANCHOR = LocalDateTime.of(2026, 12, 10, 10, 0);
    private static final String SECRET = "isolated-attendance-recovery-test-secret";
    private final AtomicReference<LocalDateTime> clock = new AtomicReference<>(ANCHOR);
    private final List<Long> activities = new ArrayList<>();
    private JdbcTemplate jdbc;
    private AttendanceService attendance;
    private BuddyService buddy;
    private MockedStatic<LocalDateTime> time;

    @BeforeAll
    static void isolatedMysqlOnly() throws Exception {
        assertEquals("instabox-test-machine", Files.readString(Path.of("/etc/hostname")).strip());
        String url = System.getenv("ATTENDANCE_RECOVERY_DB_URL");
        assertNotNull(url);
        assertTrue(url.startsWith("jdbc:mysql://127.0.0.1:3306/campus_buddy_b_attendance_20261209?"));
        source = new DriverManagerDataSource(url, System.getenv("ATTENDANCE_RECOVERY_DB_USER"),
                System.getenv("ATTENDANCE_RECOVERY_DB_PASSWORD"));
        try (var connection = source.getConnection()) {
            assertEquals("campus_buddy_b_attendance_20261209", connection.getCatalog());
            assertTrue(connection.getMetaData().getDatabaseProductVersion().startsWith("8.4."));
        }
    }

    @BeforeEach
    void services() {
        jdbc = spy(new JdbcTemplate(source));
        attendance = transactional(new AttendanceService(jdbc, SECRET, 300, 5, 10, 1440));
        buddy = transactional(new BuddyService(jdbc, 120, 8, 22));
        time = mockStatic(LocalDateTime.class, CALLS_REAL_METHODS);
        time.when(LocalDateTime::now).thenAnswer(invocation -> clock.get());
    }

    @AfterEach
    void facts(TestInfo test) throws Exception {
        time.close();
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("test", test.getDisplayName());
        facts.put("database", "campus_buddy_b_attendance_20261209");
        facts.put("application_time", clock.get().toString());
        facts.put("window_seconds", 300);
        List<Map<String, Object>> records = new ArrayList<>();
        for (Long activityId : activities) {
            Map<String, Object> record = new LinkedHashMap<>();
            record.put("activity", jdbc.queryForMap("SELECT * FROM activity WHERE id=?", activityId));
            record.put("participations", jdbc.queryForList("SELECT * FROM participation WHERE activity_id=? ORDER BY id", activityId));
            record.put("invitations", jdbc.queryForList("SELECT i.* FROM invitation i JOIN participation p ON p.id=i.participation_id WHERE p.activity_id=? ORDER BY i.id", activityId));
            record.put("checkins", jdbc.queryForList("SELECT * FROM checkin WHERE activity_id=? ORDER BY id", activityId));
            record.put("attempts", jdbc.queryForList("SELECT * FROM checkin_attempt WHERE activity_id=? ORDER BY id", activityId));
            record.put("attendance", jdbc.queryForList("SELECT * FROM attendance WHERE activity_id=? ORDER BY id", activityId));
            record.put("events", jdbc.queryForList("SELECT * FROM participation_events WHERE activity_id=? ORDER BY id", activityId));
            records.add(record);
        }
        facts.put("records", records);
        Path directory = Path.of("target/attendance-recovery-facts");
        Files.createDirectories(directory);
        new ObjectMapper().findAndRegisterModules().writerWithDefaultPrettyPrinter().writeValue(
                directory.resolve(test.getTestMethod().orElseThrow().getName() + "-" + UUID.randomUUID() + ".json").toFile(), facts);
    }

    @Test
    void previousWindowIsRejectedAtRotationWithoutWritingCheckin() {
        long owner = user();
        long member = user();
        long activityId = activity(owner, "RUNNING", ANCHOR.minusMinutes(5), ANCHOR.plusHours(1));
        participation(activityId, member, "FORMAL");
        clock.set(ANCHOR.minusNanos(1));
        String previous = code(activityId, owner);
        clock.set(ANCHOR);
        String current = code(activityId, owner);
        assertNotEquals(previous, current);
        assertThrows(IllegalStateException.class, () -> attendance.checkin(activityId, member, previous));
        assertEquals(0, count("checkin", activityId));
        assertEquals(1, jdbc.queryForObject("SELECT fail_count FROM checkin_attempt WHERE activity_id=? AND user_id=?", Integer.class, activityId, member));
        Map<String, Object> first = attendance.checkin(activityId, member, current);
        assertEquals(false, first.get("already_checked_in"));
        assertEquals(1, count("checkin", activityId));
        assertEquals(0, count("checkin_attempt", activityId));
        clock.set(ANCHOR.plusHours(2));
        Map<String, Object> repeated = attendance.checkin(activityId, member, "wrong");
        assertEquals(true, repeated.get("already_checked_in"));
        assertEquals(first.get("checkin_at"), repeated.get("checkin_at"));
        assertEquals(1, count("checkin", activityId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"OPEN", "READY", "RUNNING"})
    void acceptsExactEarlyOpenWithoutFreezingFutureAttendance(String status) {
        long owner = user();
        long member = user();
        long activityId = activity(owner, status, ANCHOR.plusMinutes(15), ANCHOR.plusHours(1));
        participation(activityId, member, "FORMAL");
        String current = code(activityId, owner);
        assertDoesNotThrow(() -> attendance.checkin(activityId, member, current));
        assertEquals(1, count("checkin", activityId));
        assertEquals(0, count("attendance", activityId));
        assertEquals(status, jdbc.queryForObject("SELECT status FROM activity WHERE id=?", String.class, activityId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"before-open", "at-close", "at-end"})
    void rejectsOutsideHalfOpenWindow(String boundary) {
        long owner = user();
        long member = user();
        LocalDateTime start = ANCHOR;
        LocalDateTime end = boundary.equals("at-end") ? start.plusMinutes(5) : start.plusHours(1);
        long activityId = activity(owner, "RUNNING", start, end);
        participation(activityId, member, "FORMAL");
        clock.set(switch (boundary) {
            case "before-open" -> start.minusMinutes(15).minusNanos(1);
            case "at-close" -> start.plusMinutes(30);
            default -> end;
        });
        assertThrows(IllegalStateException.class, () -> code(activityId, owner));
        assertThrows(IllegalStateException.class, () -> attendance.checkin(activityId, member, "000000"));
        assertEquals(0, count("checkin", activityId));
        assertEquals(0, count("checkin_attempt", activityId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ENDED", "CANCELLED"})
    void rejectsTerminalActivityWithinNominalWindow(String status) {
        long owner = user();
        long member = user();
        long activityId = activity(owner, status, ANCHOR, ANCHOR.plusHours(1));
        participation(activityId, member, "FORMAL");
        assertThrows(IllegalStateException.class, () -> code(activityId, owner));
        assertThrows(IllegalStateException.class, () -> attendance.checkin(activityId, member, "000000"));
        assertEquals(0, count("checkin", activityId));
    }

    @Test
    void onlyOwnerReadsCodeAndOnlyFormalMemberChecksIn() {
        long owner = user();
        long waiting = user();
        long activityId = activity(owner, "RUNNING", ANCHOR, ANCHOR.plusHours(1));
        participation(activityId, waiting, "WAITING");
        String current = code(activityId, owner);
        assertThrows(IllegalStateException.class, () -> code(activityId, waiting));
        assertThrows(IllegalStateException.class, () -> attendance.checkin(activityId, waiting, current));
        assertEquals(0, count("checkin", activityId));
        assertEquals(0, count("checkin_attempt", activityId));
    }

    @Test
    void earlyCheckinThenWithdrawalDoesNotEnterStartSnapshot() {
        long owner = user();
        long leaving = user();
        long staying = user();
        LocalDateTime start = ANCHOR.plusMinutes(10);
        long activityId = activity(owner, "READY", start, start.plusHours(1));
        long leavingPart = participation(activityId, leaving, "FORMAL");
        participation(activityId, staying, "FORMAL");
        attendance.checkin(activityId, leaving, code(activityId, owner));
        assertEquals(0, count("attendance", activityId));
        buddy.withdraw(leavingPart, leaving, true, "2026-12-10T09:59");
        clock.set(start.plusSeconds(1));
        jdbc.update("UPDATE activity SET status='RUNNING' WHERE id=?", activityId);
        attendance.ensureSnapshotForActivity(jdbc.queryForMap("SELECT * FROM activity WHERE id=?", activityId));
        assertEquals(1, count("checkin", activityId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM attendance WHERE activity_id=? AND user_id=?", Integer.class, activityId, leaving));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM attendance WHERE activity_id=? AND user_id=?", Integer.class, activityId, staying));
    }

    @Test
    void snapshotCreationBeforeStartCannotFreezeFutureQualification() {
        long owner = user();
        long member = user();
        long activityId = activity(owner, "READY", ANCHOR.plusMinutes(10), ANCHOR.plusHours(1));
        participation(activityId, member, "FORMAL");
        attendance.ensureSnapshotForActivity(jdbc.queryForMap("SELECT * FROM activity WHERE id=?", activityId));
        assertEquals(0, count("attendance", activityId));
    }

    @Test
    void validationUsesTimeAfterAcquiringActivityLockAtClose() {
        long owner = user();
        long member = user();
        long activityId = activity(owner, "RUNNING", ANCHOR.minusMinutes(30), ANCHOR.plusHours(1));
        participation(activityId, member, "FORMAL");
        clock.set(ANCHOR.minusSeconds(1));
        String current = code(activityId, owner);
        doAnswer(invocation -> {
            Object row = invocation.callRealMethod();
            clock.set(ANCHOR);
            return row;
        }).when(jdbc).queryForMap("SELECT * FROM activity WHERE id=? FOR UPDATE", activityId);
        assertThrows(IllegalStateException.class, () -> attendance.checkin(activityId, member, current));
        assertEquals(0, count("checkin", activityId));
    }

    @Test
    void sweepCatchesUpPastEndAndClosesQueueExactlyOnce() {
        long owner = user();
        long activityId = activity(owner, "OPEN", ANCHOR.minusMinutes(10), ANCHOR.minusMinutes(1));
        long waiting = participation(activityId, user(), "WAITING");
        long invited = participation(activityId, user(), "INVITED");
        long expired = participation(activityId, user(), "INVITED");
        long formal = participation(activityId, user(), "FORMAL");
        long pendingInvitation = invitation(invited, ANCHOR.plusMinutes(1));
        long expiredInvitation = invitation(expired, ANCHOR.minusSeconds(1));
        SweepService sweep = new SweepService(jdbc, buddy, mock(AttendanceService.class),
                mock(CreditService.class), mock(OutboxPublisher.class));
        sweep.sweep();
        assertEquals("ENDED", jdbc.queryForObject("SELECT status FROM activity WHERE id=?", String.class, activityId));
        assertEquals("EXPIRED", status("participation", waiting));
        assertEquals("EXPIRED", status("participation", invited));
        assertEquals("EXPIRED", status("participation", expired));
        assertEquals("FORMAL", status("participation", formal));
        assertEquals("INVALID", status("invitation", pendingInvitation));
        assertEquals("EXPIRED", status("invitation", expiredInvitation));
        int eventCount = count("participation_events", activityId);
        int invitationCount = jdbc.queryForObject("SELECT COUNT(*) FROM invitation i JOIN participation p ON p.id=i.participation_id WHERE p.activity_id=?", Integer.class, activityId);
        sweep.sweep();
        assertEquals(eventCount, count("participation_events", activityId));
        assertEquals(invitationCount, jdbc.queryForObject("SELECT COUNT(*) FROM invitation i JOIN participation p ON p.id=i.participation_id WHERE p.activity_id=?", Integer.class, activityId));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM participation_events WHERE activity_id=? AND event_type='SIGNUP_CLOSED'", Integer.class, activityId));
    }

    @Test
    void sweepDoesNotCloseCancelledQueue() {
        long owner = user();
        long activityId = activity(owner, "CANCELLED", ANCHOR.minusMinutes(10), ANCHOR.minusMinutes(1));
        long waiting = participation(activityId, user(), "WAITING");
        long invited = participation(activityId, user(), "INVITED");
        long pending = invitation(invited, ANCHOR.plusMinutes(1));
        new SweepService(jdbc, buddy, mock(AttendanceService.class), mock(CreditService.class), mock(OutboxPublisher.class)).sweep();
        assertEquals("WAITING", status("participation", waiting));
        assertEquals("INVITED", status("participation", invited));
        assertEquals("PENDING", status("invitation", pending));
        assertEquals(0, count("participation_events", activityId));
    }

    private <ServiceType> ServiceType transactional(ServiceType service) {
        ProxyFactory factory = new ProxyFactory(service);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(source), new AnnotationTransactionAttributeSource()));
        @SuppressWarnings("unchecked")
        ServiceType proxy = (ServiceType) factory.getProxy();
        return proxy;
    }

    private long user() {
        String account = "at_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        return insert("INSERT INTO app_user(account,password_hash,nickname) VALUES (?,'unused-test-only',?)", account, account);
    }

    private long activity(long owner, String status, LocalDateTime start, LocalDateTime end) {
        long activityId = insert("INSERT INTO activity(organizer_id,title,category,description,location,capacity,deadline,start_time,end_time,status) VALUES (?,'Attendance recovery','学习组','','隔离测试',10,?,?,?,?)",
                owner, ts(start.minusMinutes(20)), ts(start), ts(end), status);
        activities.add(activityId);
        return activityId;
    }

    private long participation(long activityId, long member, String status) {
        return insert("INSERT INTO participation(activity_id,user_id,status,queued_at,joined_at,updated_at) VALUES (?,?,?,?,?,?)",
                activityId, member, status, ts(ANCHOR.minusMinutes(60)),
                "FORMAL".equals(status) ? ts(ANCHOR.minusMinutes(60)) : null, ts(ANCHOR.minusMinutes(1)));
    }

    private long invitation(long participationId, LocalDateTime expires) {
        return insert("INSERT INTO invitation(participation_id,status,issued_at,expires_at,event_key) VALUES (?,'PENDING',?,?,?)",
                participationId, ts(ANCHOR.minusMinutes(2)), ts(expires), "attendance-recovery:" + participationId);
    }

    private long insert(String sql, Object... values) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int index = 0; index < values.length; index++) statement.setObject(index + 1, values[index]);
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }

    private String code(long activityId, long owner) {
        return (String) attendance.checkinCode(activityId, owner).get("code");
    }

    private int count(String table, long activityId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE activity_id=?", Integer.class, activityId);
    }

    private String status(String table, long id) {
        return jdbc.queryForObject("SELECT status FROM " + table + " WHERE id=?", String.class, id);
    }

    private static Timestamp ts(LocalDateTime value) {
        return Timestamp.valueOf(value);
    }
}
