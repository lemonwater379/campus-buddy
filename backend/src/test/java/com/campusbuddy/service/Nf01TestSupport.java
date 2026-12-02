package com.campusbuddy.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Test-only support for isolated NF-01 fixtures. No production database reset is used. */
final class Nf01TestSupport {
    static final ObjectMapper JSON = new ObjectMapper();
    static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();

    private Nf01TestSupport() {}

    static String env(String name) {
        String value = System.getenv(name);
        if (value == null || (value.isBlank() && !"NF01_DB_PASSWORD".equals(name)))
            throw new IllegalStateException("Missing env " + name);
        return value;
    }

    static Connection connection() throws SQLException {
        String driver = env("NF01_DB_DRIVER");
        try {
            Class.forName(driver);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("JDBC driver unavailable", e);
        }
        return DriverManager.getConnection(env("NF01_DB_URL"), env("NF01_DB_USER"), env("NF01_DB_PASSWORD"));
    }

    static Map<String, Object> request(String base, String method, String path, String token,
                                       Object body) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(45)).header("Content-Type", "application/json");
        if (token != null) builder.header("Authorization", "Bearer " + token);
        HttpRequest request = builder.method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(write(body)))
                .build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", response.statusCode());
        result.put("body", JSON.readValue(response.body(), new TypeReference<Map<String, Object>>() {}));
        return result;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> data(Map<String, Object> envelope) {
        Object value = ((Map<String, Object>) envelope.get("body")).get("data");
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    @SuppressWarnings("unchecked")
    static boolean successful(Map<String, Object> envelope) {
        return Boolean.TRUE.equals(((Map<String, Object>) envelope.get("body")).get("success"));
    }

    static String write(Object value) {
        try { return JSON.writeValueAsString(value); }
        catch (IOException e) { throw new IllegalStateException("Could not encode test evidence", e); }
    }

    static void evidence(Map<String, Object> value) {
        String target = System.getenv("NF01_EVIDENCE_FILE");
        if (target == null || target.isBlank()) return;
        try {
            Path path = Path.of(target);
            Files.createDirectories(path.toAbsolutePath().getParent());
            Files.writeString(path, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(value) + "\n");
        } catch (IOException e) {
            throw new IllegalStateException("Could not persist NF-01 evidence", e);
        }
    }

    static String randomSuffix() { return UUID.randomUUID().toString().replace("-", "").substring(0, 12); }

    static long scalar(Connection connection, String sql, Object... args) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, args);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) throw new SQLException("Scalar query returned no rows");
                return rs.getLong(1);
            }
        }
    }

    static String string(Connection connection, String sql, Object... args) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, args);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) return null;
                return rs.getString(1);
            }
        }
    }

    static List<Long> ids(Connection connection, String sql, Object... args) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, args);
            try (ResultSet rs = statement.executeQuery()) {
                List<Long> result = new ArrayList<>();
                while (rs.next()) result.add(rs.getLong(1));
                return result;
            }
        }
    }

    static void execute(Connection connection, String sql, Object... args) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, args);
            statement.executeUpdate();
        }
    }

    static void bind(PreparedStatement statement, Object... args) throws SQLException {
        for (int index = 0; index < args.length; index++) statement.setObject(index + 1, args[index]);
    }

    static Map<String, Long> counts(Connection connection) throws SQLException {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String table : List.of("app_user", "activity", "participation", "invitation", "notification"))
            counts.put(table, scalar(connection, "SELECT COUNT(*) FROM " + table));
        return counts;
    }

    /** Delete only rows reachable from the explicitly recorded accounts and title. */
    static Map<String, Long> cleanup(Connection connection, List<String> accounts, String title)
            throws SQLException {
        connection.setAutoCommit(false);
        try {
            List<Long> userIds = idsByAccounts(connection, accounts);
            List<Long> activityIds = ids(connection, "SELECT id FROM activity WHERE title=?", title);
            Long activityId = activityIds.isEmpty() ? null : activityIds.get(0);
            if (activityId == null && !userIds.isEmpty()) {
                List<Long> found = ids(connection, "SELECT id FROM activity WHERE organizer_id=?", userIds.get(0));
                if (found.size() == 1) activityId = found.get(0);
            }
            List<Long> participationIds = activityId == null ? List.of()
                    : ids(connection, "SELECT id FROM participation WHERE activity_id=?", activityId);

            if (activityId != null) {
                execute(connection, "DELETE FROM activity_change_log WHERE activity_id=?", activityId);
                execute(connection, "DELETE FROM participation_events WHERE activity_id=?", activityId);
                execute(connection, "DELETE FROM notification WHERE activity_id=?", activityId);
            }
            if (!participationIds.isEmpty()) {
                deleteIn(connection, "DELETE FROM notification WHERE invitation_id IN (SELECT id FROM invitation WHERE participation_id IN (%s))",
                        participationIds);
                deleteIn(connection, "DELETE FROM participation_events WHERE participation_id IN (%s)", participationIds);
                deleteIn(connection, "DELETE FROM feedback WHERE participation_id IN (%s)", participationIds);
                deleteIn(connection, "DELETE FROM attendance_revision WHERE attendance_id IN (SELECT id FROM attendance WHERE participation_id IN (%s))",
                        participationIds);
                deleteIn(connection, "DELETE FROM attendance WHERE participation_id IN (%s)", participationIds);
                deleteIn(connection, "DELETE FROM checkin WHERE participation_id IN (%s)", participationIds);
                deleteIn(connection, "DELETE FROM invitation WHERE participation_id IN (%s)", participationIds);
                deleteIn(connection, "DELETE FROM participation WHERE id IN (%s)", participationIds);
            }
            if (activityId != null) {
                execute(connection, "DELETE FROM activity_change_log WHERE activity_id=?", activityId);
                execute(connection, "DELETE FROM participation_events WHERE activity_id=?", activityId);
                execute(connection, "DELETE FROM checkin_attempt WHERE activity_id=?", activityId);
                execute(connection, "DELETE FROM activity WHERE id=?", activityId);
            }
            if (!userIds.isEmpty()) {
                deleteIn(connection, "DELETE FROM notification WHERE user_id IN (%s)", userIds);
                deleteIn(connection, "DELETE FROM participation_events WHERE user_id IN (%s)", userIds);
                deleteIn(connection, "DELETE FROM command_receipts WHERE user_id IN (%s)", userIds);
                deleteIn(connection, "DELETE FROM auth_session WHERE user_id IN (%s)", userIds);
                deleteIn(connection, "DELETE FROM app_user WHERE id IN (%s)", userIds);
            }
            connection.commit();
            return counts(connection);
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    private static List<Long> idsByAccounts(Connection connection, List<String> accounts) throws SQLException {
        if (accounts.isEmpty()) return List.of();
        return ids(connection, "SELECT id FROM app_user WHERE account IN (" + marks(accounts.size()) + ")", accounts.toArray());
    }

    private static String marks(int size) { return String.join(",", java.util.Collections.nCopies(size, "?")); }

    private static void deleteIn(Connection connection, String template, List<Long> values) throws SQLException {
        if (values.isEmpty()) return;
        String marks = marks(values.size());
        String sql = template.contains("%s") ? template.formatted(marks) : template;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, values.toArray());
            statement.executeUpdate();
        }
    }

    static LocalDateTime nowSeconds() { return LocalDateTime.now().withNano(0); }

    static Timestamp ts(LocalDateTime time) { return Timestamp.valueOf(time); }

    static String databaseProduct(Connection connection) throws SQLException {
        return connection.getMetaData().getDatabaseProductName();
    }

}
