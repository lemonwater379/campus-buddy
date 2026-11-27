package com.campusbuddy.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PasswordUpdatePolicyTest {
    @Test
    void changePasswordRejectsTwentyOneCharacters() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList("SELECT password_hash, account FROM app_user WHERE id=?", 42L))
                .thenReturn(List.of(Map.of("password_hash", AuthService.hash("OldPass123"), "account", "ordinary")));
        try (var managers = mockConstruction(DataSourceTransactionManager.class);
             var transactions = mockConstruction(TransactionTemplate.class)) {
            assertThrows(ValidationException.class, () -> new AuthService(jdbc)
                    .changePassword(42L, "OldPass123", "a12345678901234567890"));
            verify(jdbc, never()).update(startsWith("UPDATE app_user"), any(Object[].class));
        }
    }

    @Test
    void recoveryRejectsTwentyOneCharactersBeforeChangingCredential() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        when(jdbc.getDataSource()).thenReturn(source);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("MySQL");
        when(jdbc.queryForList(startsWith("SELECT r.*"), anyString())).thenReturn(List.of(Map.of(
                "account", "ordinary", "reset_expires_at", LocalDateTime.now().plusMinutes(5),
                "applicant_id", 42L, "id", 1L)));
        GovernanceService governance = new GovernanceService(jdbc, mock(AuthService.class),
                mock(BuddyService.class), mock(AttendanceService.class), new ObjectMapper(), 30);
        assertThrows(ValidationException.class, () -> governance
                .resetPasswordWithCredential("isolated-credential", "a12345678901234567890"));
        verify(jdbc, never()).update(startsWith("UPDATE app_user"), any(Object[].class));
    }
}
