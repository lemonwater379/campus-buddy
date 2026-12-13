package com.campusbuddy.service;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ActivityRecoveryGuardTest {
    @ParameterizedTest
    @ValueSource(strings = {"OPEN", "READY", "RUNNING", "ENDED", "CANCELLED"})
    void removalAtExactStartCannotChangeAnyBusinessRows(String status) throws Exception {
        var jdbc = mock(JdbcTemplate.class);
        var source = mock(DataSource.class);
        var connection = mock(Connection.class);
        var metadata = mock(DatabaseMetaData.class);
        when(jdbc.getDataSource()).thenReturn(source);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("MySQL");
        var service = new BuddyService(jdbc, 120, 8, 22);
        var start = LocalDateTime.of(2026, 12, 10, 10, 0);
        when(jdbc.queryForMap("SELECT organizer_id, title, status, start_time FROM activity WHERE id=? FOR UPDATE", 1L))
                .thenReturn(Map.of("organizer_id", 2L, "title", "边界活动", "status", status, "start_time", start));
        when(jdbc.queryForList("SELECT * FROM participation WHERE activity_id=? AND user_id=? " +
                "AND status IN ('FORMAL','WAITING','INVITED') ORDER BY id DESC LIMIT 1 FOR UPDATE", 1L, 3L))
                .thenReturn(List.of(Map.of("id", 4L, "status", "FORMAL")));
        try (MockedStatic<LocalDateTime> clock = mockStatic(LocalDateTime.class, CALLS_REAL_METHODS)) {
            clock.when(LocalDateTime::now).thenReturn(start);
            IllegalStateException denied = assertThrows(IllegalStateException.class,
                    () -> service.removeMember(1L, 2L, 3L, "开始时必须保持原有参与状态"));
            assertEquals("活动已开始或不可操作，不能移出成员", denied.getMessage());
        }
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}
