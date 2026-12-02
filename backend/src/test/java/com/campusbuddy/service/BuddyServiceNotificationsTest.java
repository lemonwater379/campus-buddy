package com.campusbuddy.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BuddyServiceNotificationsTest {
    @Test
    void pageRowsAndCountsComeFromOneQuery() throws Exception {
        List<String> queries = new ArrayList<>();
        JdbcTemplate jdbc = mockJdbc("PostgreSQL", (sql, args) -> {
            queries.add(sql);
            List<Map<String, Object>> rows = new ArrayList<>();
            for (long id = 10; id > 0; id--) rows.add(notification(id, null, 10L, 10L));
            return rows;
        });

        Map<String, Object> result = new BuddyService(jdbc, 120, 8, 22)
                .listNotifications(7L, 1, 20, false);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.get("items");
        assertAll(
                () -> assertEquals(1, queries.size()),
                () -> assertEquals(10L, result.get("total")),
                () -> assertEquals(10L, result.get("unread")),
                () -> assertEquals(10, items.size()),
                () -> assertFalse(items.get(0).containsKey("total")),
                () -> assertFalse(items.get(0).containsKey("unread")));
    }

    @Test
    void emptyPageStillReturnsSnapshotCounts() throws Exception {
        JdbcTemplate jdbc = mockJdbc("PostgreSQL", (sql, args) ->
                List.of(notification(null, null, 3L, 2L)));

        Map<String, Object> result = new BuddyService(jdbc, 120, 8, 22)
                .listNotifications(7L, 9, 20, false);

        assertAll(
                () -> assertTrue(((List<?>) result.get("items")).isEmpty()),
                () -> assertEquals(3L, result.get("total")),
                () -> assertEquals(2L, result.get("unread")));
    }

    @Test
    void postgresNotificationPageAndCountsAgree() {
        verifyDatabase("TASK1_PG",
                "jdbc:postgresql://127.0.0.1:5433/campus_buddy", "postgres");
    }

    @Test
    void mysqlNotificationPageAndCountsAgree() {
        verifyDatabase("TASK1_MYSQL",
                "jdbc:mysql://127.0.0.1:3306/campus_buddy"
                        + "?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai",
                "root");
    }

    private static void verifyDatabase(String prefix, String defaultUrl, String defaultUser) {
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
                env(prefix + "_URL", defaultUrl), env(prefix + "_USER", defaultUser),
                env(prefix + "_PASSWORD", "")));
        long userId = jdbc.queryForObject("SELECT id FROM app_user ORDER BY id LIMIT 1", Long.class);
        BuddyService service = new BuddyService(jdbc, 120, 8, 22);

        Map<String, Object> all = service.listNotifications(userId, 1, 100, false);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) all.get("items");
        long total = ((Number) all.get("total")).longValue();
        long unread = ((Number) all.get("unread")).longValue();
        assertTrue(total <= 100, prefix + ": fixture notification count exceeds test page size");
        assertEquals(total, items.size(), prefix + ": page rows and total must share one snapshot");
        assertEquals(items.stream().filter(row -> row.get("read_at") == null).count(), unread,
                prefix + ": unread count must agree with the same page snapshot");

        Map<String, Object> unreadOnly = service.listNotifications(userId, 1, 100, true);
        assertEquals(((Number) unreadOnly.get("total")).longValue(),
                ((Number) unreadOnly.get("unread")).longValue(),
                prefix + ": unread filter total must equal the snapshot unread count");
        System.out.printf("%s: total=%d unread=%d page_rows=%d unread_page_total=%d%n",
                prefix, total, unread, items.size(), unreadOnly.get("total"));
    }

    private static JdbcTemplate mockJdbc(String productName, QueryResult queryResult) throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn(productName);
        return mock(JdbcTemplate.class, invocation -> {
            if ("getDataSource".equals(invocation.getMethod().getName())) return source;
            Object[] raw = invocation.getRawArguments();
            if ("queryForObject".equals(invocation.getMethod().getName())) {
                queryResult.run((String) raw[0], new Object[0]);
                // Before the page query, the old count sees only nine published rows.
                return 9L;
            }
            if ("queryForList".equals(invocation.getMethod().getName())) {
                String sql = (String) raw[0];
                Object[] args = raw.length > 1 && raw[1] instanceof Object[] a ? a : new Object[0];
                return queryResult.run(sql, args);
            }
            throw new AssertionError("Unstubbed JDBC call: " + invocation.getMethod().getName());
        });
    }

    private static Map<String, Object> notification(Long id, String readAt, Long total, Long unread) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("read_at", readAt);
        row.put("content", "TEST notification");
        row.put("total", total);
        row.put("unread", unread);
        return row;
    }

    private static String env(String name, String fallback) {
        return System.getenv().getOrDefault(name, fallback);
    }

    @FunctionalInterface
    private interface QueryResult {
        List<Map<String, Object>> run(String sql, Object[] args);
    }
}
