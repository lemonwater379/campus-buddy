package com.campusbuddy.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "ACTIVITY_BOUNDARY_ENABLED", matches = "true")
class ActivityRecoveryHttpBoundaryTest {
    private static final String BASE = "http://127.0.0.1:18181";
    private static final TestRestTemplate http = new TestRestTemplate();
    private static final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private static JdbcTemplate jdbc;

    record Actor(long id, String token) {}
    record Reply(int status, Map<String, Object> envelope) {
        @SuppressWarnings("unchecked") Map<String, Object> data() {
            return (Map<String, Object>) envelope.get("data");
        }
    }

    @BeforeAll
    static void isolatedMysqlOnly() throws Exception {
        assertEquals("instabox-test-machine", Files.readString(Path.of("/etc/hostname")).strip());
        String url = System.getenv("DB_URL");
        assertNotNull(url);
        assertTrue(url.startsWith("jdbc:mysql://127.0.0.1:3306/campus_buddy_b_activity_20261209?"));
        var source = new DriverManagerDataSource(url, System.getenv("DB_USER"), System.getenv("DB_PASSWORD"));
        try (var connection = source.getConnection()) {
            assertEquals("campus_buddy_b_activity_20261209", connection.getCatalog());
            assertTrue(connection.getMetaData().getDatabaseProductVersion().startsWith("8.4."));
        }
        jdbc = new JdbcTemplate(source);
        assertEquals(120, ((Number) http.getForObject(BASE + "/api/health", Map.class)
                .get("invite_ttl_seconds")).intValue());
        assertTrue(now().getHour() >= 8 && now().getHour() < 22);
    }

    @Test
    void hallFiltersExcludeCancelledAndDelistedAndTreatUnderscoresLiterally() throws Exception {
        Actor organizer = user();
        String marker = "hb" + UUID.randomUUID().toString().substring(0, 8);
        LocalDateTime start = now().plusDays(9).withNano(0);
        List<Long> expected = new ArrayList<>(), study = new ArrayList<>();
        for (int index = 0; index < 13; index++) {
            long activity = activity(organizer, marker + "_" + index, 2, start.plusHours(index / 2));
            expected.add(activity);
            if (index % 2 == 0) study.add(activity);
            else jdbc.update("UPDATE activity SET category='桌游' WHERE id=?", activity);
        }
        jdbc.update("UPDATE activity SET status='ENDED' WHERE id=?", expected.get(0));
        long cancelled = activity(organizer, marker + "_cancel", 2, start.minusHours(2));
        jdbc.update("UPDATE activity SET status='CANCELLED' WHERE id=?", cancelled);
        long delisted = activity(organizer, marker + "_delist", 2, start.minusHours(1));
        jdbc.update("INSERT INTO activity_delist(activity_id,delisted,reason,updated_by) VALUES (?,1,?,?)",
                delisted, "本线独占下架筛选夹具", organizer.id());
        activity(organizer, marker + "Xwildcard", 2, start.minusHours(3));
        Reply first = get("/api/v1/activities?q=" + marker + "_&pageSize=10", null);
        Reply second = get("/api/v1/activities?q=" + marker + "_&pageSize=10&page=2", null);
        List<Long> actual = new ArrayList<>(ids(first));
        actual.addAll(ids(second));
        assertEquals(expected, actual);
        assertEquals(13, number(first.data(), "total"));
        Reply filtered = get("/api/v1/activities?q=%20" + marker + "_%20&category=学习组&pageSize=50", null);
        assertEquals(study, ids(filtered));
        assertEquals(0, number(get("/api/v1/activities?q=" + marker + "missing", null).data(), "total"));
        assertEquals(400, get("/api/v1/activities?category=非法类别", null).status());
        assertEquals(50, number(get("/api/v1/activities?q=" + marker + "_&pageSize=51", null).data(), "pageSize"));
    }

