# 详情页编辑 409 修复 · v1.1.1 · 双服务器部署报告（阶段性）

日期：2026-11-23 00:35 CST（本轮收尾）
状态：**阶段性完成**。本地修复/双库验证/Azure 部署与线上实测已完成；**腾讯云部署、GitHub 推送、CHANGELOG 远端提交登记按 2026-11-23 00:15 用户令推迟**。本报告不含任何"未验说成已验"的内容。

---

## 1. 复现证据摘要

快照（复现前，数据库最高优先级）：PG `repro/db-before-pg.sql`（83,523 B，md5 `b8b01302…`）、MySQL `repro/db-before-mysql.sql`（40,496 B，md5 `6dbc6be0…`），两库基线均 23 用户 / 4 活动 / 11 参与 / 0 邀请 / 0 通知 / 0 反馈。

| 库 | 详情 `updated_at`（现状） | 详情是否有 `activity_version` | 前端同口径派生版本 | 用该值 PATCH `/edit` | 后端 `current_version` |
|---|---|---|---|---|---|
| PostgreSQL（A，8080） | `2026-11-22T23:55:18.319+08:00` | 无 | `2026-11-22T23:55:18.319` | **409 CONFLICT「活动已变化，请刷新」** | `2026-11-22T23:55:18.319031` |
| MySQL（B，8081） | `2026-11-22T23:54:55` | 无 | `2026-11-22T23:54:55` | **200（未复现）** | — |

- 证据：`repro/pg-repro.json`、`pg-summary.md`、`pg-run.out`；`repro/mysql-repro.json`、`mysql-summary.md`、`mysql-run.out`。
- **与 brief 的偏差（如实记录，不圆场）**：brief 称"双库现存活动 updated_at 都有子毫秒余数"，本地 MySQL 实况不符——`activity.updated_at` 是 `DATETIME`（0 位小数，`MICROSECOND()=0`），详情与后端令牌天然相等，故修复前 MySQL 不出现 409。缺陷真实存在于 PostgreSQL（本地 A 与两台线上均为 PG）；MySQL 的"正常"来自秒精度，而非实现正确。修复后要求两库行为一致（见 §5）。

## 2. 精度口径盘点表

| 项 | 事实 | 位置 |
|---|---|---|
| Jackson 配置 | 仅 `spring.jackson.time-zone=Asia/Shanghai`；无自定义 ObjectMapper/DateFormat；WRITE_DATES_AS_TIMESTAMPS 走 Spring Boot 默认（关） | `backend/src/main/resources/application.properties` |
| PG 时间 JSON | 驱动返回 `java.sql.Timestamp` → `2026-11-22T23:55:18.319+08:00`（毫秒+偏移，物理精度微秒在 JSON 中丢失） | 实测（repro） |
| MySQL 时间 JSON | 驱动返回 `LocalDateTime` → `2026-11-22T23:54:55`（秒，无偏移） | 实测（repro） |
| `activity.updated_at` DDL | PG `TIMESTAMP NOT NULL DEFAULT now()`（微秒）；MySQL `DATETIME NOT NULL DEFAULT NOW()`（秒） | `schema.sql:35`、`schema-mysql.sql:42` |
| 版本令牌生成 | `versionOf(updatedAt)=asLocalDateTime(...).toString()` | `BuddyService.java:142`（修复前） |
| 版本比对 | `requireVersion()` 严格字符串相等；缺失令牌编辑直接 400；不符 409 + `current_version` | `BuddyService.java:147`、`:977-979` |
| 活动创建 | 响应 `activity_version`（`ApiV1Controller` 内重复的 `versionOf`） | `ApiV1Controller.java:920-936` |
| 活动编辑 | 强制 `expectedVersion`；令牌取行 `updated_at`；G03 新值 `max(nowSeconds(), 当前+1s)` | `BuddyService.java:970-1086` |
| 活动详情 | **修复前不返回 `activity_version`**，只透传 `updated_at`；`updated_at` 之后不被 `detail()` 覆盖 | `BuddyService.java:1371-1421`（修复前） |
| 前端版本消费 | `ActivityEditor.versionOf()` **优先 `activity_version`**，无则回退解析 `updated_at`（保留毫秒/纳秒并补零）；提交 `expectedVersion` | `frontend/src/components/ActivityEditor.vue:103-118, 194` |
| 其它时间型令牌 | 参与记录 `participation_version`（withdraw/abandon 可选 `version`）；前端未使用 | `BuddyService.java:549,599,647,1338` |
| 非时间型乐观锁 | 出勤 `version` 为整数，自增比较 | `AttendanceService.java:393-419` 等 |
| 写入精度 | 报名/退出/递补/取消等用 `nowSeconds()`（纳秒截 0）；封面上传用 `LocalDateTime.now()`（仅 PG 存微秒） | `BuddyService.java:135-136`、`ApiV1Controller.java:1017` |

