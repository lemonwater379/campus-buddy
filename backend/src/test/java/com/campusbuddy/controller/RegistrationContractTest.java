package com.campusbuddy.controller;

import com.campusbuddy.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RegistrationContractTest {
    private MockMvc mvc;

    @BeforeEach
    void setup() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        when(jdbc.getDataSource()).thenReturn(dataSource);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("MySQL");
        mvc = MockMvcBuilders.standaloneSetup(new ApiV1Controller(jdbc,
                mock(AuthService.class), mock(BuddyService.class), mock(IdempotencyService.class),
                new ApiSupport(new com.fasterxml.jackson.databind.ObjectMapper()), mock(AttendanceService.class), mock(CreditService.class),
                mock(GovernanceService.class))).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345678", "abcdefgh", "a123456", "a12345678901234567890"})
    void registrationRejectsPasswordsOutsideSrsPolicy(String password) throws Exception {
        mvc.perform(post("/api/v1/register").contentType("application/json")
                        .content("{\"account\":\"contractuser\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.fieldErrors.password").isNotEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"a1234567", "a1234567890123456789"})
    void registrationAcceptsBothSrsLengthBoundaries(String password) throws Exception {
        mvc.perform(post("/api/v1/register").contentType("application/json")
                        .content("{\"account\":\"contractuser\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
    }
}