    @Test
    void conflictTokensRejectOtherTargetsAndSameSecondParticipationOrVersionChanges() throws Exception {
        Actor organizer = user(), member = user();
        LocalDateTime start = now().plusDays(10).withNano(0);
        long existing = activity(organizer, "binding-existing", 3, start);
        long target = activity(organizer, "binding-target", 3, start);
        long other = activity(organizer, "binding-other", 3, start);
        assertEquals(200, signup(existing, member, Map.of()).status());
        Reply conflict = signup(target, member, Map.of());
        assertEquals(409, conflict.status());
        String token = conflict.data().get("conflictToken").toString();
        assertEquals(409, signup(other, member, confirmed(token)).status());
        assertEquals(409, signup(target, member, Map.of("conflictToken", token)).status());
        jdbc.update("INSERT INTO participation_events(participation_id,activity_id,user_id,event_type,from_status,to_status,detail) " +
                        "SELECT id,activity_id,user_id,'SIGNUP_FORMAL','FORMAL','FORMAL',? FROM participation WHERE activity_id=? AND user_id=?",
                "本线参与历史版本变化夹具，不改秒级 updated_at", existing, member.id());
        Reply participationChanged = signup(target, member, confirmed(token));
        assertEquals(409, participationChanged.status());
        String next = participationChanged.data().get("conflictToken").toString();
        assertNotEquals(token, next);
        jdbc.update("INSERT INTO activity_change_log(activity_id,actor_id,change_type,field,old_value,new_value,reason) " +
                "VALUES (?,?,'UPDATE','title','same','same',?)", target, organizer.id(), "本线同秒版本夹具");
        Reply versionChanged = signup(target, member, confirmed(next));
        assertEquals(409, versionChanged.status());
        assertNotEquals(next, versionChanged.data().get("conflictToken"));
        assertEquals(200, signup(target, member, confirmed(versionChanged.data().get("conflictToken").toString())).status());
        recordSql("token-participations", "SELECT * FROM participation WHERE user_id=? ORDER BY id", member.id());
    }

    @Test
    void invitationTokenRejectsSignupOperationAndSameLengthForgery() throws Exception {
        Actor organizer = user(), member = user(), filler = user();
        LocalDateTime start = now().plusDays(11).withNano(0);
        long existing = activity(organizer, "operation-existing", 3, start);
        long direct = activity(organizer, "operation-direct", 3, start);
        long target = activity(organizer, "operation-invite", 1, start);
        assertEquals(200, signup(existing, member, Map.of()).status());
        assertEquals(200, signup(target, filler, Map.of()).status());
        assertEquals("WAITING", signup(target, member, Map.of()).data().get("my_status"));
        assertEquals(200, remove(target, organizer, filler).status());
        long invitation = jdbc.queryForObject("SELECT i.id FROM invitation i JOIN participation p ON p.id=i.participation_id " +
                "WHERE p.activity_id=? AND p.user_id=? AND i.status='PENDING'", Long.class, target, member.id());
        Reply signupConflict = signup(direct, member, Map.of());
        assertEquals(409, signupConflict.status());
        String path = "/api/v1/invitations/" + invitation + "/accept";
        assertEquals(409, post(path, member, confirmed(signupConflict.data().get("conflictToken").toString())).status());
        Reply conflict = post(path, member, Map.of());
        assertEquals(409, conflict.status());
        String token = conflict.data().get("conflictToken").toString();
        String forgery = (token.startsWith("A") ? "B" : "A") + token.substring(1);
        assertEquals(409, post(path, member, confirmed(forgery)).status());
        assertEquals("PENDING", jdbc.queryForObject("SELECT status FROM invitation WHERE id=?", String.class, invitation));
        assertEquals(200, post(path, member, confirmed(token)).status());
        assertEquals("ACCEPTED", jdbc.queryForObject("SELECT status FROM invitation WHERE id=?", String.class, invitation));
        recordSql("accepted-invitation", "SELECT * FROM invitation WHERE id=?", invitation);
    }

    @Test
    void daytimeRemovalClampsInvitationToDeadlineAndSupportsWaitingAndInvitedRemoval() throws Exception {
        Actor organizer = user(), formal = user(), first = user(), second = user(), third = user();
        long activity = activity(organizer, "deadline-clamp", 1, now().plusHours(2));
        assertEquals("FORMAL", signup(activity, formal, Map.of()).data().get("my_status"));
        for (Actor waiting : List.of(first, second, third))
            assertEquals("WAITING", signup(activity, waiting, Map.of()).data().get("my_status"));
        LocalDateTime deadline = now().plusSeconds(75).withNano(0);
        jdbc.update("UPDATE activity SET deadline=? WHERE id=?", Timestamp.valueOf(deadline), activity);
        assertEquals(200, remove(activity, organizer, formal).status());
        var invitation = jdbc.queryForMap("SELECT i.* FROM invitation i JOIN participation p ON p.id=i.participation_id " +
                "WHERE p.activity_id=? AND p.user_id=? AND i.status='PENDING'", activity, first.id());
        LocalDateTime issued = local(invitation.get("issued_at")), expires = local(invitation.get("expires_at"));
        assertEquals(deadline, expires);
        assertTrue(Duration.between(issued, expires).getSeconds() > 0);
        assertTrue(Duration.between(issued, expires).getSeconds() < 120);
        assertEquals(200, remove(activity, organizer, first).status());
        assertEquals("INVALID", jdbc.queryForObject("SELECT status FROM invitation WHERE id=?", String.class, invitation.get("id")));
        assertEquals("INVITED", participantStatus(activity, second));
        assertEquals(200, remove(activity, organizer, third).status());
        assertEquals("WITHDRAWN", participantStatus(activity, third));
        assertEquals("INVITED", participantStatus(activity, second));
        Map<?, ?> removal = (Map<?, ?>) get("/api/v1/activities/" + activity, formal).data().get("my_removal");
        assertEquals(true, removal.get("restricted"));
        jdbc.update("INSERT INTO participation_events(participation_id,activity_id,user_id,event_type,from_status,to_status,detail) " +
                        "SELECT id,activity_id,user_id,'MEMBER_REMOVAL_LIFTED','WITHDRAWN','WITHDRAWN',? " +
                        "FROM participation WHERE activity_id=? AND user_id=?",
                "本线模拟既有复核解除事件", activity, formal.id());
        assertEquals(false, ((Map<?, ?>) get("/api/v1/activities/" + activity, formal).data().get("my_removal")).get("restricted"));
        recordSql("clamped-invitations", "SELECT i.* FROM invitation i JOIN participation p ON p.id=i.participation_id " +
                "WHERE p.activity_id=? ORDER BY i.id", activity);
    }

