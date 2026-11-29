package com.campusbuddy.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BuddyServiceEventsAccessTest {
    private static final Path LOCK = Path.of(
            "/home/hatch/workspace/campus-buddy/daily-simulation/runs/2026-11-29/.backend-db-mutation.lock");
    private static final String DENIED = "无权查看该参与记录";
    private static final String PART_SQL =
            "SELECT activity_id, user_id FROM participation WHERE id=?";
    private static final String ORGANIZER_SQL =
            "SELECT COUNT(*) FROM activity WHERE id=? AND organizer_id=?";
    private static final String EVENTS_SQL =
            "SELECT id, participation_id, activity_id, user_id, event_type, " +
                    "from_status, to_status, detail, created_at " +
                    "FROM participation_events WHERE participation_id=? ORDER BY id";

    @Test
    void postgresAllowsOnlyTheParticipationOwner() throws Exception {
        verifyDatabase("TASK20_PG",
                "jdbc:postgresql://127.0.0.1:5433/campus_buddy", "postgres");
    }

    @Test
    void mysqlAllowsOnlyTheParticipationOwner() throws Exception {
        verifyDatabase("TASK20_MYSQL",
                "jdbc:mysql://127.0.0.1:3306/campus_buddy"
                        + "?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai",
                "root");
    }

    @Test
    void organizerCanReadTheirOwnParticipation() throws Exception {
        JdbcTemplate jdbc = postgresMock();
        when(jdbc.queryForMap(PART_SQL, 42L))
                .thenReturn(Map.of("activity_id", 100L, "user_id", 7L));
        lenient().when(jdbc.queryForObject(ORGANIZER_SQL, Integer.class, 100L, 7L))
                .thenReturn(1);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 1L);
        row.put("participation_id", 42L);
        row.put("activity_id", 100L);
        row.put("user_id", 7L);
        row.put("event_type", "JOIN");
        row.put("from_status", null);
        row.put("to_status", "JOINED");
        row.put("detail", null);
        row.put("created_at", Timestamp.valueOf("2026-11-29 00:00:00"));
        when(jdbc.queryForList(EVENTS_SQL, 42L)).thenReturn(List.of(row));

        List<Map<String, Object>> events = service(jdbc).listEvents(42L, 7L);

        assertEquals(1, events.size());
        Map<String, Object> event = events.get(0);
        assertAll(
                () -> assertEquals(1L, number(event, "id")),
                () -> assertEquals(42L, number(event, "participation_id")),
                () -> assertEquals(100L, number(event, "activity_id")),
                () -> assertEquals(7L, number(event, "user_id")),
                () -> assertEquals("JOIN", event.get("event_type")));
    }

    @Test
    void rejectedCallersDoNotReadEventContents() {
        assertAll(
                () -> verifyRejectedWithoutEventRead(9L, 0),
                () -> verifyRejectedWithoutEventRead(1L, 1));
    }

    private static synchronized void verifyDatabase(
            String prefix, String defaultUrl, String defaultUser) throws Exception {
        Files.createDirectories(LOCK.getParent());
        try (FileChannel channel = FileChannel.open(LOCK,
                StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
             FileLock ignored = channel.lock(0L, Long.MAX_VALUE, true)) {
            JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
                    env(prefix + "_URL", defaultUrl),
                    env(prefix + "_USER", defaultUser),
                    env(prefix + "_PASSWORD", "")));
            BuddyService service = service(jdbc);
            List<Map<String, Object>> candidates = jdbc.queryForList(
                    "SELECT p.id AS participation_id, p.user_id AS owner_id, a.organizer_id, "
                            + "(SELECT COUNT(*) FROM participation_events e "
                            + "WHERE e.participation_id=p.id) AS event_count "
                            + "FROM participation p JOIN activity a ON a.id=p.activity_id "
                            + "WHERE p.user_id<>a.organizer_id "
                            + "ORDER BY event_count DESC, p.id LIMIT 1");
            assertFalse(candidates.isEmpty(),
                    prefix + ": an existing participation owned by a non-organizer is required");
            Map<String, Object> candidate = candidates.get(0);
            long pid = number(candidate, "participation_id");
            long owner = number(candidate, "owner_id");
            long organizer = number(candidate, "organizer_id");
            long eventCount = number(candidate, "event_count");
            List<Long> thirdUsers = jdbc.queryForList(
                    "SELECT id FROM app_user WHERE id<>? AND id<>? ORDER BY id LIMIT 1",
                    Long.class, owner, organizer);
            assertFalse(thirdUsers.isEmpty(), prefix + ": an existing third user is required");
            long third = thirdUsers.get(0);
            System.out.printf("%s: participation=%d, existing_event_count=%d%n",
                    prefix, pid, eventCount);
            if (eventCount == 0) {
                System.out.printf(
                        "%s: selected history is empty; owner, organizer and third-user authorization are still checked.%n",
                        prefix);
            }
            assertAll(prefix,
                    () -> verifyOwnerEvents(service, pid, owner, eventCount > 0),
                    () -> assertDenied(service, pid, organizer),
                    () -> assertDenied(service, pid, third),
                    () -> verifyExistingHistory(jdbc, service, prefix));
        }
    }

    private static void verifyExistingHistory(
            JdbcTemplate jdbc, BuddyService service, String label) {
        List<Map<String, Object>> samples = jdbc.queryForList(
                "SELECT p.id AS participation_id, p.user_id AS owner_id "
                        + "FROM participation p WHERE EXISTS "
                        + "(SELECT 1 FROM participation_events e WHERE e.participation_id=p.id) "
                        + "ORDER BY p.id LIMIT 5");
        if (samples.isEmpty()) {
            System.out.printf(
                    "%s: no existing event history found; authorization checks still run.%n", label);
        }
        for (Map<String, Object> sample : samples) {
            verifyOwnerEvents(service, number(sample, "participation_id"),
                    number(sample, "owner_id"), true);
        }
        System.out.printf("%s: checked %d existing participations with event history.%n",
                label, samples.size());
    }

    private static void verifyOwnerEvents(
            BuddyService service, long pid, long owner, boolean requiresHistory) {
        List<Map<String, Object>> events = service.listEvents(pid, owner);
        assertNotNull(events);
        if (requiresHistory) {
            assertFalse(events.isEmpty(), "Existing event history must be returned for pid=" + pid);
        }
        for (Map<String, Object> event : events) {
            assertAll("event ownership for pid=" + pid,
                    () -> assertEquals(pid, number(event, "participation_id")),
                    () -> assertEquals(owner, number(event, "user_id")));
        }
    }

    private static void assertDenied(BuddyService service, long pid, long caller) {
        IllegalStateException failure = assertThrows(
                IllegalStateException.class, () -> service.listEvents(pid, caller));
        assertEquals(DENIED, failure.getMessage());
    }

    private static void verifyRejectedWithoutEventRead(long caller, int organizerCount)
            throws Exception {
        JdbcTemplate jdbc = postgresMock();
        when(jdbc.queryForMap(PART_SQL, 42L))
                .thenReturn(Map.of("activity_id", 100L, "user_id", 2L));
        lenient().when(jdbc.queryForObject(
                ORGANIZER_SQL, Integer.class, 100L, caller)).thenReturn(organizerCount);
        BuddyService service = service(jdbc);
        assertAll("rejected caller=" + caller,
                () -> assertDenied(service, 42L, caller),
                () -> verify(jdbc, never()).queryForList(EVENTS_SQL, 42L));
    }

    private static JdbcTemplate postgresMock() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        when(jdbc.getDataSource()).thenReturn(source);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        return jdbc;
    }

    private static BuddyService service(JdbcTemplate jdbc) {
        return new BuddyService(jdbc, 3600, 8, 22);
    }

    private static long number(Map<String, Object> row, String key) {
        Object value = row.get(key);
        assertTrue(value instanceof Number, "Expected a numeric " + key);
        return ((Number) value).longValue();
    }

    private static String env(String name, String fallback) {
        return System.getenv().getOrDefault(name, fallback);
    }
}
