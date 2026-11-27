# FIX-1 修复报告：SweepService 发件箱分批 SQL 的 PG 方言错误

## 1. 执行范围与结论

- Brief：`ops/build-out-20261125/BRIEF-FIX1-sweep-pg.md`。已按要求先复现、再修复、后验证；未部署、未推送 GitHub、未调用 `/demo/reset`。
- 结论：已将 MySQL 专有 `UPDATE ... LIMIT 500` 改为 PostgreSQL / MySQL 均合法的派生表子查询批次；批大小仍为 500，循环直到本 cutoff 无到期记录。
- 隔离 MySQL 8.0.28 实测：6000 条到期 `PENDING` 在 2.005 秒后全部发布、`remaining_due_pending=0`；`EXPLAIN` 的内层派生表使用 `idx_notif_status_publish`，`type=range`。
- 单元测试 / 打包：43 run，0 failures，0 errors，7 skipped；`BUILD SUCCESS`。最终 jar SHA-256：`f255e0ed6da982433329ca49ff3f91375cc7da725b2d49b2f3bb02d858dc93e1`。
- PostgreSQL 16 语法合法性由官方文档核实；**PG 实库未测，待部署环境验证**。本容器按 `REPORT-B-pgtest.md` 无法启动 PG，不能假装实测通过。

## 2. 复现与坐实

### 2.1 PostgreSQL 静态证据

修复前代码无条件执行：

```sql
UPDATE notification SET status='PUBLISHED'
WHERE status='PENDING' AND publish_at <= ? LIMIT 500
```

PostgreSQL 16 官方 `UPDATE` 语法为：

```text
UPDATE [ ONLY ] table_name [ * ] [ [ AS ] alias ]
SET ...
[ FROM from_item [, ...] ]
[ WHERE condition | WHERE CURRENT OF cursor_name ]
[ RETURNING ... ]
```

语法中不存在 `LIMIT` 子句；`LIMIT` 属于官方 `SELECT` 语法。因此修复前语句在 PG 下必然语法错误。证据来源：PostgreSQL 16 官方文档 `sql-update.html` / `sql-select.html`（2026-11-25 在线核对）。

### 2.2 MySQL 现状行为

在隔离 MySQL 副本上实测，旧 SQL 仍按 500 行更新；这确认问题不是 MySQL 行为错误，而是同一代码被无条件发给 PG 后的方言错误。复现时先插入 6000 条到期 `PENDING`，旧 SQL 单批返回 `ROW_COUNT()=500`。

### 2.3 Brief 候选写法的必要调整

Brief 优先建议的 `WHERE id IN (SELECT id ... LIMIT 500)` 在 MySQL 8.0.28 实测返回：

```text
ERROR 1235 (42000): This version of MySQL doesn't yet support
'LIMIT & IN/ALL/ANY/SOME subquery'
```

因此不能采纳该直接形式。最终采用派生表：

```sql
UPDATE notification SET status='PUBLISHED'
WHERE id IN (
  SELECT id FROM (
    SELECT id FROM notification
    WHERE status='PENDING' AND publish_at <= ?
    ORDER BY publish_at LIMIT 500
  ) AS batch
);
```

选型理由：
- PostgreSQL：`UPDATE ... WHERE id IN (subquery)` 与 `SELECT ... LIMIT` 均为官方语法。
- MySQL 8.0.28：派生表先物化，再由主键 `eq_ref` 更新，已实测可用并走 `idx_notif_status_publish`。
- 与按数据源分支相比，单条通用 SQL 避免引入方言探测和两套维护路径；本修复仍保持原 500 批、`do...while` 循环和发布语义。

## 3. 代码改动

文件：`backend/src/main/java/com/campusbuddy/service/SweepService.java`

- 修复前：`UPDATE ... WHERE ... LIMIT 500`（MySQL 专有，PG 语法错误）。
- 修复后：`UPDATE ... WHERE id IN (SELECT id FROM (SELECT id ... ORDER BY publish_at LIMIT 500) AS batch)`。
- `ORDER BY publish_at` 提供确定性批次选择；外层按主键更新，避免全表更新。
- 未改通知矩阵、业务状态、批大小 500、500ms 调度频率、索引定义或任何需求外行为。

## 4. MySQL 隔离实测

### 4.1 环境与快照

- MySQL：8.0.28，数据目录 `/tmp/campus-mysql-copy-fix1`，端口 `33061`，socket `/tmp/mysql-fix1.sock`，应用端口 `18081`。
- 原始 MySQL 数据目录只读复制，未写入；A / B 生产或常用 8080 / 8081 服务未启动。
- 快照：`ops/build-out-20261125/evidence/fix1-mysql-before.sql`，SHA-256 `c63af032ffefadfb3ddc6308e30d4f177589546d42e0c96651efd62070584275`。
- 快照前基线：`users=23 / activities=4 / participation=11 / auth_session=1 / notifications=0`，MySQL 时区 `+08:00`。
- 该隔离副本原始状态没有第一轮新增索引；为按第一轮 P3 口径测试，先补执行同一索引 DDL `idx_notif_status_publish (status, publish_at)`，再落快照。快照包含该索引，恢复核对显示 `status_publish_index=2`。

