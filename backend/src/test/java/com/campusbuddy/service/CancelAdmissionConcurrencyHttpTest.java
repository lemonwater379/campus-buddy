package com.campusbuddy.service;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.campusbuddy.service.Nf01TestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "NF01_BASE_URL", matches = ".+")
class CancelAdmissionConcurrencyHttpTest {
    private static final String CATALOG = "cb_def_b3_0506";
    private static final String WAIT_GRAPH = "SELECT requested.THREAD_ID AS requester_thread_id, " +
            "blocking.THREAD_ID AS blocker_thread_id, requested.OBJECT_NAME AS object_name, " +
            "requested.ENGINE_TRANSACTION_ID AS requester_transaction_id, " +
            "blocking.ENGINE_TRANSACTION_ID AS blocker_transaction_id, " +
            "requested.ENGINE_LOCK_ID AS requester_lock_id, blocking.ENGINE_LOCK_ID AS blocker_lock_id, " +
            "requested.LOCK_DATA AS lock_data, requested.LOCK_MODE AS requested_mode, " +
            "requested.LOCK_STATUS AS requested_status FROM performance_schema.data_lock_waits waits " +
            "JOIN performance_schema.data_locks requested ON requested.ENGINE_LOCK_ID=waits.REQUESTING_ENGINE_LOCK_ID " +
            "JOIN performance_schema.data_locks blocking ON blocking.ENGINE_LOCK_ID=waits.BLOCKING_ENGINE_LOCK_ID " +
            "WHERE requested.OBJECT_SCHEMA=? AND requested.OBJECT_NAME=? AND requested.INDEX_NAME='PRIMARY' " +
            "AND requested.LOCK_DATA=?";
    private static final String WAITS = WAIT_GRAPH + " AND blocking.THREAD_ID=?";
    private static final String TRANSACTION_WAITS = WAIT_GRAPH + " AND blocking.ENGINE_TRANSACTION_ID=?";

    @BeforeAll
    static void isolatedMysqlOnly() throws Exception {
        URI base = URI.create(env("NF01_BASE_URL"));
        assertEquals("http", base.getScheme());
        assertEquals("127.0.0.1", base.getHost());
        assertEquals(19106, base.getPort());
        assertTrue(base.getPath().isEmpty());
        assertNull(base.getQuery());
        assertNull(base.getUserInfo());
        assertTrue(env("NF01_DB_URL").startsWith("jdbc:mysql://127.0.0.1:33306/" + CATALOG + "?"));
        try (Connection connection = connection()) {
            assertEquals(CATALOG, connection.getCatalog());
            assertEquals("MySQL", databaseProduct(connection));
            assertTrue(connection.getMetaData().getDatabaseProductVersion().startsWith("8."));
        }
        Files.createDirectories(Path.of(env("NF01_EVIDENCE_DIR")));
    }

    @Test
    void cancelBeforeAcceptRejectsWithoutDeadlock() throws Exception {
        cancelAdmissionRace("accept");
    }

    @Test
    void cancelBeforeSignupRejectsWithoutDeadlock() throws Exception {
        cancelAdmissionRace("signup");
    }

    @Test
    void overlappingSignupsForSameUserSerializeConflictDecision() throws Exception {
        runCase("same-user-signups", fixture -> {
            Actor organizer = fixture.actor();
            Actor member = fixture.actor();
            LocalDateTime start = nowSeconds().plusDays(40);
            long first = fixture.activity(organizer, "first", 3, start);
            long second = fixture.activity(organizer, "second", 3, start);
            List<Map<String, Object>> replies = serializedPair(fixture, first, member.id(),
                    () -> fixture.signup(first, member), () -> fixture.signup(second, member));
            fixture.facts.put("parallel_responses", replies);
            assertEquals(List.of(200, 409), replies.stream().map(response -> number(response.get("status"))).toList());
            try (Connection connection = connection()) {
                assertEquals(1, scalar(connection, "SELECT COUNT(*) FROM participation WHERE user_id=? " +
                        "AND activity_id IN (?,?) AND status='FORMAL'", member.id(), first, second));
            }
        });
    }

