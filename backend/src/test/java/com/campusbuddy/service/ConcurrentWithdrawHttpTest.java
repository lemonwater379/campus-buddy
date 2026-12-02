package com.campusbuddy.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.campusbuddy.service.Nf01TestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real HTTP/API race regression. Run against one isolated scratch-port backend per DB. */
class ConcurrentWithdrawHttpTest {
    @Test
    @EnabledIfEnvironmentVariable(named = "NF01_BASE_URL", matches = ".+")
    void sixConcurrentFormalWithdrawalsPromoteQueueWithoutDuplicateInvites() throws Exception {
        String base = env("NF01_BASE_URL");
        String suffix = randomSuffix();
        String prefix = "nf01" + suffix;
        String title = "NF01并发退出" + suffix;
        List<String> accounts = new ArrayList<>();
        List<String> passwords = new ArrayList<>();
        List<String> tokens = new ArrayList<>();
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("database", env("NF01_DB_LABEL"));
        evidence.put("base_url", base);
        evidence.put("fixture_title", title);
        evidence.put("status", "RUNNING");

        Map<String, Long> baseline;
        long activityId = -1;
        try (Connection connection = connection()) {
            baseline = counts(connection);
            evidence.put("baseline_counts", baseline);
        }

        try {
            for (int i = 0; i < 19; i++) {
                String account = prefix + String.format("%02d", i);
                String password = "Nf01!" + randomSuffix();
                accounts.add(account);
                passwords.add(password);
                Map<String, Object> registered = request(base, "POST", "/api/v1/register", null,
                        Map.of("account", account, "password", password, "nickname", "并发测试" + i));
                assertEquals(200, registered.get("status"), write(registered));
                assertTrue(successful(registered), write(registered));
                Map<String, Object> login = request(base, "POST", "/api/v1/login", null,
                        Map.of("account", account, "password", password));
                assertEquals(200, login.get("status"), write(login));
                assertTrue(successful(login), write(login));
                tokens.add((String) data(login).get("token"));
            }

            LocalDateTime start = LocalDateTime.now().withNano(0).plusDays(45).withHour(16).withMinute(30);
            Map<String, Object> activity = request(base, "POST", "/api/v1/activities", tokens.get(0),
                    Map.of("title", title, "category", "学习组", "description", "NF-01独立并发夹具",
                            "conditions", "", "location", "江安校区集合点", "capacity", 6,
                            "deadline", start.minusDays(1).toString(), "start_time", start.toString(),
                            "end_time", start.plusHours(2).toString()));
            assertEquals(200, activity.get("status"), write(activity));
            assertTrue(successful(activity), write(activity));
            activityId = longValue(data(activity).get("id"));
            evidence.put("activity_id", activityId);
            evidence.put("accounts", accounts);

            List<Long> formal = new ArrayList<>();
            for (int i = 1; i < 19; i++) {
                Map<String, Object> signup = request(base, "POST", "/api/v1/activities/" + activityId + "/signup",
                        tokens.get(i), Map.of("conditions_confirmed", true));
                assertEquals(200, signup.get("status"), write(signup));
                assertTrue(successful(signup), write(signup));
                Map<String, Object> data = data(signup);
                String expected = i <= 6 ? "FORMAL" : "WAITING";
                assertEquals(expected, data.get("my_status"), write(signup));
                if (i <= 6) formal.add(longValue(data.get("participation_id")));
            }
            evidence.put("formal_participation_ids", formal);
            evidence.put("fixture_ready", true);

            Map<String, Object> isolation = snapshotProbe(activityId, evidence);
            evidence.put("same_transaction_snapshot_probe", isolation);

            CyclicBarrier barrier = new CyclicBarrier(6);
            var executor = Executors.newFixedThreadPool(6);
            List<Future<Map<String, Object>>> futures = new ArrayList<>();
            try {
                for (int i = 0; i < formal.size(); i++) {
                    int person = i + 1;
                    long participationId = formal.get(i);
                    futures.add(executor.submit(() -> {
                        barrier.await();
                        Map<String, Object> response = request(base, "POST",
                                "/api/v1/participations/" + participationId + "/withdraw",
                                tokens.get(person), Map.of("confirmed", true));
                        Map<String, Object> result = new LinkedHashMap<>(response);
                        result.put("participation_id", participationId);
                        return result;
                    }));
                }
                List<Map<String, Object>> responses = new ArrayList<>();
                for (Future<Map<String, Object>> future : futures) responses.add(future.get());
                evidence.put("withdraw_responses", responses);
            } finally {
                executor.shutdownNow();
            }

            try (Connection connection = connection()) {
                List<Long> withdrawn = ids(connection,
                        "SELECT id FROM participation WHERE activity_id=? AND status='WITHDRAWN' ORDER BY id", activityId);
                List<Long> invited = ids(connection,
                        "SELECT id FROM participation WHERE activity_id=? AND status='INVITED' ORDER BY queued_at,id", activityId);
                List<Long> queue = ids(connection,
                        "SELECT id FROM participation WHERE activity_id=? ORDER BY queued_at,id", activityId);
                List<Long> orderedWaiting = ids(connection,
                        "SELECT id FROM participation WHERE activity_id=? AND user_id IN " +
                                "(SELECT id FROM app_user WHERE account IN (" + marks(12) + ")) ORDER BY queued_at,id",
                        concat(activityId, accounts.subList(7, 19).toArray()));
                List<Long> invitedFromQueue = orderedWaiting.subList(0, 6);
                long pending = scalar(connection,
                        "SELECT COUNT(*) FROM invitation i JOIN participation p ON p.id=i.participation_id " +
                                "WHERE p.activity_id=? AND i.status='PENDING' AND i.expires_at>?", activityId, ts(nowSeconds()));
                long duplicateInviteParticipation = scalar(connection,
                        "SELECT COUNT(*) FROM (SELECT participation_id FROM invitation WHERE participation_id IN " +
                                "(SELECT id FROM participation WHERE activity_id=?) GROUP BY participation_id HAVING COUNT(*)<>1) d",
                        activityId);
                long formalCount = scalar(connection,
                        "SELECT COUNT(*) FROM participation WHERE activity_id=? AND status='FORMAL'", activityId);
                long occupancy = formalCount + pending;
                Map<String, Object> readback = new LinkedHashMap<>();
                readback.put("withdrawn_ids", withdrawn);
                readback.put("invited_ids_in_queue_order", invited);
                readback.put("first_six_waiting_ids", invitedFromQueue);
                readback.put("pending_unexpired_invites", pending);
                readback.put("formal_count", formalCount);
                readback.put("effective_occupancy", occupancy);
                readback.put("invitations_per_participation_violation_groups", duplicateInviteParticipation);
                evidence.put("readback", readback);

                List<Map<String, Object>> responses = (List<Map<String, Object>>) evidence.get("withdraw_responses");
                long httpSuccesses = responses.stream().filter(r -> Integer.valueOf(200).equals(r.get("status"))
                        && Boolean.TRUE.equals(successful(r))).count();
                long serverErrors = responses.stream().filter(r -> ((Number) r.get("status")).intValue() >= 500).count();
                evidence.put("http_success_count", httpSuccesses);
                evidence.put("server_error_count", serverErrors);
                evidence.put("status", "ASSERTING");
                evidence(evidence);

                assertEquals(6, httpSuccesses, write(evidence));
                assertEquals(0, serverErrors, write(evidence));
                assertEquals(6, withdrawn.size(), write(evidence));
                assertEquals(invitedFromQueue, invited, write(evidence));
                assertEquals(6, pending, write(evidence));
                assertEquals(0, duplicateInviteParticipation, write(evidence));
                assertTrue(occupancy <= 6, write(evidence));
            }
            evidence.put("status", "PASS");
        } catch (Throwable failure) {
            evidence.put("status", "FAIL");
            evidence.put("failure", failure.toString());
            evidence(evidence);
            if (failure instanceof Exception exception) throw exception;
            if (failure instanceof Error error) throw error;
            throw new RuntimeException(failure);
        } finally {
            try (Connection connection = connection()) {
                Map<String, Long> afterCleanup = cleanup(connection, accounts, title);
                evidence.put("counts_after_cleanup", afterCleanup);
                evidence.put("fixture_user_rows_remaining", idsByAccounts(connection, accounts).size());
                evidence.put("fixture_activity_rows_remaining", scalar(connection,
                        "SELECT COUNT(*) FROM activity WHERE title=?", title));
                evidence.put("baseline_counts_restored", baseline.equals(afterCleanup));
                if (!baseline.equals(afterCleanup)) evidence.put("status", "CLEANUP_COUNTS_MISMATCH");
                evidence(evidence);
                assertEquals(baseline, afterCleanup, "HTTP fixture cleanup must restore table counts");
            }
        }
    }

