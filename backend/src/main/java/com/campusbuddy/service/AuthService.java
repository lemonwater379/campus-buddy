package com.campusbuddy.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 密码散列（PBKDF2，禁止明文）+ 内存会话令牌。演示用，不替代生产会话方案。
 *  SRS §7.1：密码 8–20 位且含字母与数字；同一账号连续失败 5 次锁定 15 分钟；
 *  会话空闲 30 分钟过期。三项均可配置。 */
@Service
public class AuthService {
    private final JdbcTemplate jdbc;
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, Fail> fails = new ConcurrentHashMap<>();
    private final int maxFail;
    private final long lockMillis;
    private final long idleMillis;

    private static final class Session {
        final long userId;
        volatile long lastSeen;
        Session(long userId, long now) { this.userId = userId; this.lastSeen = now; }
    }

    private record Fail(int count, long lockedUntil) {}

    public AuthService(JdbcTemplate jdbc,
                       @Value("${app.login-max-fail:5}") int maxFail,
                       @Value("${app.login-lock-minutes:15}") int lockMinutes,
                       @Value("${app.session-idle-minutes:30}") int idleMinutes) {
        this.jdbc = jdbc;
        this.maxFail = maxFail;
        this.lockMillis = lockMinutes * 60_000L;
        this.idleMillis = idleMinutes * 60_000L;
    }

    /** 注册与改密码共用的密码规则（SRS §7.1、SDD：8–20 位，同时含字母与数字）。 */
    public static void checkPassword(String password) {
        if (password == null || password.length() < 8 || password.length() > 20
                || password.chars().noneMatch(Character::isLetter)
                || password.chars().noneMatch(Character::isDigit))
            throw new IllegalStateException("密码须为 8–20 位，且同时含字母与数字");
    }

    public static String hash(String password) {
        try {
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            byte[] dk = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(new PBEKeySpec(password.toCharArray(), salt, 100000, 256)).getEncoded();
            return HexFormat.of().formatHex(salt) + ":" + HexFormat.of().formatHex(dk);
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    public static boolean verify(String password, String stored) {
        try {
            String[] parts = stored.split(":");
            byte[] salt = HexFormat.of().parseHex(parts[0]);
            byte[] dk = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(new PBEKeySpec(password.toCharArray(), salt, 100000, 256)).getEncoded();
            // 恒定时间比较，避免用 String.equals 因提前返回泄露前缀信息。
            return java.security.MessageDigest.isEqual(dk, HexFormat.of().parseHex(parts[1]));
        } catch (Exception e) { return false; }
    }

    /** 登录：账号不存在、已停用、锁定中或密码错误都返回 null，由调用方给统一失败提示。 */
    public String login(String account, String password) {
        if (account == null || password == null) return null;
        var rows = jdbc.queryForList(
                "SELECT id, password_hash, status FROM app_user WHERE account = ?", account);
        if (rows.isEmpty()) return null;
        long now = System.currentTimeMillis();
        Fail f = fails.get(account);
        if (f != null && f.lockedUntil() > now) return null;
        var row = rows.get(0);
        if (!"ACTIVE".equals(row.get("status"))) return null;
        if (!verify(password, (String) row.get("password_hash"))) {
            // 锁定期已过则从 0 重新计数
            int count = (f == null || f.lockedUntil() > 0 ? 0 : f.count()) + 1;
            fails.put(account, count >= maxFail ? new Fail(0, now + lockMillis) : new Fail(count, 0));
            return null;
        }
        fails.remove(account);
        String token = UUID.randomUUID().toString();
        sessions.put(token, new Session(((Number) row.get("id")).longValue(), now));
        return token;
    }

    /** 取会话用户；空闲超时的会话即刻作废，有效会话刷新最近活动时间。 */
    public Long userId(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) return null;
        String token = authHeader.substring(7);
        Session s = sessions.get(token);
        if (s == null) return null;
        long now = System.currentTimeMillis();
        if (now - s.lastSeen > idleMillis) { sessions.remove(token); return null; }
        s.lastSeen = now;
        return s.userId;
    }

    public Map<String, Object> me(Long userId) {
        return jdbc.queryForMap(
                "SELECT id, account, nickname, role, status FROM app_user WHERE id = ?", userId);
    }

    /** 改密码：校验原密码与新密码规则后更新散列，并撤销该用户全部旧会话（含当前会话）。 */
    public void changePassword(long userId, String oldPassword, String newPassword) {
        if (oldPassword == null || newPassword == null)
            throw new IllegalStateException("请填写原密码与新密码");
        var rows = jdbc.queryForList("SELECT password_hash FROM app_user WHERE id=?", userId);
        if (rows.isEmpty()) throw new IllegalStateException("账号不存在");
        if (!verify(oldPassword, (String) rows.get(0).get("password_hash")))
            throw new IllegalStateException("原密码不正确");
        checkPassword(newPassword);
        jdbc.update("UPDATE app_user SET password_hash=? WHERE id=?", hash(newPassword), userId);
        revokeSessionsForUser(userId);
    }

    /** 撤销某用户全部内存会话 token。 */
    public void revokeSessionsForUser(long userId) {
        sessions.entrySet().removeIf(e -> e.getValue().userId == userId);
    }

    /** 演示重置后必须清空，否则序列重启会让旧 token 指向新注册的同 id 用户。 */
    public void clearSessions() {
        sessions.clear();
        fails.clear();
    }
}