    @Test
    void overlappingSignupAndAcceptForSameUserSerializeConflictDecision() throws Exception {
        runCase("same-user-signup-accept", fixture -> {
            Actor organizer = fixture.actor();
            Actor member = fixture.actor();
            Actor filler = fixture.actor();
            LocalDateTime start = nowSeconds().plusDays(41);
            long direct = fixture.activity(organizer, "direct", 2, start);
            long invitedActivity = fixture.activity(organizer, "invited", 1, start);
            requireStatus(fixture.signup(invitedActivity, filler), "FORMAL");
            requireStatus(fixture.signup(invitedActivity, member), "WAITING");
            long invitation = fixture.releaseSeat(invitedActivity, filler, member);
            List<Map<String, Object>> replies = serializedPair(fixture, direct, member.id(), () -> fixture.signup(direct, member),
                    () -> fixture.post("/api/v1/invitations/" + invitation + "/accept", member, Map.of()));
            fixture.facts.put("parallel_responses", replies);
            assertEquals(List.of(200, 409), replies.stream().map(response -> number(response.get("status"))).toList());
            try (Connection connection = connection()) {
                assertEquals(1, scalar(connection, "SELECT COUNT(*) FROM participation WHERE user_id=? " +
                        "AND activity_id IN (?,?) AND status='FORMAL'", member.id(), direct, invitedActivity));
                assertEquals("PENDING", string(connection, "SELECT status FROM invitation WHERE id=?", invitation));
            }
        });
    }

    @Test
    void overlappingAcceptsForSameUserSerializeConflictDecision() throws Exception {
        runCase("same-user-accepts", fixture -> {
            Actor organizer = fixture.actor();
            Actor member = fixture.actor();
            Actor firstFiller = fixture.actor();
            Actor secondFiller = fixture.actor();
            LocalDateTime start = nowSeconds().plusDays(43);
            long first = fixture.activity(organizer, "first-invite", 1, start);
            long second = fixture.activity(organizer, "second-invite", 1, start);
            requireStatus(fixture.signup(first, firstFiller), "FORMAL");
            requireStatus(fixture.signup(second, secondFiller), "FORMAL");
            requireStatus(fixture.signup(first, member), "WAITING");
            requireStatus(fixture.signup(second, member), "WAITING");
            long firstInvitation = fixture.releaseSeat(first, firstFiller, member);
            long secondInvitation = fixture.releaseSeat(second, secondFiller, member);
            List<Map<String, Object>> replies = serializedPair(fixture, first, member.id(),
                    () -> fixture.post("/api/v1/invitations/" + firstInvitation + "/accept", member, Map.of()),
                    () -> fixture.post("/api/v1/invitations/" + secondInvitation + "/accept", member, Map.of()));
            fixture.facts.put("parallel_responses", replies);
            assertEquals(List.of(200, 409), replies.stream().map(response -> number(response.get("status"))).toList());
            try (Connection connection = connection()) {
                assertEquals(1, scalar(connection, "SELECT COUNT(*) FROM participation WHERE user_id=? " +
                        "AND activity_id IN (?,?) AND status='FORMAL'", member.id(), first, second));
                assertEquals(1, scalar(connection,
                        "SELECT COUNT(*) FROM invitation WHERE id IN (?,?) AND status='ACCEPTED'", firstInvitation, secondInvitation));
                assertEquals(1, scalar(connection,
                        "SELECT COUNT(*) FROM invitation WHERE id IN (?,?) AND status='PENDING'", firstInvitation, secondInvitation));
                assertEquals("ACCEPTED", string(connection, "SELECT status FROM invitation WHERE id=?", firstInvitation));
                assertEquals("PENDING", string(connection, "SELECT status FROM invitation WHERE id=?", secondInvitation));
            }
        });
    }

