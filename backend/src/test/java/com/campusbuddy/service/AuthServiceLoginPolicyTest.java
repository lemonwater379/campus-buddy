package com.campusbuddy.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.TransactionStatus;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthServiceLoginPolicyTest {
    @Test
    void validCredentialsForBannedUserIssueRestrictedSession() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList("SELECT id, password_hash, status, account FROM app_user WHERE account = ?", "banneduser"))
                .thenReturn(List.of(Map.of("id", 42L, "account", "banneduser", "status", "ACTIVE",
                        "password_hash", AuthService.hash("ValidPass123"))));
        when(jdbc.queryForList("SELECT reason, expires_at FROM user_ban WHERE user_id=? AND lifted_at IS NULL", 42L))
                .thenReturn(List.of(Map.of("reason", "封禁测试依据完整", "expires_at", "2099-01-01")));
        try (var managers = mockConstruction(DataSourceTransactionManager.class);
             var transactions = mockConstruction(TransactionTemplate.class, (transaction, context) ->
                     doAnswer(invocation -> {
                         Consumer<TransactionStatus> callback = invocation.getArgument(0);
                         callback.accept(null);
                         return null;
                     }).when(transaction).executeWithoutResult(any(Consumer.class)))) {
            String token = assertDoesNotThrow(() -> new AuthService(jdbc).login("banneduser", "ValidPass123"));
            assertNotNull(token);
            assertFalse(token.isBlank());
        }
    }

    @Test
    void fifthIncorrectPasswordLocksAccountForFifteenMinutes() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList("SELECT id, password_hash, status, account FROM app_user WHERE account = ?", "lockuser"))
                .thenReturn(List.of(Map.of("id", 42L, "account", "lockuser", "status", "ACTIVE",
                        "password_hash", AuthService.hash("ValidPass123"))));
        AuthService auth = new AuthService(jdbc);
        for (int attempt = 0; attempt < 4; attempt++) assertNull(auth.login("lockuser", "wrong"));
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> auth.login("lockuser", "wrong"));
        assertTrue(failure.getMessage().contains("15"), failure.getMessage());
        assertThrows(IllegalStateException.class, () -> auth.login("lockuser", "ValidPass123"));
    }
}
