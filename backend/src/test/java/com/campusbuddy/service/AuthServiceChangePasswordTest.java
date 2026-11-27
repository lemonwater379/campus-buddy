package com.campusbuddy.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.mockito.MockedConstruction;

import org.springframework.transaction.TransactionStatus;
import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

class AuthServiceChangePasswordTest {
    @Test
    void changePasswordCommitsCredentialAndSessionRevocationTogether() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        AuthService service = new AuthService(jdbc);
        when(jdbc.queryForList("SELECT password_hash, account FROM app_user WHERE id=?", 100L))
                .thenReturn(List.of(Map.of(
                        "password_hash", AuthService.hash("OldPass123456"),
                        "account", "regularuser")));

        List<String> updateSql = new ArrayList<>();
        when(jdbc.update(any(String.class), any(Object[].class))).thenAnswer(invocation -> {
            updateSql.add(invocation.getArgument(0));
            return 1;
        });
        try (var dataSourceManagerConstruction =
                mockConstruction(DataSourceTransactionManager.class)) {
            try (var transactionConstruction = mockConstruction(TransactionTemplate.class,
                    (mock, context) -> doAnswer(call -> {
                        Consumer<TransactionStatus> callback = call.getArgument(0);
                        callback.accept(null);
                        return null;
                    }).when(mock).executeWithoutResult(any(Consumer.class)))) {
                service.changePassword(100L, "OldPass123456", "NewPass123456");
            }
        }
        assertEquals(2, updateSql.size());
        assertEquals("UPDATE app_user SET password_hash=? WHERE id=?", updateSql.get(0));
        assertEquals("DELETE FROM auth_session WHERE user_id=?", updateSql.get(1));
    }
}