    @Test
    void reciprocalOrganizerNotificationsDoNotDeadlockAdmissions() throws Exception {
        runCase("reciprocal-organizer-signups", fixture -> {
            Actor firstUser = fixture.actor();
            Actor secondUser = fixture.actor();
            LocalDateTime start = nowSeconds().plusDays(44);
            long firstActivity = fixture.activity(secondUser, "organized-second", 2, start);
            long secondActivity = fixture.activity(firstUser, "organized-first", 2, start);
            try (Connection observer = connection(); Connection gate = connection()) {
                long gateThread = scalar(gate,
                        "SELECT THREAD_ID FROM performance_schema.threads WHERE PROCESSLIST_ID=CONNECTION_ID()");
                gate.setAutoCommit(false);
                scalar(gate, "SELECT id FROM activity WHERE id=? FOR UPDATE", firstActivity);
                scalar(gate, "SELECT id FROM activity WHERE id=? FOR UPDATE", secondActivity);
                var executor = Executors.newFixedThreadPool(2);
                try {
                    Future<Map<String, Object>> first = executor.submit(() -> fixture.signup(firstActivity, firstUser));
                    List<Map<String, Object>> firstWait = awaitRows(observer, WAITS,
                            CATALOG, "activity", Long.toString(firstActivity), gateThread);
                    fixture.facts.put("first_activity_wait", firstWait);
                    long firstThread = longNumber(firstWait.get(0).get("requester_thread_id"));
                    Future<Map<String, Object>> second = executor.submit(() -> fixture.signup(secondActivity, secondUser));
                    List<Map<String, Object>> secondWait = awaitRows(observer, WAITS,
                            CATALOG, "activity", Long.toString(secondActivity), gateThread);
                    fixture.facts.put("second_activity_wait", secondWait);
                    long secondThread = longNumber(secondWait.get(0).get("requester_thread_id"));
                    String serializationTable = serializationTable(observer);
                    fixture.facts.put("first_serialization_lock_rows", serializationLockRows(observer,
                            serializationTable, firstUser.id(), firstThread));
                    fixture.facts.put("second_serialization_lock_rows", serializationLockRows(observer,
                            serializationTable, secondUser.id(), secondThread));
                    fixture.facts.put("parent_user_locks", rows(observer,
                            "SELECT OBJECT_NAME, INDEX_NAME, LOCK_DATA, LOCK_MODE, LOCK_STATUS, THREAD_ID " +
                                    "FROM performance_schema.data_locks WHERE OBJECT_SCHEMA=? AND OBJECT_NAME='app_user' " +
                                    "AND INDEX_NAME='PRIMARY' AND THREAD_ID IN (?,?)",
                            CATALOG, firstThread, secondThread));
                    fixture.persist();
                    gate.rollback();
                    List<Map<String, Object>> replies = List.of(first.get(35, TimeUnit.SECONDS), second.get(35, TimeUnit.SECONDS));
                    fixture.facts.put("parallel_responses", replies);
                    fixture.persist();
                    assertEquals(List.of(200, 200), replies.stream().map(response -> number(response.get("status"))).toList());
                    for (long activity : List.of(firstActivity, secondActivity)) {
                        assertEquals(1, scalar(observer,
                                "SELECT COUNT(*) FROM participation WHERE activity_id=? AND status='FORMAL'", activity));
                        assertEquals(2, scalar(observer, "SELECT COUNT(*) FROM notification WHERE activity_id=? " +
                                "AND type='报名' AND user_id IN (?,?)", activity, firstUser.id(), secondUser.id()));
                    }
                } finally {
                    gate.rollback();
                    executor.shutdown();
                    if (!executor.awaitTermination(45, TimeUnit.SECONDS)) executor.shutdownNow();
                }
            }
        });
    }

