package com.campusbuddy.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
@EnabledIfEnvironmentVariable(named = "ACTIVITY_RECOVERY_ENABLED", matches = "true")
class ActivityRecoveryIntegrationTest {
    @Autowired TestRestTemplate http;
    @Autowired JdbcTemplate jdbc;
    @Autowired BuddyService buddy;
    @Autowired ObjectMapper mapper;
    @Autowired CreditService credit;

    @DynamicPropertySource
    static void isolatedMysqlOnly(DynamicPropertyRegistry properties) throws Exception {
        assertEquals("instabox-test-machine", Files.readString(Path.of("/etc/hostname")).strip());
        String url = System.getenv("DB_URL");
        assertNotNull(url);
        assertTrue(url.startsWith("jdbc:mysql://127.0.0.1:3306/campus_buddy_b_activity_20261209?"));
        try (var connection = java.sql.DriverManager.getConnection(url, System.getenv("DB_USER"), System.getenv("DB_PASSWORD"))) {
            assertEquals("campus_buddy_b_activity_20261209", connection.getCatalog());
            assertTrue(connection.getMetaData().getDatabaseProductVersion().startsWith("8.4."));
        }
        properties.add("server.port", () -> 18181);
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> System.getenv("DB_USER"));
        properties.add("spring.datasource.password", () -> System.getenv("DB_PASSWORD"));
        properties.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        properties.add("spring.sql.init.schema-locations", () -> "classpath:schema-mysql.sql");
    }

    record User(long id, String token) {}
    record Reply(int status, Map<String, Object> envelope) {
        @SuppressWarnings("unchecked") Map<String, Object> data() {
            return (Map<String, Object>) envelope.get("data");
        }
    }

    @Test
    void removalExposesOnlyOwnersAppealAndPromotesDaytimeQueue() throws Exception {
        assertTrue(buddy.isDaytime(LocalDateTime.now()), "Run this branch during default daytime window");
        User organizer = user(), removed = user(), first = user(), second = user();
        long activity = activity(organizer, "removal", 1, LocalDateTime.now().plusDays(2));
        assertEquals("FORMAL", signup(activity, removed, Map.of()).data().get("my_status"));
        assertEquals("WAITING", signup(activity, first, Map.of()).data().get("my_status"));
        assertEquals("WAITING", signup(activity, second, Map.of()).data().get("my_status"));
        int creditBefore = credit.currentScore(removed.id());
        int entriesBefore = count("SELECT COUNT(*) FROM credit_entry WHERE user_id=?", removed.id());
        Reply removal = call("remove-daytime", HttpMethod.POST, "/api/v1/activities/"+activity+"/members/"+removed.id()+"/remove", organizer, Map.of("reason", "测试移出：本人报名与活动参与条件不符"));
        assertEquals(200, removal.status(), removal.envelope().toString());
        assertEquals("WITHDRAWN", status(activity, removed));
        assertEquals("INVITED", status(activity, first));
        assertEquals("WAITING", status(activity, second));
        assertEquals(1, count("SELECT COUNT(*) FROM participation_events WHERE activity_id=? AND user_id=? AND event_type='MEMBER_REMOVED'", activity, removed.id()));
        assertEquals(creditBefore, credit.currentScore(removed.id()));
        assertEquals(entriesBefore, count("SELECT COUNT(*) FROM credit_entry WHERE user_id=?", removed.id()));
        var invitation = jdbc.queryForMap("SELECT i.* FROM invitation i JOIN participation p ON p.id=i.participation_id WHERE p.activity_id=? AND p.user_id=?", activity, first.id());
        assertEquals("PENDING", invitation.get("status"));
        assertEquals(120, java.time.Duration.between(time(invitation.get("issued_at")),time(invitation.get("expires_at"))).getSeconds());
        assertEquals(400, signup(activity, removed, Map.of()).status());
        long originalDecision = jdbc.queryForObject("SELECT id FROM governance_decision WHERE activity_id=? AND subject_user_id=? AND decision_type='REMOVAL'", Long.class, activity, removed.id());
        waitPublishedDecision(removed.id(), originalDecision);
        Map<String, Object> mine = detail(activity, removed).data();
        assertInstanceOf(Map.class, mine.get("my_removal"), "Removed owner must discover the original decision");
        Map<?, ?> entry = (Map<?, ?>) mine.get("my_removal");
        assertEquals(true, entry.get("restricted"));
        assertEquals(true, entry.get("can_appeal"));
        long decision = Long.parseLong(entry.get("decision_id").toString());
        assertFalse(detail(activity, null).data().containsKey("my_removal"));
        assertFalse(detail(activity, second).data().containsKey("my_removal"));
        assertFalse(detail(activity, organizer).data().containsKey("my_removal"));
        Reply appeal = call("appeal-removal", HttpMethod.POST, "/api/v1/appeals", removed, Map.of("decision_id",decision,"reason","本人认为移出事实有误，请独立复核原决定"));
        assertEquals(200, appeal.status(), appeal.envelope().toString());
        Map<?, ?> after = (Map<?, ?>) detail(activity, removed).data().get("my_removal");
        assertEquals("PENDING", after.get("appeal_status"));
        assertNotNull(after.get("appeal_id"));
        assertEquals(false, after.get("can_appeal"));
        Reply denied = call("other-user-cannot-appeal", HttpMethod.POST, "/api/v1/appeals", second, Map.of("decision_id",decision,"reason","不得申诉其他人的决定"));
        assertEquals(400, denied.status());
        waitPublishedDecision(removed.id(), decision);
        Map<?, ?> published = (Map<?, ?>) detail(activity, removed).data().get("my_removal");
        assertNotNull(published.get("available_at"));
        assertNotNull(published.get("appeal_until"));
    }

    @Test
    void runningAndExactStartCannotRemoveOrWriteSideEffects() throws Exception {
        User organizer=user(), member=user();
        long activity=activity(organizer,"started-removal",2,LocalDateTime.now().plusDays(2));
        signup(activity,member,Map.of());
        jdbc.update("UPDATE activity SET status='RUNNING',deadline=?,start_time=?,end_time=? WHERE id=?", Timestamp.valueOf(LocalDateTime.now().minusHours(2)),Timestamp.valueOf(LocalDateTime.now().minusHours(1)),Timestamp.valueOf(LocalDateTime.now().plusHours(1)),activity);
        List<Map<String,Object>> before=snapshot(activity);
        Reply result=call("remove-running-rejected",HttpMethod.POST,"/api/v1/activities/"+activity+"/members/"+member.id()+"/remove",organizer,Map.of("reason","开始后必须拒绝移出且不得产生部分更新"));
        assertEquals(400,result.status(),result.envelope().toString());
        assertEquals(before,snapshot(activity));
        jdbc.update("UPDATE activity SET status='READY',start_time=? WHERE id=?",Timestamp.valueOf(LocalDateTime.now().withNano(0)),activity);
        assertEquals(400,call("remove-start-boundary-rejected",HttpMethod.POST,"/api/v1/activities/"+activity+"/members/"+member.id()+"/remove",organizer,Map.of("reason","调度滞后时仍按开始时间门禁拒绝" )).status());
        assertEquals("FORMAL",status(activity,member));
    }

    @Test
    void endedCloseoutIsIdempotentAndPreservesFormalAndTerminalInvitations() throws Exception {
        User organizer=user(), member=user(), invited=user(), waiting=user();
        long activity=activity(organizer,"ended-closeout",1,LocalDateTime.now().plusDays(2));
        signup(activity,member,Map.of()); signup(activity,invited,Map.of()); signup(activity,waiting,Map.of());
        long participation=jdbc.queryForObject("SELECT id FROM participation WHERE activity_id=? AND user_id=?",Long.class,activity,invited.id());
        jdbc.update("UPDATE participation SET status='INVITED' WHERE id=?",participation);
        jdbc.update("INSERT INTO invitation(participation_id,status,issued_at,expires_at,event_key) VALUES (?,'PENDING',?,?,?)",participation,Timestamp.valueOf(LocalDateTime.now().minusMinutes(1)),Timestamp.valueOf(LocalDateTime.now().plusMinutes(1)),"recovery-"+UUID.randomUUID());
        jdbc.update("UPDATE activity SET status='ENDED',deadline=?,start_time=?,end_time=? WHERE id=?",Timestamp.valueOf(LocalDateTime.now().minusHours(3)),Timestamp.valueOf(LocalDateTime.now().minusHours(2)),Timestamp.valueOf(LocalDateTime.now().minusHours(1)),activity);
        int notifications=count("SELECT COUNT(*) FROM notification WHERE activity_id=?",activity);
        Map<String,Object> first=buddy.closeOutActivity(activity,LocalDateTime.now());
        assertEquals(1,number(first,"waitingClosed")); assertEquals(1,number(first,"invitedClosed"));
        assertEquals("FORMAL",status(activity,member));
        assertEquals("EXPIRED",status(activity,invited)); assertEquals("EXPIRED",status(activity,waiting));
        assertEquals("INVALID",jdbc.queryForObject("SELECT status FROM invitation WHERE participation_id=?",String.class,participation));
        int events=count("SELECT COUNT(*) FROM participation_events WHERE activity_id=?",activity);
        assertEquals(Map.of("waitingClosed",0,"invitedClosed",0),buddy.closeOutActivity(activity,LocalDateTime.now()));
        assertEquals(events,count("SELECT COUNT(*) FROM participation_events WHERE activity_id=?",activity));
        assertEquals(notifications,count("SELECT COUNT(*) FROM notification WHERE activity_id=?",activity));
        jdbc.update("UPDATE activity SET status='CANCELLED' WHERE id=?",activity);
        jdbc.update("UPDATE participation SET status='WAITING' WHERE activity_id=? AND user_id=?",activity,waiting.id());
        assertEquals(Map.of("waitingClosed",0,"invitedClosed",0),buddy.closeOutActivity(activity,LocalDateTime.now()));
        assertEquals("WAITING",status(activity,waiting));
    }

    @Test
    void strictSignupConflictTokenRejectsBooleanForgeryAndChangedSnapshots() throws Exception {
        User organizer=user(), member=user(), other=user();
        LocalDateTime start=LocalDateTime.now().plusDays(3).withNano(0);
        long first=activity(organizer,"token-original",4,start);
        long target=activity(organizer,"token-target",4,start);
        assertEquals(200,signup(first,member,Map.of()).status());
        Reply initial=signup(target,member,Map.of());
        assertEquals(409,initial.status());
        assertEquals(true,initial.data().get("confirm_required"));
        String token=(String)initial.data().get("conflictToken");
        assertNotNull(token);
        assertEquals(409,signup(target,member,Map.of("confirmConflict",true)).status());
        assertEquals(409,signup(target,member,Map.of("confirmConflict",true,"conflictToken",token+"x")).status());
        assertEquals(0,count("SELECT COUNT(*) FROM participation WHERE activity_id=? AND user_id=?",target,member.id()));
        jdbc.update("UPDATE activity SET start_time=DATE_ADD(start_time, INTERVAL 1 MINUTE),end_time=DATE_ADD(end_time, INTERVAL 1 MINUTE) WHERE id=?",first);
        Reply stale=signup(target,member,Map.of("confirmConflict",true,"conflictToken",token));
        assertEquals(409,stale.status()); assertNotEquals(token,stale.data().get("conflictToken"));
        String fresh=stale.data().get("conflictToken").toString();
        jdbc.update("UPDATE activity SET title=CONCAT(title,' changed') WHERE id=?",target);
        Reply targetChanged=signup(target,member,Map.of("confirmConflict",true,"conflictToken",fresh));
        assertEquals(409,targetChanged.status());
        assertEquals(200,signup(first,other,Map.of()).status());
        assertEquals(409,signup(target,other,Map.of("confirmConflict",true,"conflictToken",targetChanged.data().get("conflictToken"))).status());
        Reply confirmed=signup(target,member,Map.of("confirmConflict",true,"conflictToken",targetChanged.data().get("conflictToken")));
        assertEquals(200,confirmed.status(),confirmed.envelope().toString());
        assertEquals("FORMAL",confirmed.data().get("my_status"));
        long adjacent=activity(organizer,"adjacent",4,start.plusHours(2).plusMinutes(1));
        assertEquals(200,signup(adjacent,member,Map.of()).status());
    }

    @Test
    void concurrentSignupAndSignupAcceptSerializeByUser() throws Exception {
        User organizer=user(), signupUser=user(), mixedUser=user(), filler=user();
        LocalDateTime start=LocalDateTime.now().plusDays(4);
        long first=activity(organizer,"parallel-A",3,start),second=activity(organizer,"parallel-B",3,start);
        List<Reply> signupReplies=parallel(()->signup(first,signupUser,Map.of()),()->signup(second,signupUser,Map.of()));
        assertEquals(List.of(200,409),signupReplies.stream().map(Reply::status).sorted().toList());
        assertEquals(1,count("SELECT COUNT(*) FROM participation WHERE user_id=? AND activity_id IN (?,?) AND status='FORMAL'",signupUser.id(),first,second));
        long direct=activity(organizer,"parallel-direct",2,start),inviteActivity=activity(organizer,"parallel-invite",1,start);
        signup(inviteActivity,filler,Map.of()); signup(inviteActivity,mixedUser,Map.of());
        call("free-invite-seat",HttpMethod.POST,"/api/v1/activities/"+inviteActivity+"/members/"+filler.id()+"/remove",organizer,Map.of("reason","并发邀请测试释放一个正式名额"));
        long invitation=jdbc.queryForObject("SELECT i.id FROM invitation i JOIN participation p ON p.id=i.participation_id WHERE p.activity_id=? AND p.user_id=? AND i.status='PENDING'",Long.class,inviteActivity,mixedUser.id());
        List<Reply> mixed=parallel(()->signup(direct,mixedUser,Map.of()),()->call("parallel-accept",HttpMethod.POST,"/api/v1/invitations/"+invitation+"/accept",mixedUser,Map.of()));
        assertEquals(List.of(200,409),mixed.stream().map(Reply::status).sorted().toList());
        assertEquals(1,count("SELECT COUNT(*) FROM participation WHERE user_id=? AND activity_id IN (?,?) AND status='FORMAL'",mixedUser.id(),direct,inviteActivity));
    }

    @Test
    void invitationAcceptUsesSameStrictTokenProtocol() throws Exception {
        User organizer=user(), member=user(), filler=user();
        LocalDateTime start=LocalDateTime.now().plusDays(5);
        long existing=activity(organizer,"accept-conflict",3,start),target=activity(organizer,"accept-target",1,start);
        signup(existing,member,Map.of()); signup(target,filler,Map.of()); signup(target,member,Map.of());
        call("prepare-accept-invitation",HttpMethod.POST,"/api/v1/activities/"+target+"/members/"+filler.id()+"/remove",organizer,Map.of("reason","释放名额以验证冲突邀请确认协议"));
        long invitation=jdbc.queryForObject("SELECT i.id FROM invitation i JOIN participation p ON p.id=i.participation_id WHERE p.activity_id=? AND p.user_id=? AND i.status='PENDING'",Long.class,target,member.id());
        String path="/api/v1/invitations/"+invitation+"/accept";
        Reply conflict=call("accept-first-conflict",HttpMethod.POST,path,member,Map.of());
        assertEquals(409,conflict.status()); assertEquals(true,conflict.data().get("confirm_required"));
        assertEquals(409,call("accept-bool-rejected",HttpMethod.POST,path,member,Map.of("confirmConflict",true)).status());
        String token=conflict.data().get("conflictToken").toString();
        jdbc.update("UPDATE activity SET end_time=DATE_ADD(end_time,INTERVAL 1 MINUTE) WHERE id=?",existing);
        Reply stale=call("accept-stale-token",HttpMethod.POST,path,member,Map.of("confirmConflict",true,"conflictToken",token));
        assertEquals(409,stale.status());
        assertEquals("PENDING",jdbc.queryForObject("SELECT status FROM invitation WHERE id=?",String.class,invitation));
        Reply accepted=call("accept-current-token",HttpMethod.POST,path,member,Map.of("confirmConflict",true,"conflictToken",stale.data().get("conflictToken")));
        assertEquals(200,accepted.status(),accepted.envelope().toString());
        assertEquals("FORMAL",status(target,member));
    }

    @Test
    void hallUsesGlobalTimeAndIdOrderAcrossPagesAndStates() throws Exception {
        User organizer=user();
        String marker="hall-"+UUID.randomUUID().toString().substring(0,8);
        LocalDateTime start=LocalDateTime.now().plusDays(8).withNano(0);
        List<Long> expected=new ArrayList<>();
        for(int index=0;index<13;index++) expected.add(activity(organizer,marker+"_"+index,2,start.plusHours(index/2)));
        jdbc.update("UPDATE activity SET status='ENDED' WHERE id=?",expected.get(0));
        long cancelled=activity(organizer,marker+"_cancelled",2,start.minusHours(1));
        jdbc.update("UPDATE activity SET status='CANCELLED' WHERE id=?",cancelled);
        Reply first=call("hall-page1",HttpMethod.GET,"/api/v1/activities?q="+marker+"&pageSize=10",null,null);
        Reply second=call("hall-page2",HttpMethod.GET,"/api/v1/activities?q="+marker+"&pageSize=10&page=2",null,null);
        List<Long> actual=new ArrayList<>();
        for(Reply page:List.of(first,second)) for(Object item:(List<?>)page.data().get("items")) actual.add(Long.parseLong(((Map<?,?>)item).get("id").toString()));
        assertEquals(expected,actual);
        assertEquals(13,number(first.data(),"total"));
    }

    private User user() throws Exception {
        String account="br_"+UUID.randomUUID().toString().replace("-","").substring(0,14);
        String password="TestActivity2026!";
        Reply created=call("register-"+account,HttpMethod.POST,"/api/v1/register",null,Map.of("account",account,"password",password,"nickname",account));
        assertEquals(200,created.status(),created.envelope().toString());
        Reply login=call("login-"+account,HttpMethod.POST,"/api/v1/login",null,Map.of("account",account,"password",password));
        assertEquals(200,login.status(),login.envelope().toString());
        return new User(jdbc.queryForObject("SELECT id FROM app_user WHERE account=?",Long.class,account),login.data().get("token").toString());
    }

    private long activity(User organizer,String label,int capacity,LocalDateTime start) throws Exception {
        Reply created=call("create-"+label,HttpMethod.POST,"/api/v1/activities",organizer,Map.of("title","[B recovery] "+label,"category","学习组","description","隔离恢复测试","conditions","","location","江安校区恢复测试场地","capacity",capacity,"deadline",start.minusHours(1).toString(),"start_time",start.toString(),"end_time",start.plusHours(2).toString()));
        assertEquals(200,created.status(),created.envelope().toString());
        return number(created.data(),"id");
    }

    private Reply signup(long activity,User user,Map<String,Object> body) throws Exception {
        return call("signup-"+activity,HttpMethod.POST,"/api/v1/activities/"+activity+"/signup",user,body);
    }
    private Reply detail(long activity,User user) throws Exception {return call("detail-"+activity,HttpMethod.GET,"/api/v1/activities/"+activity,user,null);}
    private String status(long activity,User user) {return jdbc.queryForObject("SELECT status FROM participation WHERE activity_id=? AND user_id=?",String.class,activity,user.id());}
    private int count(String sql,Object...args) {return jdbc.queryForObject(sql,Integer.class,args);}
    private static long number(Map<?,?> values,String key) {return Long.parseLong(values.get(key).toString());}
    private static LocalDateTime time(Object value) {return value instanceof Timestamp stamp?stamp.toLocalDateTime():(LocalDateTime)value;}

    private List<Map<String,Object>> snapshot(long activity) {
        List<Map<String,Object>> result=new ArrayList<>();
        for(String table:List.of("participation","participation_events"))
            result.addAll(jdbc.queryForList("SELECT * FROM "+table+" WHERE activity_id=? ORDER BY id",activity));
        result.addAll(jdbc.queryForList("SELECT id,reason,result,decided_at FROM governance_decision WHERE activity_id=? ORDER BY id",activity));
        result.addAll(jdbc.queryForList("SELECT ga.* FROM governance_action ga JOIN governance_decision gd ON gd.id=ga.decision_id WHERE gd.activity_id=? ORDER BY ga.id",activity));
        result.addAll(jdbc.queryForList("SELECT id,user_id,event_key,content,decision_id FROM notification WHERE activity_id=? ORDER BY id",activity));
        return result;
    }

    private void waitPublishedDecision(long user,long decision) throws Exception {
        long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(System.nanoTime()<limit) {
            if(count("SELECT COUNT(*) FROM notification WHERE user_id=? AND decision_id=? AND status='PUBLISHED'",user,decision)>0)return;
            Thread.sleep(100);
        }
        fail("Removal decision notification must publish within five seconds");
    }

    private List<Reply> parallel(Callable<Reply> first,Callable<Reply> second) throws Exception {
        var pool=Executors.newFixedThreadPool(2);
        CountDownLatch ready=new CountDownLatch(2),start=new CountDownLatch(1);
        try {
            List<java.util.concurrent.Future<Reply>> futures=new ArrayList<>();
            for(Callable<Reply> action:List.of(first,second))futures.add(pool.submit(()->{ready.countDown();assertTrue(start.await(10,TimeUnit.SECONDS));return action.call();}));
            assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();
            return List.of(futures.get(0).get(30,TimeUnit.SECONDS),futures.get(1).get(30,TimeUnit.SECONDS));
        } finally {pool.shutdownNow();}
    }

    private Reply call(String label,HttpMethod method,String path,User user,Map<String,Object> body) throws Exception {
        HttpHeaders headers=new HttpHeaders();
        if(user!=null)headers.setBearerAuth(user.token());
        if(method!=HttpMethod.GET)headers.add("Idempotency-Key","b-recovery-"+UUID.randomUUID());
        var response=http.exchange(path,method,new HttpEntity<>(body,headers),String.class);
        Map<String,Object> envelope=mapper.readValue(response.getBody(),new TypeReference<>(){});
        Map<String,Object> safe=new LinkedHashMap<>(envelope);
        if(safe.get("data") instanceof Map<?,?> data&&data.containsKey("token"))safe.put("data",Map.of("token","[REDACTED]"));
        String directory=System.getenv("ACTIVITY_RECOVERY_EVIDENCE");
        if(directory!=null) {
            Path target=Path.of(directory,"http-"+System.getProperty("activity.recovery.phase","run")+".jsonl");
            synchronized(ActivityRecoveryIntegrationTest.class){Files.writeString(target,mapper.writeValueAsString(Map.of("label",label,"method",method.name(),"path",path,"status",response.getStatusCode().value(),"response",safe))+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
        }
        return new Reply(response.getStatusCode().value(),envelope);
    }
}
