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
    // 受限会话只读白名单：本人状态/决定/申诉/投诉与历史作用域列表。
    // /api/v1/my 与 /api/v1/my/organized 仅 type=HISTORY 时放行（见 permitted），
    // 原样及非历史作用域一律 403（2026-12-12 用户裁定选 (a)：保留历史入口、
    // 收紧白名单至仅历史作用域，关闭非历史视图露出）。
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
                "账号受限，请查看本人历史、决定、申诉或恢复入口", null)));
    }

    private boolean permitted(HttpServletRequest request) {
        String path = request.getServletPath();
        if ("GET".equals(request.getMethod())) {
            return READ_PATHS.contains(path)
                    || path.matches("/api/v1/(appeals|complaints|evidence|recovery)/[0-9]+")
                    || historyScoped(request, path);
        }
        return "POST".equals(request.getMethod()) && WRITE_PATHS.contains(path);
    }

    private boolean historyScoped(HttpServletRequest request, String path) {
        if (!"/api/v1/my".equals(path) && !"/api/v1/my/organized".equals(path)) {
            return false;
        }
        // 直接解析查询串判定作用域，不依赖容器参数合并语义。
        String query = request.getQueryString();
        if (query == null) {
            return false;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && "type".equals(pair.substring(0, eq))) {
                String value = java.net.URLDecoder.decode(
                        pair.substring(eq + 1), StandardCharsets.UTF_8);
                return "HISTORY".equalsIgnoreCase(value.trim());
            }
        }
        return false;
    }
}