    @Test
    void invitationConflictRequiresCurrentTokenBeforeAccepting() throws Exception {
        runCase("invitation-conflict-token", fixture -> {
            Actor organizer = fixture.actor();
            Actor member = fixture.actor();
            Actor filler = fixture.actor();
            LocalDateTime start = nowSeconds().plusDays(42);
            long existing = fixture.activity(organizer, "existing", 3, start);
            long target = fixture.activity(organizer, "target", 1, start);
            requireStatus(fixture.signup(existing, member), "FORMAL");
            requireStatus(fixture.signup(target, filler), "FORMAL");
            requireStatus(fixture.signup(target, member), "WAITING");
            long invitation = fixture.releaseSeat(target, filler, member);
            String path = "/api/v1/invitations/" + invitation + "/accept";
            Map<String, Object> initial = fixture.post(path, member, Map.of());
            assertEquals(409, number(initial.get("status")), write(initial));
            assertEquals(true, data(initial).get("confirm_required"));
            String token = data(initial).get("conflictToken").toString();
            assertEquals(409, number(fixture.post(path, member, Map.of("confirmConflict", true)).get("status")));
            assertEquals(409, number(fixture.post(path, member,
                    Map.of("confirmConflict", true, "conflictToken", token + "x")).get("status")));
            try (Connection connection = connection()) {
                execute(connection, "UPDATE activity SET start_time=DATE_ADD(start_time, INTERVAL 1 MINUTE), " +
                        "end_time=DATE_ADD(end_time, INTERVAL 1 MINUTE) WHERE id=?", existing);
            }
            Map<String, Object> stale = fixture.post(path, member,
                    Map.of("confirmConflict", true, "conflictToken", token));
            assertEquals(409, number(stale.get("status")), write(stale));
            String current = data(stale).get("conflictToken").toString();
            assertNotEquals(token, current);
            try (Connection connection = connection()) {
                assertEquals("PENDING", string(connection, "SELECT status FROM invitation WHERE id=?", invitation));
            }
            Map<String, Object> accepted = fixture.post(path, member,
                    Map.of("confirmConflict", true, "conflictToken", current));
            assertEquals(200, number(accepted.get("status")), write(accepted));
            try (Connection connection = connection()) {
                assertEquals("ACCEPTED", string(connection, "SELECT status FROM invitation WHERE id=?", invitation));
                assertEquals("FORMAL", string(connection,
                        "SELECT status FROM participation WHERE activity_id=? AND user_id=?", target, member.id()));
            }
            fixture.facts.put("initial_conflict", initial);
            fixture.facts.put("stale_conflict", stale);
            fixture.facts.put("accepted", accepted);
        });
    }