    /** Shows whether an ordinary read after waiting on the activity lock sees the pre-commit snapshot. */
    private Map<String, Object> snapshotProbe(long activityId, Map<String, Object> evidence)
            throws Exception {
        List<Long> initialWaiting;
        long probeParticipation = -1;
        String eventKey = "nf01-probe:" + randomSuffix();
        LocalDateTime now = nowSeconds();
        Connection stale = connection();
        Connection setup = connection();
        boolean probeCommitted = false;
        try {
            stale.setAutoCommit(false);
            // This read deliberately precedes the commit on the second connection.
            // MySQL RR retains this snapshot; READ_COMMITTED takes a fresh snapshot per statement.
            initialWaiting = ids(stale,
                    "SELECT id FROM participation WHERE activity_id=? AND status='WAITING' ORDER BY queued_at,id", activityId);
            if (initialWaiting.size() != 12) throw new AssertionError("Fixture must start with 12 WAITING rows");
            probeParticipation = initialWaiting.get(0);
            setup.setAutoCommit(false);
            try {
                execute(setup, "UPDATE participation SET status='INVITED' WHERE id=?", probeParticipation);
                try (var generated = setup.prepareStatement(
                        "INSERT INTO invitation(participation_id,status,issued_at,expires_at,event_key) VALUES (?,'PENDING',?,?,?)",
                        java.sql.Statement.RETURN_GENERATED_KEYS)) {
                    generated.setLong(1, probeParticipation);
                    generated.setTimestamp(2, ts(now));
                    generated.setTimestamp(3, ts(now.plusSeconds(60)));
                    generated.setString(4, eventKey);
                    generated.executeUpdate();
                }
                setup.commit();
                probeCommitted = true;
            } catch (Exception e) {
                setup.rollback();
                throw e;
            }
            try (var lock = stale.prepareStatement("SELECT id FROM activity WHERE id=? FOR UPDATE")) {
                lock.setLong(1, activityId);
                try (var rs = lock.executeQuery()) { if (!rs.next()) throw new AssertionError("activity missing"); }
            }
            List<Long> ordinary = ids(stale,
                    "SELECT id FROM participation WHERE activity_id=? AND status='WAITING' ORDER BY queued_at,id", activityId);
            List<Long> current = ids(stale,
                    "SELECT id FROM participation WHERE activity_id=? AND status='WAITING' ORDER BY queued_at,id FOR UPDATE", activityId);
            Map<String, Object> probe = new LinkedHashMap<>();
            probe.put("database_product", databaseProduct(setup));
            probe.put("jdbc_transaction_isolation", stale.getTransactionIsolation());
            probe.put("early_waiting_ids", initialWaiting);
            probe.put("ordinary_waiting_ids_after_lock", ordinary);
            probe.put("current_waiting_ids_after_lock", current);
            probe.put("ordinary_first_waiting_id", ordinary.isEmpty() ? null : ordinary.get(0));
            probe.put("current_first_waiting_id", current.isEmpty() ? null : current.get(0));
            probe.put("ordinary_count", ordinary.size());
            probe.put("current_count", current.size());
            if (databaseProduct(setup).toLowerCase().contains("mysql")) {
                assertEquals(4, stale.getTransactionIsolation(), "MySQL default should be REPEATABLE_READ");
                assertEquals(12, ordinary.size(), write(probe));
                assertEquals(11, current.size(), write(probe));
                assertNotEquals(ordinary.get(0), current.get(0), write(probe));
            } else {
                assertEquals(2, stale.getTransactionIsolation(), "PostgreSQL default should be READ_COMMITTED");
                assertEquals(11, ordinary.size(), write(probe));
                assertEquals(11, current.size(), write(probe));
            }
            evidence.put("snapshot_probe_pending_rollback", true);
            stale.rollback();
            return probe;
        } finally {
            try { stale.rollback(); } catch (SQLException ignored) { }
            try { stale.close(); } catch (SQLException ignored) { }
            if (probeCommitted) {
                try {
                    setup.setAutoCommit(false);
                    execute(setup, "DELETE FROM invitation WHERE event_key=?", eventKey);
                    execute(setup, "UPDATE participation SET status='WAITING' WHERE id=?", probeParticipation);
                    setup.commit();
                    evidence.put("snapshot_probe_restored", true);
                } catch (SQLException restoreFailure) {
                    try { setup.rollback(); } catch (SQLException ignored) { }
                    evidence.put("snapshot_probe_restore_failure", restoreFailure.toString());
                }
            }
            try { setup.close(); } catch (SQLException ignored) { }
        }
    }

    private List<Long> idsByAccounts(Connection connection, List<String> accounts) throws SQLException {
        if (accounts.isEmpty()) return List.of();
        return ids(connection, "SELECT id FROM app_user WHERE account IN (" + marks(accounts.size()) + ")",
                accounts.toArray());
    }

    private static String marks(int size) {
        return String.join(",", java.util.Collections.nCopies(size, "?"));
    }

    private static long longValue(Object value) { return Long.parseLong(String.valueOf(value)); }

    private static Object[] concat(Object first, Object[] rest) {
        Object[] result = new Object[rest.length + 1];
        result[0] = first;
        System.arraycopy(rest, 0, result, 1, rest.length);
        return result;
    }
}