    @Test
    void endedCloseoutPreservesTerminalInvitationsAndHonorsUnreachedDeadline() throws Exception {
        Actor organizer = user(), formal = user(), invited = user(), waiting = user();
        long activity = activity(organizer, "terminal-closeout", 1, now().plusDays(12));
        assertEquals(200, signup(activity, formal, Map.of()).status());
        assertEquals("WAITING", signup(activity, invited, Map.of()).data().get("my_status"));
        assertEquals("WAITING", signup(activity, waiting, Map.of()).data().get("my_status"));
        var service = new BuddyService(jdbc, 120, 8, 22);
        var transaction = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.executeWithoutResult(scope -> {
            LocalDateTime current = LocalDateTime.now().withNano(0);
            jdbc.queryForMap("SELECT id FROM activity WHERE id=? FOR UPDATE", activity);
            long participation = jdbc.queryForObject("SELECT id FROM participation WHERE activity_id=? AND user_id=?",
                    Long.class, activity, invited.id());
            jdbc.update("UPDATE participation SET status='INVITED' WHERE id=?", participation);
            for (String status : List.of("PENDING", "ACCEPTED", "REJECTED", "EXPIRED", "INVALID"))
                jdbc.update("INSERT INTO invitation(participation_id,status,issued_at,expires_at,event_key) VALUES (?,?,?,?,?)",
                        participation, status, Timestamp.valueOf(current.minusMinutes(1)),
                        Timestamp.valueOf(current.plusMinutes(1)), "boundary-closeout-" + UUID.randomUUID());
            jdbc.update("UPDATE activity SET status='ENDED' WHERE id=?", activity);
            assertEquals(Map.of("waitingClosed", 0, "invitedClosed", 0), service.closeOutActivity(activity, current));
            assertEquals("INVITED", participantStatus(activity, invited));
            var terminalBefore = jdbc.queryForList("SELECT * FROM invitation WHERE participation_id=? AND status<>'PENDING' ORDER BY id", participation);
            jdbc.update("UPDATE activity SET deadline=?,start_time=?,end_time=? WHERE id=?",
                    Timestamp.valueOf(current.minusHours(3)), Timestamp.valueOf(current.minusHours(2)),
                    Timestamp.valueOf(current.minusHours(1)), activity);
            int notifications = jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE activity_id=?", Integer.class, activity);
            assertEquals(Map.of("waitingClosed", 1, "invitedClosed", 1), service.closeOutActivity(activity, current));
            assertEquals("FORMAL", participantStatus(activity, formal));
            assertEquals("EXPIRED", participantStatus(activity, invited));
            assertEquals("EXPIRED", participantStatus(activity, waiting));
            assertEquals(terminalBefore, jdbc.queryForList("SELECT * FROM invitation WHERE participation_id=? AND id IN (" +
                    String.join(",", terminalBefore.stream().map(row -> row.get("id").toString()).toList()) + ") ORDER BY id", participation));
            int events = jdbc.queryForObject("SELECT COUNT(*) FROM participation_events WHERE activity_id=?", Integer.class, activity);
            assertEquals(Map.of("waitingClosed", 0, "invitedClosed", 0), service.closeOutActivity(activity, current));
            assertEquals(events, jdbc.queryForObject("SELECT COUNT(*) FROM participation_events WHERE activity_id=?", Integer.class, activity));
            assertEquals(notifications, jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE activity_id=?", Integer.class, activity));
            jdbc.update("UPDATE activity SET status='CANCELLED' WHERE id=?", activity);
            jdbc.update("UPDATE participation SET status='WAITING' WHERE activity_id=? AND user_id=?", activity, waiting.id());
            assertEquals(Map.of("waitingClosed", 0, "invitedClosed", 0), service.closeOutActivity(activity, current));
            assertEquals("WAITING", participantStatus(activity, waiting));
        });
        recordSql("terminal-invitations-after-closeout", "SELECT i.* FROM invitation i JOIN participation p ON p.id=i.participation_id " +
                "WHERE p.activity_id=? ORDER BY i.id", activity);
    }

    private Actor user() throws Exception {
        String account = "bh_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String password = "Br1" + UUID.randomUUID().toString().substring(0, 8);
        assertEquals(200, post("/api/v1/register", null, Map.of("account", account, "password", password, "nickname", account)).status());
        Reply login = post("/api/v1/login", null, Map.of("account", account, "password", password));
        assertEquals(200, login.status());
        return new Actor(jdbc.queryForObject("SELECT id FROM app_user WHERE account=?", Long.class, account), login.data().get("token").toString());
    }

    private long activity(Actor organizer, String label, int capacity, LocalDateTime start) throws Exception {
        Reply result = post("/api/v1/activities", organizer, Map.of("title", "[B boundary] " + label, "category", "学习组",
                "description", "本线独立 HTTP 边界夹具", "conditions", "", "location", "江安校区测试场地", "capacity", capacity,
                "deadline", start.minusHours(1).toString(), "start_time", start.toString(), "end_time", start.plusHours(2).toString()));
        assertEquals(200, result.status(), result.envelope().toString());
        return number(result.data(), "id");
    }

    private Reply signup(long activity, Actor user, Map<String, Object> body) throws Exception {
        return post("/api/v1/activities/" + activity + "/signup", user, body);
    }

    private Reply remove(long activity, Actor organizer, Actor member) throws Exception {
        return post("/api/v1/activities/" + activity + "/members/" + member.id() + "/remove", organizer,
                Map.of("reason", "本线独立边界验证：活动开始前释放名额"));
    }

    private Map<String, Object> confirmed(String token) { return Map.of("confirmConflict", true, "conflictToken", token); }
    private Reply get(String path, Actor user) throws Exception { return call(HttpMethod.GET, path, user, null); }
    private Reply post(String path, Actor user, Map<String, Object> body) throws Exception { return call(HttpMethod.POST, path, user, body); }
    private static long number(Map<?, ?> values, String key) { return Long.parseLong(values.get(key).toString()); }
    private static LocalDateTime local(Object value) { return value instanceof Timestamp time ? time.toLocalDateTime() : (LocalDateTime) value; }
    private static LocalDateTime now() { return LocalDateTime.parse(http.getForObject(BASE + "/api/health", Map.class).get("server_time").toString()); }
    private String participantStatus(long activity, Actor user) {
        return jdbc.queryForObject("SELECT status FROM participation WHERE activity_id=? AND user_id=?", String.class, activity, user.id());
    }
    private List<Long> ids(Reply reply) {
        assertEquals(200, reply.status(), reply.envelope().toString());
        return ((List<?>) reply.data().get("items")).stream().map(item -> number((Map<?, ?>) item, "id")).toList();
    }

    private Reply call(HttpMethod method, String path, Actor user, Map<String, Object> body) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        if (user != null) headers.setBearerAuth(user.token());
        if (method != HttpMethod.GET) headers.add("Idempotency-Key", "b-boundary-" + UUID.randomUUID());
        URI target = URI.create(URI.create(BASE + path).toASCIIString());
        var response = http.exchange(target, method, new HttpEntity<>(body, headers), String.class);
        Map<String, Object> envelope = json.readValue(response.getBody(), new TypeReference<>() {});
        Map<String, Object> safe = new LinkedHashMap<>(envelope);
        if (safe.get("data") instanceof Map<?, ?> data && data.containsKey("token")) safe.put("data", Map.of("token", "[REDACTED]"));
        Map<String, Object> request = new LinkedHashMap<>(body == null ? Map.of() : body);
        if (request.containsKey("password")) request.put("password", "[REDACTED]");
        record(Map.of("method", method.name(), "path", path, "request", request,
                "status", response.getStatusCode().value(), "response", safe));
        return new Reply(response.getStatusCode().value(), envelope);
    }

    private void recordSql(String label, String sql, Object... args) throws Exception {
        record(Map.of("label", label, "sql", sql, "arguments", args, "rows", jdbc.queryForList(sql, args)));
    }

    private void record(Map<String, Object> evidence) throws Exception {
        Path target = Path.of(System.getenv("ACTIVITY_RECOVERY_EVIDENCE"), "http-boundaries.jsonl");
        Files.writeString(target, json.writeValueAsString(evidence) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