    private void cancelAdmissionRace(String admission) throws Exception {
        runCase("cancel-before-" + admission, fixture -> {
            Actor organizer = fixture.actor();
            List<Actor> formal = new ArrayList<>();
            for (int index = 0; index < 4; index++) formal.add(fixture.actor());
            Actor invitee = fixture.actor();
            long activity = fixture.activity(organizer, admission, 4, nowSeconds().plusDays(39));
            for (Actor member : formal) requireStatus(fixture.signup(activity, member), "FORMAL");
            requireStatus(fixture.signup(activity, invitee), "WAITING");
            long invitation = fixture.releaseSeat(activity, formal.get(3), invitee);
            fixture.facts.put("invitation_id", invitation);
            try (Connection observer = connection(); Connection blocker = connection()) {
                long participation = scalar(observer,
                        "SELECT id FROM participation WHERE activity_id=? AND user_id=?", activity, formal.get(0).id());
                long blockerThread = scalar(blocker,
                        "SELECT THREAD_ID FROM performance_schema.threads WHERE PROCESSLIST_ID=CONNECTION_ID()");
                blocker.setAutoCommit(false);
                scalar(blocker, "SELECT id FROM participation WHERE id=? FOR UPDATE", participation);
                var executor = Executors.newFixedThreadPool(2);
                try {
                    Future<Map<String, Object>> cancel = executor.submit(() -> fixture.post(
                            "/api/v1/activities/" + activity + "/cancel", organizer,
                            Map.of("confirmed", true, "reason", "独立取消并发回归")));
                    List<Map<String, Object>> cancelWait = awaitRows(observer, WAITS,
                            CATALOG, "participation", Long.toString(participation), blockerThread);
                    fixture.facts.put("cancel_waiting_on_participation", cancelWait);
                    long cancelThread = longNumber(cancelWait.get(0).get("requester_thread_id"));
                    fixture.facts.put("cancel_activity_lock", awaitRows(observer,
                            "SELECT OBJECT_NAME, INDEX_NAME, LOCK_DATA, LOCK_MODE, LOCK_STATUS, THREAD_ID " +
                                    "FROM performance_schema.data_locks WHERE OBJECT_SCHEMA=? AND OBJECT_NAME='activity' " +
                                    "AND INDEX_NAME='PRIMARY' AND LOCK_DATA=? AND THREAD_ID=? " +
                                    "AND LOCK_STATUS='GRANTED' AND LOCK_MODE LIKE 'X%'",
                            CATALOG, Long.toString(activity), cancelThread));
                    String path = admission.equals("accept") ? "/api/v1/invitations/" + invitation + "/accept"
                            : "/api/v1/activities/" + activity + "/signup";
                    Future<Map<String, Object>> response = executor.submit(() -> fixture.post(path, invitee, Map.of()));
                    List<Map<String, Object>> admissionWait = awaitRows(observer, WAITS,
                            CATALOG, "activity", Long.toString(activity), cancelThread);
                    fixture.facts.put("admission_waiting_on_cancel_activity", admissionWait);
                    long admissionThread = longNumber(admissionWait.get(0).get("requester_thread_id"));
                    List<Map<String, Object>> admissionUserLocks = rows(observer,
                            "SELECT OBJECT_NAME, INDEX_NAME, LOCK_DATA, LOCK_MODE, LOCK_STATUS, THREAD_ID " +
                                    "FROM performance_schema.data_locks WHERE OBJECT_SCHEMA=? AND OBJECT_NAME='app_user' " +
                                    "AND INDEX_NAME='PRIMARY' AND LOCK_DATA=? AND THREAD_ID=?",
                            CATALOG, Long.toString(invitee.id()), admissionThread);
                    fixture.facts.put("admission_user_locks_before_activity", admissionUserLocks);
                    fixture.persist();
                    blocker.rollback();
                    Map<String, Object> cancelled = cancel.get(35, TimeUnit.SECONDS);
                    Map<String, Object> admitted = response.get(35, TimeUnit.SECONDS);
                    fixture.facts.put("cancel_response", cancelled);
                    fixture.facts.put("admission_response", admitted);
                    Map<String, Object> finalState = fixture.snapshot(activity);
                    fixture.facts.put("final_state", finalState);
                    List<Long> summary = List.of(scalar(observer, "SELECT capacity FROM activity WHERE id=?", activity),
                            scalar(observer, "SELECT COUNT(*) FROM participation WHERE activity_id=? AND status='FORMAL'", activity),
                            scalar(observer, "SELECT COUNT(*) FROM participation WHERE activity_id=? AND status='WAITING'", activity),
                            scalar(observer, "SELECT COUNT(*) FROM invitation i JOIN participation p ON p.id=i.participation_id " +
                                    "WHERE p.activity_id=? AND i.status='PENDING' AND i.expires_at>NOW()", activity));
                    fixture.facts.put("capacity_summary", summary);
                    fixture.persist();
                    boolean guardExists = "user_admission_lock".equals(serializationTable(observer));
                    assertAll(
                            () -> assertEquals(200, number(cancelled.get("status")), write(cancelled)),
                            () -> assertTrue(successful(cancelled), write(cancelled)),
                            () -> assertEquals(4, number(data(cancelled).get("notified")), write(cancelled)),
                            () -> assertEquals(400, number(admitted.get("status")), write(admitted)),
                            () -> assertFalse(successful(admitted), write(admitted)),
                            () -> {
                                if (guardExists) {
                                    assertFalse(admissionUserLocks.isEmpty(), "Admission must retain its parent user lock");
                                    assertTrue(admissionUserLocks.stream().allMatch(lock ->
                                            "S".equals(lock.get("LOCK_MODE").toString().split(",")[0])
                                                    && "GRANTED".equals(lock.get("LOCK_STATUS"))), write(admissionUserLocks));
                                }
                            },
                            () -> assertEquals("CANCELLED", string(observer, "SELECT status FROM activity WHERE id=?", activity)),
                            () -> assertEquals("INVALID", string(observer, "SELECT status FROM invitation WHERE id=?", invitation)),
                            () -> assertEquals(List.of(4L, 0L, 0L, 0L), summary),
                            () -> assertEquals(4, scalar(observer, "SELECT COUNT(*) FROM participation " +
                                    "WHERE activity_id=? AND status='CANCELLED'", activity)),
                            () -> assertEquals(1, scalar(observer, "SELECT COUNT(*) FROM participation " +
                                    "WHERE activity_id=? AND status='WITHDRAWN'", activity)),
                            () -> assertEquals(0, scalar(observer, "SELECT COUNT(*) FROM participation " +
                                    "WHERE activity_id=? AND status IN ('FORMAL','WAITING','INVITED')", activity)),
                            () -> assertEquals(5, scalar(observer, "SELECT COUNT(*) FROM participation WHERE activity_id=?", activity)),
                            () -> assertEquals(0, scalar(observer, "SELECT COUNT(*) FROM participation_events " +
                                    "WHERE activity_id=? AND event_type='INVITE_ACCEPTED'", activity)),
                            () -> assertEquals(4, scalar(observer, "SELECT COUNT(*) FROM participation_events " +
                                    "WHERE activity_id=? AND event_type='ACTIVITY_CANCELLED'", activity)),
                            () -> assertEquals(4, scalar(observer, "SELECT COUNT(*) FROM notification " +
                                    "WHERE activity_id=? AND event_key LIKE 'notify:cancel:%'", activity)),
                            () -> assertEquals(1, scalar(observer, "SELECT COUNT(*) FROM invitation i JOIN participation p " +
                                    "ON p.id=i.participation_id WHERE p.activity_id=?", activity)));
                } finally {
                    blocker.rollback();
                    executor.shutdown();
                    if (!executor.awaitTermination(45, TimeUnit.SECONDS)) executor.shutdownNow();
                }
            }
        });
    }