## 3. 所选修法与理由

**已实施**：在 `BuddyService.activityDetail()` 的公共出口补一行 `out.put("activity_version", versionOf(act.get("updated_at")))`，匿名与登录详情都带该字段；与创建/编辑回执同口径；`updated_at` 的序列化格式与 `expectedVersion` 的比对逻辑均未改。

- 不选「详情 `updated_at` 补微秒」：`java.sql.Timestamp` 的 Jackson 序列化天然截到毫秒，要改需全局 Date 序列化或类型转换，扰动所有时间字段与现有契约。
- 不选「令牌统一到毫秒」：会削弱乐观锁（同毫秒并发修改可能被旧令牌放行），并波及参与记录令牌；红线禁止。
- 加法安全：前端与创建/编辑接口早已使用 `activity_version`，本次只是补齐详情缺口；旧客户端字段不变。
- **乐观锁未被削弱**：旧令牌提交仍 409（数据不改写、回执 `current_version`）；「刚取详情原样回填」200；连续两次「取详情→编辑」均成功；双库均验证。
- 双库一致性：PG 令牌带微秒、MySQL 带秒，但各自"详情值 == 后端令牌"；修复前 PG 坏/MySQL 好，修复后两库行为一致。

## 4. 改动文件清单

| 文件 | 改动 | sha256 |
|---|---|---|
| `backend/src/main/java/com/campusbuddy/service/BuddyService.java` | `activityDetail()` 增加 1 行 + 2 行注释 | `1fb76edc…` |
| `backend/pom.xml` | 版本 `1.1.0 → 1.1.1` | `da2599db…` |
| `frontend/package.json` | 版本 `1.1.0 → 1.1.1` | `47d90341…` |
| `frontend/src/App.vue` | `APP_VERSION = '1.1.1'` | `3b9f0cb9…` |
| `CHANGELOG.md` | 新增 v1.1.1 条目 | `35dc3fd8…` |
| `frontend/dist/**`、`backend/src/main/resources/static/**` | 重新构建产物（新哈希 `index-CwEBPCs6.js`） | JS `db623803…` |
| `backend/target/campus-buddy-1.1.1.jar` | 构建产物 | md5 `0f93598f…` |

未改任何无关源码（`find backend/src frontend/src -newermt '2026-11-22 23:47'` 仅命中 `BuddyService.java`、`App.vue` 与构建产物）。`frontend/package-lock.json` 版本仍是 `1.0.0`（既有不一致，未顺手改）。

## 5. 双库 E2E 与测试套件

### 5.1 修复后 E2E（新 jar，双库各 18/18）

覆盖：发布→详情（含匿名/登录）版本一致 → 第一次「取详情→编辑」200 且落库 → 编辑回执版本变化 → 再取详情一致 → 旧令牌 409 且数据不改 → 第二次「取详情→编辑」200 → 直连库 `updated_at` 与回执版本一致。
- PG：`pg-verify.json/.md`、`logs/verify-pg.out`（18/18）。
- MySQL：`mysql-verify.json/.md`、`logs/verify-mysql.out`（18/18）。

### 5.2 既有套件（QA 口径）

| 库 | test_api | test_full_flow | test_audit | 合计 |
|---|---|---|---|---|
| PostgreSQL | 49/49 | 16/16 | 15/15 | **80/80，0 失败** |
| MySQL | 49/49 | 16/16 | 15/15 | **80/80，0 失败** |

- 证据：`logs/tests-pg-green/`、`logs/tests-mysql-green/`（每套件 exit 0）。
- 后端单测：`mvn package` 内 `BuddyServiceSignupTest` 42 项跑、0 失败、7 跳过。

### 5.3 首轮失败定性与基线对照（关键证据）

首轮 PG 套件在 **00:12** 用 QA 参数运行，出现 test_api 10 失败、test_full_flow 4 失败、test_audit 中途断言失败。逐项定位为两类**既有环境/存量库问题**：

