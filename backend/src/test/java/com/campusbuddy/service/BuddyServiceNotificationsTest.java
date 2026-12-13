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

    // 通知可删除（2026-12-12）：软删口径——本人已发布可删、重复删幂等、
    // 他人/不存在统一拒绝、批量只清已读、未读数随删一致。
    @Test
    void deleteOwnPublishedThenRepeatIsIdempotent() throws Exception {
        FakeNotifications fake = new FakeNotifications();
        fake.add(1L, 7L, "PUBLISHED", false);
        fake.add(2L, 7L, "PUBLISHED", true);
        BuddyService service = new BuddyService(fake.jdbc(), 120, 8, 22);

        Map<String, Object> first = service.deleteNotification(7L, 1L);
        assertAll(
                () -> assertEquals(true, first.get("deleted")),
                () -> assertEquals(false, first.get("already_deleted")),
                () -> assertEquals(0, first.get("unread")),
                () -> assertEquals("DELETED", fake.status(1L)));

        Map<String, Object> repeat = service.deleteNotification(7L, 1L);
        assertAll(
                () -> assertEquals(true, repeat.get("deleted")),
                () -> assertEquals(true, repeat.get("already_deleted")),
                () -> assertEquals(0, repeat.get("unread")));
    }

    @Test
    void deleteOthersOrMissingIsRejectedWithoutLeaking() throws Exception {
        FakeNotifications fake = new FakeNotifications();
        fake.add(1L, 8L, "PUBLISHED", false);
        fake.add(2L, 7L, "PENDING", false);
        BuddyService service = new BuddyService(fake.jdbc(), 120, 8, 22);

        assertEquals("通知不存在",
                assertThrows(IllegalStateException.class, () -> service.deleteNotification(7L, 1L)).getMessage());
        assertEquals("通知不存在",
                assertThrows(IllegalStateException.class, () -> service.deleteNotification(7L, 999L)).getMessage());
        assertEquals("通知不存在",
                assertThrows(IllegalStateException.class, () -> service.deleteNotification(7L, 2L)).getMessage());
        assertEquals("PUBLISHED", fake.status(1L));
        assertEquals("PENDING", fake.status(2L));
    }

    @Test
    void clearReadOnlyKeepsUnreadAndIsIdempotent() throws Exception {
        FakeNotifications fake = new FakeNotifications();
        fake.add(1L, 7L, "PUBLISHED", true);
        fake.add(2L, 7L, "PUBLISHED", true);
        fake.add(3L, 7L, "PUBLISHED", false);
        fake.add(4L, 8L, "PUBLISHED", true);
        BuddyService service = new BuddyService(fake.jdbc(), 120, 8, 22);

        Map<String, Object> cleared = service.clearReadNotifications(7L);
        assertAll(
                () -> assertEquals(2, cleared.get("deleted")),
                () -> assertEquals("read", cleared.get("scope")),
                () -> assertEquals(1, cleared.get("unread")),
                () -> assertEquals("DELETED", fake.status(1L)),
                () -> assertEquals("PUBLISHED", fake.status(3L)),
                () -> assertEquals("PUBLISHED", fake.status(4L)));

        assertEquals(0, service.clearReadNotifications(7L).get("deleted"));
    }

    /** 内存假 notification 表：按服务层 SQL 片段模拟软删/计数语义。 */
    private static final class FakeNotifications {
        private record Row(long userId, String[] status, boolean read) {}
        private final Map<Long, Row> rows = new LinkedHashMap<>();

        void add(long id, long userId, String status, boolean read) {
            rows.put(id, new Row(userId, new String[]{status}, read));
        }

        String status(long id) { return rows.get(id).status()[0]; }

        JdbcTemplate jdbc() throws Exception {
            DataSource source = mock(DataSource.class);
            Connection connection = mock(Connection.class);
            DatabaseMetaData metadata = mock(DatabaseMetaData.class);
            when(source.getConnection()).thenReturn(connection);
            when(connection.getMetaData()).thenReturn(metadata);
            when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
            return mock(JdbcTemplate.class, invocation -> {
                if ("getDataSource".equals(invocation.getMethod().getName())) return source;
                Object[] raw = invocation.getRawArguments();
                String sql = (String) raw[0];
                Object[] args = raw.length > 1 && raw[raw.length - 1] instanceof Object[] a ? a : new Object[0];
                if ("update".equals(invocation.getMethod().getName())) {
                    int changed = 0;
                    if (sql.contains("read_at IS NOT NULL")) {
                        long userId = ((Number) args[0]).longValue();
                        for (Row row : rows.values()) {
                            if (row.userId() == userId && row.read() && "PUBLISHED".equals(row.status()[0])) {
                                row.status()[0] = "DELETED";
                                changed++;
                            }
                        }
                    } else {
                        long id = ((Number) args[0]).longValue();
                        long userId = ((Number) args[1]).longValue();
                        Row row = rows.get(id);
                        if (row != null && row.userId() == userId && "PUBLISHED".equals(row.status()[0])) {
                            row.status()[0] = "DELETED";
                            changed = 1;
                        }
                    }
                    return changed;
                }
                if ("queryForObject".equals(invocation.getMethod().getName())) {
                    if (sql.contains("status='DELETED'")) {
                        long id = ((Number) args[0]).longValue();
                        long userId = ((Number) args[1]).longValue();
                        Row row = rows.get(id);
                        return row != null && row.userId() == userId && "DELETED".equals(row.status()[0]) ? 1 : 0;
                    }
                    long userId = ((Number) args[0]).longValue();
                    return (int) rows.values().stream()
                            .filter(r -> r.userId() == userId && !r.read() && "PUBLISHED".equals(r.status()[0]))
                            .count();
                }
                throw new AssertionError("Unstubbed JDBC call: " + invocation.getMethod().getName());
            });
        }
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