### 4.2 方言行为与索引计划

证据：`ops/build-out-20261125/evidence/fix1-mysql-dialect-comparison.txt`、`fix1-mysql-explain.txt`。

- 旧 MySQL `UPDATE ... LIMIT`：`ROW_COUNT()=500`，证明现状 MySQL 行为。
- 新派生表 SQL：`ROW_COUNT()=500`，同批规模保持。
- `EXPLAIN`：内层 `DERIVED notification` 使用 `idx_notif_status_publish`，`type=range`，`Extra=Using where; Using index`；外层按主键 `eq_ref` 更新。
- 直接 `IN (SELECT ... LIMIT)` 在 MySQL 8.0.28 返回 `ERROR 1235`，已作为未采纳该形式的实测依据。

### 4.3 6000 条发件箱场景

证据：`ops/build-out-20261125/evidence/fix1-mysql-6000-results.txt`。

- 插入：6000 条到期 `PENDING`。
- 等待：2.005 秒（`SWEEP_SECONDS=2`；`publishOutbox` 本身仍为 500ms 固定调度，与第一轮 P3 口径一致）。
- 结果：`published_fix1_load=6000`，`remaining_fix1_pending=0`，`remaining_due_pending=0`。
- 应用日志未出现 `publishOutbox failed`。应用发布前的 9 条既有 PENDING 通知也被扫任务发布，最终 `published_total=6009`。

### 4.4 恢复与清理

- 停止应用 `18081` 和隔离 MySQL `33061`；确认无监听端口残留。
- 用快照重建隔离库并核对：`users=23 / activities=4 / participation=11 / auth_session=1 / notifications=0`，`status_publish_index=2`。
- 快照对应的 `/tmp` 副本数据目录仍留在 `/tmp`，未触碰原始库；未执行演示重置。

## 5. 构建与测试

命令：

```bash
JAVA_HOME=/home/hatch/workspace/.portable/jdk-17.0.21+9 \
PATH=/home/hatch/workspace/.portable/jdk-17.0.21+9/bin:/home/hatch/workspace/.portable/apache-maven-3.9.16/bin:$PATH \
mvn -s /tmp/maven-settings.xml \
  -Dmaven.repo.local=/home/hatch/workspace/campus-buddy/.tmp-maven-repo \
  -f backend/pom.xml test package
```

结果：

- `AuthServiceChangePasswordTest`：1/1 通过。
- `BuddyServiceSignupTest`：42 run，0 failures，0 errors，7 skipped。
- 汇总：43 run，0 failures，0 errors，7 skipped。
- `BUILD SUCCESS`。
- 最终 jar SHA-256：`f255e0ed6da982433329ca49ff3f91375cc7da725b2d49b2f3bb02d858dc93e1`。

## 6. PostgreSQL 验证边界

- 语法合法性依据：PostgreSQL 16 官方 `UPDATE` 语法没有 `LIMIT`；官方 `SELECT` 语法包含 `LIMIT`。派生表中的 `SELECT ... ORDER BY ... LIMIT 500` 为合法 PG 语法。
- **PG 实库未测，待部署环境验证。** 原因沿用 `ops/build-out-20261125/REPORT-B-pgtest.md`：当前容器无法完成非 root / capability / ptrace 条件，PG 集群不能初始化或启动。
- 部署环境建议验证：启动 A 版前确认索引迁移已执行；触发 1 条与 6000 条到期 PENDING 场景，观察日志无 SQL 语法错误并核对 `status=PUBLISHED` 计数。

## 7. 勘误同步

已在 `ops/backend-opt-20261125/REPORT.md` 末尾追加“勘误（2026-11-25 FIX-1）”节，不改原正文；写明原声明与实际代码不符、PG 语法风险及本次修复入口。

## 8. 改动文件

1. `backend/src/main/java/com/campusbuddy/service/SweepService.java` — 发件箱更新改为双库合法派生表分批。
2. `ops/backend-opt-20261125/REPORT.md` — 追加第一轮报告勘误，不改原正文。
3. `ops/build-out-20261125/REPORT-FIX1.md` — 本报告。
4. `ops/build-out-20261125/evidence/fix1-mysql-before.sql` — 隔离 MySQL 快照。
5. `ops/build-out-20261125/evidence/fix1-mysql-dialect-comparison.txt` — 旧 / 新 SQL 批行为与索引存在性证据。
6. `ops/build-out-20261125/evidence/fix1-mysql-explain.txt` — 新 SQL 索引计划证据。
7. `ops/build-out-20261125/evidence/fix1-mysql-6000-results.txt` — 6000 条发布结果证据。
8. `ops/build-out-20261125/evidence/fix1-mysql-after-restore.txt` — 快照恢复核对证据。
