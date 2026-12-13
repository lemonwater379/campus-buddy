package com.campusbuddy.controller;

import com.campusbuddy.service.AuthService;
import com.campusbuddy.service.GovernanceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RestrictedAccountFilterTest {
    @Test
    void restrictedSessionsCannotUseOrdinaryOrAdminRoutes() throws Exception {
        for (String method : new String[]{"GET", "POST", "PUT", "PATCH", "DELETE"}) {
            for (String path : new String[]{"/activities", "/activities/1", "/activities/1/signup",
                    "/admin/users", "/admin/activities", "/me/profile", "/my/1", "/my/organized/1", "/notifications",
                    "/notifications/1", "/notifications/read-all",
                    "/appeals/mine/../admin/users", "/appeals/1/review", "/evidence/1/extra"}) {
                AuthService auth = mock(AuthService.class);
                GovernanceService governance = mock(GovernanceService.class);
                when(auth.userId("Bearer restricted")).thenReturn(42L);
                when(governance.isBanned(42L)).thenReturn(true);
                MockHttpServletRequest request = new MockHttpServletRequest(method, "/api/v1" + path);
                request.setServletPath("/api/v1" + path);
                request.addHeader("Authorization", "Bearer restricted");
                MockHttpServletResponse response = new MockHttpServletResponse();
                FilterChain chain = mock(FilterChain.class);
                new RestrictedAccountFilter(auth, governance, new ApiSupport(new ObjectMapper()))
                        .doFilter(request, response, chain);
                assertEquals(403, response.getStatus(), method + path);
                assertTrue(response.getContentAsString().contains("ACCOUNT_RESTRICTED"));
                verifyNoInteractions(chain);
            }
        }
    }

    @Test
    void restrictedSessionsKeepExactOwnHistoryReadRoutes() throws Exception {
        AuthService auth = mock(AuthService.class);
        GovernanceService governance = mock(GovernanceService.class);
        when(auth.userId("Bearer restricted")).thenReturn(42L);
        when(governance.isBanned(42L)).thenReturn(true);
        for (String path : new String[]{"/my", "/my/organized"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1" + path);
            request.setServletPath("/api/v1" + path);
            request.setQueryString("type=HISTORY&user_id=99");
            request.addHeader("Authorization", "Bearer restricted");
            MockHttpServletResponse response = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);
            new RestrictedAccountFilter(auth, governance, new ApiSupport(new ObjectMapper()))
                    .doFilter(request, response, chain);
            assertEquals(200, response.getStatus(), path);
            verify(chain).doFilter(request, response);
        }
    }

    @Test
    void restrictedPlainAndNonHistoryListsAreForbidden() throws Exception {
        // 2026-12-12 用户裁定选 (a)：原样及非历史作用域列表 403，仅历史作用域放行。
        AuthService auth = mock(AuthService.class);
        GovernanceService governance = mock(GovernanceService.class);
        when(auth.userId("Bearer <redacted>")).thenReturn(42L);
        when(governance.isBanned(42L)).thenReturn(true);
        for (String[] route : new String[][]{{"/my", null}, {"/my/organized", null},
                {"/my", "type=FORMAL"}, {"/my", "type=WAITING"},
                {"/my/organized", "type=FORMAL"}, {"/my", "pageSize=50"}}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1" + route[0]);
            request.setServletPath("/api/v1" + route[0]);
            if (route[1] != null) {
                request.setQueryString(route[1]);
                for (String pair : route[1].split("&")) {
                    String[] kv = pair.split("=", 2);
                    request.addParameter(kv[0], kv[1]);
                }
            }
            request.addHeader("Authorization", "Bearer <redacted>");
            MockHttpServletResponse response = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);
            new RestrictedAccountFilter(auth, governance, new ApiSupport(new ObjectMapper()))
                    .doFilter(request, response, chain);
            assertEquals(403, response.getStatus(), route[0] + "?" + route[1]);
            assertTrue(response.getContentAsString().contains("ACCOUNT_RESTRICTED"));
            verifyNoInteractions(chain);
        }
    }

    @Test
    void restrictedHistoryRoutesRemainReadOnly() throws Exception {
        AuthService auth = mock(AuthService.class);
        GovernanceService governance = mock(GovernanceService.class);
        when(auth.userId("Bearer restricted")).thenReturn(42L);
        when(governance.isBanned(42L)).thenReturn(true);
        for (String path : new String[]{"/my", "/my/organized"}) {
            for (String method : new String[]{"POST", "PUT", "PATCH", "DELETE"}) {
                MockHttpServletRequest request = new MockHttpServletRequest(method, "/api/v1" + path);
                request.setServletPath("/api/v1" + path);
                request.addHeader("Authorization", "Bearer restricted");
                MockHttpServletResponse response = new MockHttpServletResponse();
                FilterChain chain = mock(FilterChain.class);
                new RestrictedAccountFilter(auth, governance, new ApiSupport(new ObjectMapper()))
                        .doFilter(request, response, chain);
                assertEquals(403, response.getStatus(), method + path);
                verifyNoInteractions(chain);
            }
        }
    }

    @Test
    void restrictedSessionsKeepOwnReliefRoutes() throws Exception {
        AuthService auth = mock(AuthService.class);
        GovernanceService governance = mock(GovernanceService.class);
        when(auth.userId("Bearer restricted")).thenReturn(42L);
        when(governance.isBanned(42L)).thenReturn(true);
        for (String route : new String[]{"GET /me", "GET /me/restrictions", "GET /appeals/mine",
                "GET /appeals/1", "GET /complaints/mine", "GET /complaints/1", "GET /evidence/1",
                "POST /appeals", "POST /evidence", "POST /recovery", "GET /recovery/1",
                "POST /recovery/reset", "POST /auth/logout"}) {
            String[] parts = route.split(" ");
            MockHttpServletRequest request = new MockHttpServletRequest(parts[0], "/api/v1" + parts[1]);
            request.setServletPath("/api/v1" + parts[1]);
            request.addHeader("Authorization", "Bearer restricted");
            FilterChain chain = mock(FilterChain.class);
            new RestrictedAccountFilter(auth, governance, new ApiSupport(new ObjectMapper()))
                    .doFilter(request, new MockHttpServletResponse(), chain);
            verify(chain).doFilter(eq(request), any());
        }
    }
}