1. **夜间邀请窗口**：当前时间在用户 2026-11-08 批准的"邀请只在 8:00–22:00 发出"窗口外，退出/递补不产生邀请 → 所有邀请类断言失败。
2. **本地快照库缺迁移**：`governance_decision` 的 `decision_type` CHECK 不含 `REMOVAL`（代码注释已注明存量库需另行 ALTER）→ 移出成员 500。

**基线对照**：用上一版已部署 jar `campus-buddy-1.1.0.jar`（md5 `50093883…`）在同一快照库、同一夜间条件跑 `test_api`，结果 **49 项 / 同样 10 项失败，失败名一一对应**（`logs/tests-pg/test_api-baseline-1.1.0-night.log`）→ 与本轮改动无关。

**测试环境修正（不改产品代码、不放宽断言）**：两库快照恢复后，给本地测试库补 `REMOVAL` CHECK；后端以 `INVITE_TTL=10 SWEEP_SECONDS=2 INVITE_DAY_START_HOUR=0 INVITE_DAY_END_HOUR=24` 启动（夜间测试专用覆盖；生产仍 8–22）。复跑即全绿。另查 Azure 生产库该 CHECK **已含 `REMOVAL`**（`logs/azure-gov-constraint.txt`），说明缺约束只是本地恢复快照陈旧。

## 6. 构建与 jar

- 构建：Maven 3.9.16 + JDK 17.0.21，`mvn package` **BUILD SUCCESS**（1 分 24 秒）。
- 产物：`backend/target/campus-buddy-1.1.1.jar`，**25,511,985 B**，**md5 `0f93598f6f030ac99580314f615a025c`**。
- jar 自检：仅含 `assets/index-CwEBPCs6.js` / `index-y3FyfBaE.css` / `vendor-DlCCThjh.js`，与 `frontend/dist` 逐字节一致；无旧 `index-D0vmPG-C.js`；`BOOT-INF/lib` 36 个 jar 全 Stored；classes 34 个；`target/classes/static/assets` 的过期 JS 已在打包前手动删除。
- 证据：`logs/build-1.1.1.log`；jar 自检为构建后当场执行（`jar tf` / `unzip -lv` / 与 `frontend/dist` 逐字节比对），结论如上。

## 7. 双台部署实况核对

| 核对项 | Azure 40.74.66.63 | 腾讯云 43.143.97.80 |
|---|---|---|
| 本轮动作 | **已部署并核验**（00:23–00:29） | **按新令推迟，未做任何变更**（仅只读预检） |
| 部署前 jar | md5 `50093883…`，25,511,970 B，11-22 21:16 | md5 `50093883…`，11-22 22:00 |
| 部署前服务 | MainPID 217226，11-22 21:17:15 | MainPID 455728，11-22 22:00:08 |
| 部署前健康/计数 | users=24, activities=5；24/5/14/0/14/0 | users=23, activities=5；23/5/17/1/18/0 |
| DB 快照 | `/home/azureuser/snapshots/db-before-2026-11-23.sql`，88,916 B，md5 `3db6794b…`（本地副本 `server-snapshots/`） | **未做**（推迟） |
| 旧 jar 回滚位 | `/home/azureuser/campus-buddy-1.0.0.jar.bak-20261123-edit409`，md5 `50093883…` | **未做**（推迟） |
| 部署方式 | 单进程 scp 唯一远程名 → 核 25,511,985 B / `0f93598f…` → 安装 ExecStart 路径 | — |
| 部署后 jar | **md5 `0f93598f6f030ac99580314f615a025c`**，25,511,985 B，00:24:39 | — |
| 部署后服务 | **MainPID 220295，ExecMainStartTimestamp 2026-11-23 00:24:39 CST，active** | — |
| 部署后健康 | `users:24, activities:5, ok:true`；journal 无 err | — |
| 部署后计数 | **24/5/14/0/14/0（与部署前一致）** | — |
| 公网 JS / 版本 | `assets/index-CwEBPCs6.js`（sha256 `db623803…`，与本地构建一致），bundle 内 `1.1.1` | 仍为 `index-D0vmPG-C.js` / `1.1.0`（未部署） |

