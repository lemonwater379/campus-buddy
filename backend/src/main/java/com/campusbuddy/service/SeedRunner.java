package com.campusbuddy.service;

import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;

import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.LocalDateTime;

/** 空库时写入演示数据；已有数据时不动。演示账号密码均为 Dazi@2026!。 */
@Component
public class SeedRunner implements CommandLineRunner {
    private final JdbcTemplate jdbc;

    public SeedRunner(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** 种子排期（任务 11，2026-11-29）：四场分两天、每天两场；从开始时间派生
     *  截止提前 24 小时、时长 2 小时，避免任意启动小时和跨日偏移破坏排期。 */
    private long createActivity(long org, String title, String cat, String description, String conditions,
                                String loc, int cap, LocalDateTime start) {
        // 旧代码用 SELECT MAX(id) 取刚插入的活动，与 ApiController.create 是同一个并发错位问题；
        // 启动时虽单线程，仍改用可移植的列名数组取生成键，避免任何并发插入时串位。
        // 必须用 new String[]{"id"} 而不是 Statement.RETURN_GENERATED_KEYS：
        // PostgreSQL 驱动后者会把整行都当作生成键返回，getKey() 会因多键报错。
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO activity(organizer_id, title, category, description, conditions, location, capacity, deadline, start_time, end_time) " +
                    "VALUES (?,?,?,?,?,?,?,?,?,?)",
                    new String[]{"id"});
            ps.setLong(1, org);
            ps.setString(2, title);
            ps.setString(3, cat);
            ps.setString(4, description);
            ps.setString(5, conditions);
            ps.setString(6, loc);
            ps.setInt(7, cap);
            ps.setTimestamp(8, Timestamp.valueOf(start.minusHours(24)));
            ps.setTimestamp(9, Timestamp.valueOf(start));
            ps.setTimestamp(10, Timestamp.valueOf(start.plusHours(2)));
            return ps;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    /** 按账号查 id，不再假设 demo01=2、demo02=3……。
     * 旧代码按 demo 序号推算 id（demo01=2、demo02=3……），只有序列从 1 开始时才成立；一旦序列被推进过
     * （例如表被清空但序列未重启），种子参与记录就会指向不存在或错误的用户，
     * 轻则外键失败导致启动失败，重则串到别人身上。 */
    private long userId(String account) {
        return jdbc.queryForObject("SELECT id FROM app_user WHERE account=?", Long.class, account);
    }

    /** 阶段四 CEM-09（2026-11-15）：每次启动确保演示管理员存在。
     *  app_user / administrator 已有行（含 enabled=0）一律不动：撤销过的管理员
     *  不得被重启自动复职。 */
    private void ensureAdmins() {
        ensureAdmin("admin", "管理员");
        ensureAdmin("admin2", "管理员二");
    }

    private void ensureAdmin(String account, String nickname) {
        var rows = jdbc.queryForList("SELECT id FROM app_user WHERE account=?", account);
        long id;
        if (rows.isEmpty()) {
            jdbc.update("INSERT INTO app_user(account, password_hash, nickname) VALUES (?,?,?)",
                    account, AuthService.hash("Dazi@2026!"), nickname);
            // 按账号查回，不用 SELECT MAX(id)（并发/序列推进时会串位）。
            id = userId(account);
        } else {
            id = ((Number) rows.get(0).get("id")).longValue();
        }
        Integer exists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM administrator WHERE user_id=?", Integer.class, id);
        if (exists == null || exists == 0) {
            jdbc.update("INSERT INTO administrator(user_id, enabled, authorized_at, authorization_note) " +
                            "VALUES (?, 1, ?, '种子管理员（演示口径，密码同演示账号）')",
                    id, Timestamp.valueOf(LocalDateTime.now()));
        }
    }

    @Override
    public void run(String... args) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM app_user", Integer.class);
        if (n != null && n > 0) {
            ensureAdmins();
            return;
        }
        String hash = AuthService.hash("Dazi@2026!");
        jdbc.update("INSERT INTO app_user(account, password_hash, nickname) VALUES ('organizer', ?, '组织者小陈')", hash);
        for (int i = 1; i <= 20; i++) {
            jdbc.update("INSERT INTO app_user(account, password_hash, nickname) VALUES (?, ?, ?)",
                    "demo" + String.format("%02d", i), hash, "同学" + i);
        }
        long org = jdbc.queryForObject("SELECT id FROM app_user WHERE account='organizer'", Long.class);
        LocalDateTime now = LocalDateTime.now();
        // 沿用项目已有的 JDBC 产品识别方式：同码保持 A 晚上 / B 白天，均为上海墙钟。
        boolean mysql;
        try (var con = jdbc.getDataSource().getConnection()) {
            mysql = con.getMetaData().getDatabaseProductName().equalsIgnoreCase("MySQL");
        } catch (Exception e) {
            throw new IllegalStateException("无法识别数据库产品", e);
        }
        LocalDateTime firstStart = now.toLocalDate().plusDays(3).atTime(mysql ? 10 : 18, 0);
        // 任务 11（2026-11-08）：种子介绍/条件/地点写具体，不再是「演示活动 / 请准时参加」。
        // 只改文字，不加字段、不改计数结构（硬约束 6）：校区写进地点文本，水平/费用写进条件文本。
        // 校区口径：四处种子地点都在江安校区（digest 以「江安校区图书馆三楼」为例；演示活动无
        // 外部真实校区可核对，四处统一放江安，如用户另有指定再改文字即可）。
        // 任务 22（2026-11-09）：种子标题去星期词——标题随每日 +24h 平移会错位
        // （「周六羽毛球双打」实际周二开始）。只改标题与介绍里的星期词，不加字段、
        // 不改计数结构；介绍/条件/地点仍写具体（任务 11 口径不变）。
        long a = createActivity(org, "羽毛球双打", "羽毛球",
                "羽毛球双打，新手友好，欢迎一个人来；现场分组轮换，保证每人都能打上。",
                "水平不限，免费参加；自带球拍，没有球拍可提前说一声",
                "江安校区体育馆三楼，提前10分钟在一楼大厅集合", 4, firstStart);
        long b = createActivity(org, "桌游之夜", "桌游",
                "本周玩卡坦岛。轻松桌游夜，有主持人带玩，新手友好，欢迎一个人来；狼人杀、卡坦岛、剧本杀轮着玩。",
                "水平不限，免费参加；自带想玩的桌游也可以",
                "江安校区活动中心201，提前10分钟在一楼大厅集合", 4, firstStart.plusHours(3));
        long c = createActivity(org, "学习组", "学习组",
                "高数安静自习，独立刷题、互相监督，全程不安排讨论；水平不限，新手友好，欢迎一个人来。请提前10分钟在江安校区图书馆一楼大厅集合，再一起前往三楼自习。",
                "水平不限，免费参加；自带学习资料，学习时保持安静",
                "江安校区图书馆三楼，提前10分钟在一楼大厅集合", 10, firstStart.plusDays(1));
        // D（2026-11-08 加）：留给轻度用户报，demo01 不预先报名；容量 6，地点含校区
        long d = createActivity(org, "羽毛球友谊赛", "羽毛球",
                "羽毛球友谊赛，以球会友、切磋为主；新手友好，欢迎一个人来，现场分组保证每人都有上场机会。",
                "水平不限，免费参加；自带球拍和水",
                "江安校区体育馆三楼，提前10分钟在一楼大厅集合", 6, firstStart.plusDays(1).plusHours(3));
        // A: 3 正式；B: 4 正式 + 2 候补；C: 2 正式
        for (int i = 1; i <= 3; i++)
            jdbc.update("INSERT INTO participation(activity_id, user_id, status, joined_at, updated_at) VALUES (?,?, 'FORMAL', ?, ?)",
                    a, userId("demo" + String.format("%02d", i)), Timestamp.valueOf(now), Timestamp.valueOf(now));
        for (int i = 1; i <= 4; i++)
            jdbc.update("INSERT INTO participation(activity_id, user_id, status, joined_at, updated_at) VALUES (?,?, 'FORMAL', ?, ?)",
                    b, userId("demo" + String.format("%02d", i)), Timestamp.valueOf(now), Timestamp.valueOf(now));
        for (int i = 5; i <= 6; i++)
            jdbc.update("INSERT INTO participation(activity_id, user_id, status, queued_at, updated_at) VALUES (?,?, 'WAITING', ?, ?)",
                    b, userId("demo" + String.format("%02d", i)), Timestamp.valueOf(now.plusMinutes(i)), Timestamp.valueOf(now));
        for (int i = 1; i <= 2; i++)
            jdbc.update("INSERT INTO participation(activity_id, user_id, status, joined_at, updated_at) VALUES (?,?, 'FORMAL', ?, ?)",
                    c, userId("demo" + String.format("%02d", i)), Timestamp.valueOf(now), Timestamp.valueOf(now));
        ensureAdmins();
    }
}