    private static List<Map<String, Object>> awaitRows(Connection connection, String sql, Object... arguments)
            throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        do {
            List<Map<String, Object>> result = rows(connection, sql, arguments);
            if (!result.isEmpty()) return result;
            Thread.sleep(20);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Timed out waiting for controlled lock graph: " + sql + " " + List.of(arguments));
    }

    private static List<Map<String, Object>> rows(Connection connection, String sql, Object... arguments)
            throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            bind(statement, arguments);
            try (ResultSet result = statement.executeQuery()) {
                List<Map<String, Object>> values = new ArrayList<>();
                while (result.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int column = 1; column <= result.getMetaData().getColumnCount(); column++) {
                        Object value = result.getObject(column);
                        row.put(result.getMetaData().getColumnLabel(column),
                                value == null || value instanceof Number ? value : value.toString());
                    }
                    values.add(row);
                }
                return values;
            }
        }
    }

    private static List<Map<String, Object>> serializedPair(Fixture fixture, long firstActivity, long userId,
            Callable<Map<String, Object>> first, Callable<Map<String, Object>> second) throws Exception {
        try (Connection observer = connection(); Connection gate = connection()) {
            long gateThread = scalar(gate,
                    "SELECT THREAD_ID FROM performance_schema.threads WHERE PROCESSLIST_ID=CONNECTION_ID()");
            String table = serializationTable(observer);
            fixture.facts.put("serialization_table", table);
            if ("user_admission_lock".equals(table)) {
                fixture.facts.put("guard_rows_before_requests", scalar(observer,
                        "SELECT COUNT(*) FROM user_admission_lock WHERE user_id=?", userId));
            }
            gate.setAutoCommit(false);
            scalar(gate, "SELECT id FROM activity WHERE id=? FOR UPDATE", firstActivity);
            var executor = Executors.newFixedThreadPool(2);
            try {
                Future<Map<String, Object>> firstResponse = executor.submit(first);
                List<Map<String, Object>> firstWait = awaitRows(observer, WAITS,
                        CATALOG, "activity", Long.toString(firstActivity), gateThread);
                fixture.facts.put("first_admission_activity_wait", firstWait);
                long firstTransaction = longNumber(firstWait.get(0).get("requester_transaction_id"));
                assertTrue(firstTransaction > 0);
                Future<Map<String, Object>> secondResponse = executor.submit(second);
                List<Map<String, Object>> secondWait = awaitRows(observer, TRANSACTION_WAITS,
                        CATALOG, table, Long.toString(userId), firstTransaction);
                fixture.facts.put("second_admission_serialization_wait", secondWait);
                assertTrue(secondWait.stream().allMatch(wait ->
                        longNumber(wait.get("blocker_transaction_id")) == firstTransaction
                                && longNumber(wait.get("requester_transaction_id")) > 0
                                && longNumber(wait.get("requester_transaction_id")) != firstTransaction
                                && wait.get("requested_mode").toString().startsWith("X")
                                && "WAITING".equals(wait.get("requested_status"))), write(secondWait));
                List<Map<String, Object>> serializationLock = rows(observer,
                        "SELECT OBJECT_NAME, INDEX_NAME, LOCK_DATA, LOCK_MODE, LOCK_STATUS, THREAD_ID, ENGINE_TRANSACTION_ID, ENGINE_LOCK_ID " +
                                "FROM performance_schema.data_locks WHERE OBJECT_SCHEMA=? AND OBJECT_NAME=? " +
                                "AND INDEX_NAME='PRIMARY' AND LOCK_DATA=? AND ENGINE_TRANSACTION_ID=? " +
                                "AND ENGINE_LOCK_ID=? AND LOCK_MODE LIKE 'X%'",
                        CATALOG, table, Long.toString(userId), firstTransaction, secondWait.get(0).get("blocker_lock_id"));
                assertFalse(serializationLock.isEmpty(), "First admission must hold the user serialization row");
                fixture.facts.put("first_admission_serialization_lock", serializationLock);
                fixture.persist();
                gate.rollback();
                return List.of(firstResponse.get(35, TimeUnit.SECONDS), secondResponse.get(35, TimeUnit.SECONDS));
            } finally {
                gate.rollback();
                executor.shutdown();
                if (!executor.awaitTermination(45, TimeUnit.SECONDS)) executor.shutdownNow();
            }
        }
    }

    private static String serializationTable(Connection connection) throws SQLException {
        return scalar(connection, "SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=? AND table_name='user_admission_lock'", CATALOG) == 1
                ? "user_admission_lock" : "app_user";
    }

    private static List<Map<String, Object>> serializationLockRows(Connection connection, String table, long userId,
                                                                   long threadId) throws SQLException {
        return rows(connection,
                "SELECT OBJECT_NAME, INDEX_NAME, LOCK_DATA, LOCK_MODE, LOCK_STATUS, THREAD_ID " +
                        "FROM performance_schema.data_locks WHERE OBJECT_SCHEMA=? AND OBJECT_NAME=? " +
                        "AND INDEX_NAME='PRIMARY' AND LOCK_DATA=? AND THREAD_ID=? " +
                        "AND LOCK_STATUS='GRANTED' AND LOCK_MODE LIKE 'X%'",
                CATALOG, table, Long.toString(userId), threadId);
    }

    private static void requireStatus(Map<String, Object> response, String status) {
        assertEquals(200, number(response.get("status")), write(response));
        assertTrue(successful(response), write(response));
        assertEquals(status, data(response).get("my_status"), write(response));
    }

    private static void runCase(String name, Scenario scenario) throws Exception {
        Fixture fixture = new Fixture(name);
        try {
            scenario.run(fixture);
            fixture.facts.put("status", "PASS");
        } catch (Exception | AssertionError failure) {
            fixture.facts.put("status", "FAIL");
            fixture.facts.put("failure", failure.toString());
            throw failure;
        } finally {
            fixture.finish();
        }
    }

    private static int number(Object value) { return Integer.parseInt(value.toString()); }
    private static long longNumber(Object value) { return Long.parseLong(value.toString()); }

    private record Actor(long id, String token) {}

    @FunctionalInterface
    private interface Scenario {
        void run(Fixture fixture) throws Exception;
    }

    private static final class Fixture {
        private final String base = env("NF01_BASE_URL");
        private final String suffix = randomSuffix();
        private final List<String> accounts = new ArrayList<>();
        private final List<String> titles = new ArrayList<>();
        private final List<Long> activities = new ArrayList<>();
        private final Map<String, Object> facts = new LinkedHashMap<>();
        private final Map<String, Long> baseline;
        private final Path target;

        private Fixture(String name) throws Exception {
            target = Path.of(env("NF01_EVIDENCE_DIR"), name + ".json");
            facts.put("test", name);
            facts.put("status", "RUNNING");
            facts.put("database", CATALOG);
            facts.put("base_url", base);
            try (Connection connection = connection()) {
                baseline = fixtureCounts(connection);
            }
            facts.put("baseline_counts", baseline);
            facts.put("accounts", accounts);
            facts.put("activity_ids", activities);
        }

        private Actor actor() throws Exception {
            String account = "d3" + suffix + String.format("%02d", accounts.size());
            String password = "DfB3!" + randomSuffix();
            accounts.add(account);
            Map<String, Object> registered = request(base, "POST", "/api/v1/register", null,
                    Map.of("account", account, "password", password, "nickname", "独立回归" + accounts.size()));
            assertEquals(200, number(registered.get("status")), write(registered));
            assertTrue(successful(registered), write(registered));
            Map<String, Object> login = request(base, "POST", "/api/v1/login", null,
                    Map.of("account", account, "password", password));
            assertEquals(200, number(login.get("status")), write(login));
            assertTrue(successful(login), write(login));
            try (Connection connection = connection()) {
                return new Actor(scalar(connection, "SELECT id FROM app_user WHERE account=?", account),
                        data(login).get("token").toString());
            }
        }

        private long activity(Actor organizer, String label, int capacity, LocalDateTime start) throws Exception {
            String title = "DEF-B3 " + suffix + " " + label;
            titles.add(title);
            Map<String, Object> response = post("/api/v1/activities", organizer,
                    Map.of("title", title, "category", "学习组", "description", "单库隔离并发回归",
                            "conditions", "", "location", "江安校区回归测试点", "capacity", capacity,
                            "deadline", start.minusDays(1).toString(), "start_time", start.toString(),
                            "end_time", start.plusHours(2).toString()));
            assertEquals(200, number(response.get("status")), write(response));
            assertTrue(successful(response), write(response));
            long activity = longNumber(data(response).get("id"));
            activities.add(activity);
            return activity;
        }

        private Map<String, Object> signup(long activity, Actor member) throws Exception {
            return post("/api/v1/activities/" + activity + "/signup", member, Map.of("conditions_confirmed", true));
        }

        private Map<String, Object> post(String path, Actor actor, Map<String, Object> body) throws Exception {
            return request(base, "POST", path, actor.token(), body);
        }

        private long releaseSeat(long activity, Actor departing, Actor invitee) throws Exception {
            long participation;
            try (Connection connection = connection()) {
                participation = scalar(connection,
                        "SELECT id FROM participation WHERE activity_id=? AND user_id=?", activity, departing.id());
            }
            Map<String, Object> withdrawn = post("/api/v1/participations/" + participation + "/withdraw",
                    departing, Map.of("confirmed", true));
            assertEquals(200, number(withdrawn.get("status")), write(withdrawn));
            assertTrue(successful(withdrawn), write(withdrawn));
            try (Connection connection = connection()) {
                assertEquals("INVITED", string(connection,
                        "SELECT status FROM participation WHERE activity_id=? AND user_id=?", activity, invitee.id()),
                        "Isolated test application must permit daytime invitation promotion");
                return scalar(connection, "SELECT i.id FROM invitation i JOIN participation p ON p.id=i.participation_id " +
                        "WHERE p.activity_id=? AND p.user_id=? AND i.status='PENDING'", activity, invitee.id());
            }
        }

        private Map<String, Object> snapshot(long activity) throws Exception {
            try (Connection connection = connection()) {
                Map<String, Object> snapshot = new LinkedHashMap<>();
                snapshot.put("activity", rows(connection, "SELECT * FROM activity WHERE id=?", activity));
                snapshot.put("participations", rows(connection,
                        "SELECT * FROM participation WHERE activity_id=? ORDER BY id", activity));
                snapshot.put("invitations", rows(connection, "SELECT i.* FROM invitation i JOIN participation p " +
                        "ON p.id=i.participation_id WHERE p.activity_id=? ORDER BY i.id", activity));
                snapshot.put("events", rows(connection,
                        "SELECT * FROM participation_events WHERE activity_id=? ORDER BY id", activity));
                return snapshot;
            }
        }

        private void persist() throws Exception {
            Files.writeString(target, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(facts) + "\n");
        }

        private Map<String, Long> fixtureCounts(Connection connection) throws SQLException {
            Map<String, Long> result = counts(connection);
            if ("user_admission_lock".equals(serializationTable(connection))) {
                result.put("user_admission_lock", scalar(connection, "SELECT COUNT(*) FROM user_admission_lock"));
            }
            return result;
        }

        private void finish() throws Exception {
            List<Map<String, Object>> states = new ArrayList<>();
            for (Long activity : activities) states.add(snapshot(activity));
            facts.put("final_activity_states", states);
            persist();
            try (Connection connection = connection()) {
                for (String title : titles) cleanup(connection, List.of(), title);
                cleanup(connection, accounts, "no-activity-" + suffix);
                Map<String, Long> after = fixtureCounts(connection);
                facts.put("counts_after_cleanup", after);
                facts.put("baseline_counts_restored", baseline.equals(after));
                persist();
                assertEquals(baseline, after, "Isolated fixture cleanup must restore baseline table counts");
            }
        }
    }
}