证据：`logs/azure-deploy-1-snapshot.txt` … `-5-cleanup.txt`、`logs/azure-deploy-4-public.txt`、`logs/azure-precheck.txt`、`logs/tencent-precheck.txt`。
**说明**：公网"页脚 v1.1.1"通过抓取 `index.html` 引用的 JS、核对 bundle 与本地构建 sha256 一致且含 `APP_VERSION='1.1.1'` 常量确认；未另开真实浏览器截图渲染页脚。

## 8. 线上编辑实测（Azure，demo01）

demo01 在 Azure 无自有活动，按 brief 允许的方式新建临时活动（id=7）→ 取详情 → 编辑（改地点）→ 再取详情 → 编辑改回原值，全程公网 HTTPS 真实接口：

- **12/12 通过**：详情含 `activity_version`；两次编辑均 **200**（不再 409）；版本 `…158277 → …159158277 → …160158277` 逐次变化（G03 同秒保护生效）；最终地点恢复原值；旧版本提交仍 **409**。
- 清理：测试活动 #7 及其 3 条 `activity_change_log` 已删除（0 参与/0 通知），计数回到 **24/5/14/0/14/0**，健康 `activities=5`。
- 证据：`logs/azure-online-edit.json/.out`、`logs/azure-deploy-5-cleanup.txt`。
- 腾讯云线上实测：**未做**（部署推迟）。

## 9. 版本登记（v1.1.1）

- 三处版本已同步：`backend/pom.xml`、`frontend/package.json`、`frontend/src/App.vue`（`APP_VERSION`），页脚随构建显示 v1.1.1。
- `CHANGELOG.md` 已新增 v1.1.1 条目（409 修复 + 上一批 UI 修复补登 + 双库口径说明），**部署 jar md5 已登记 `0f93598f6f030ac99580314f615a025c`**。
- **远端提交：未登记**（按新令随 GitHub 推送推迟；条目中标注「推送后登记」）。

## 10. GitHub 推送结果

- **未推送**（按 2026-11-23 00:15 新令推迟，与腾讯云部署一并补做）。
- 本轮待推文本文件清单已写入 `daily-simulation/pending-sync-paths.txt`（NUL 分隔）：源码 5 个文件 + 本报告/进度/复现与验收脚本；不含 runs/ 截图/日志/JSON/jar/数据库快照。同步记录 `campus-buddy.muse-github-snapshot-sync.json` 未追加。

## 11. 未做到 / 偏差 / 待办（如实）

1. **腾讯云部署**：未做（新令禁止今晚启动快照/上传/替换/重启任何一步）。待星驰恢复后补做，jar 同为 `0f93598f…`。
2. **GitHub 推送与远端提交登记**：未做（同上）。
3. **腾讯云线上编辑实测**：未做（依赖部署）。
4. **brief 前提偏差**：MySQL 本地未复现 409（DATETIME 秒精度），已按实况记录并解释；未伪造 B 库失败。
5. **本机 `/etc/timezone`**：内容为 `Etc/UTC` 且 root 不可写（permission denied）；`/etc/localtime → Asia/Shanghai`、`date` 为 CST、JVM 显式 `-Duser.timezone=Asia/Shanghai`，业务时区正确。未强改系统文件。
6. **本地测试库约束**：为跑通既有套件，给本地测试库补了 `REMOVAL` CHECK；生产 Azure 已含，腾讯云未查（推迟）。该 ALTER 只作用于本地测试库，不随代码/部署分发。
7. **辅助盘点 Workflow**：因会话重启中断，精度盘点由主会话人工完成（结论见 §2）。
8. **本地双库最终状态**：均恢复到复现前快照（23/4/11/0/0/0），两只本地后端已停止；`campus-buddy-1.1.1.jar` md5 `0f93598f…` 与当前源码一致（源码修改时间早于构建）。

## 12. 恢复点与证据索引

- 进度恢复点：`ops/edit-409-fix-20261122/PROGRESS.md`（每阶段更新）。
- 复现：`repro/`（含双库快照、复现脚本与请求/响应原文）。
- 本地验收：`verify_edit409.py` + `pg-verify.*` / `mysql-verify.*`。
- 套件：`logs/tests-pg-green/`、`logs/tests-mysql-green/`；基线对照 `logs/tests-pg/test_api-baseline-1.1.0-night.log`；首轮失败现场 `logs/tests-pg/`。
- Azure 部署：`logs/azure-deploy-*.txt`、`logs/azure-online-edit.*`、`server-snapshots/azure-db-before-2026-11-23.sql`。
- 线上往返脚本：`online_edit_roundtrip.py`。
