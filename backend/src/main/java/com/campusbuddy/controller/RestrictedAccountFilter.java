package com.campusbuddy.controller;

import com.campusbuddy.service.AuthService;
import com.campusbuddy.service.GovernanceService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

@Component
public class RestrictedAccountFilter extends OncePerRequestFilter {
    private static final Set<String> READ_PATHS = Set.of(
            "/api/v1/me", "/api/v1/me/restrictions", "/api/v1/auth/policy",
            "/api/v1/appeals/mine", "/api/v1/complaints/mine");
    private static final Set<String> WRITE_PATHS = Set.of(
            "/api/v1/auth/logout", "/api/v1/login", "/api/v1/auth/login",
            "/api/v1/appeals", "/api/v1/evidence", "/api/v1/recovery",
            "/api/v1/recovery/reset");
    private final AuthService auth;
    private final GovernanceService governance;
    private final ApiSupport support;

    public RestrictedAccountFilter(AuthService auth, GovernanceService governance, ApiSupport support) {
        this.auth = auth;
        this.governance = governance;
        this.support = support;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        Long userId = auth.userId(request.getHeader("Authorization"));
        if (userId == null || !governance.isBanned(userId) || permitted(request)) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json");
        response.getWriter().write(support.toJson(support.error("ACCOUNT_RESTRICTED",
                "账号受限，请查看本人决定、申诉或恢复入口", null)));
    }

    private boolean permitted(HttpServletRequest request) {
        String path = request.getServletPath();
        if ("GET".equals(request.getMethod())) {
            return READ_PATHS.contains(path)
                    || path.matches("/api/v1/(appeals|complaints|evidence|recovery)/[0-9]+");
        }
        return "POST".equals(request.getMethod()) && WRITE_PATHS.contains(path);
    }
}
