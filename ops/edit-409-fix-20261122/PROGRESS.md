# 进度快照（409 修复轮 · 2026-11-23 00:35 CST · 本轮收尾）

> 本文件是断线恢复点：每完成一个阶段更新一次。最新状态以本文件为准。

## 0. 当前一句话状态

**本轮已收尾**：本地修复完成 → 双库 E2E 18/18 × 2 → 套件经旧 jar 基线对照定性后双库 80/80 × 2 → Azure 已部署并完成全部实况核验 + 线上真实往返 12/12；**腾讯云部署、腾讯线上实测、GitHub 推送、CHANGELOG 远端提交登记按 2026-11-23 00:15 新令推迟**。阶段性报告 `report.md` 已落盘；本地双库已恢复到复现前快照、两只本地后端已停止。

## 1. 已完成阶段清单

- [x] 必读文档：REQUIREMENTS / RUNBOOK / DUAL-DB / BUILD-NOTES / CHANGELOG / 反馈报告 §13.4 §14.6 / ops/deploy-20261122。
- [x] 环境：PostgreSQL 16.2（5433，`SHOW timezone=Asia/Shanghai`）、MySQL 8.0.28（3306，`+08:00`）已在跑；两后端按 RUNBOOK 参数启动过。
  - 注：`/etc/timezone` 内容为 `Etc/UTC` 且 root 不可写（permission denied）；`/etc/localtime → Asia/Shanghai`，`date` 为 CST，JVM 均显式 `-Duser.timezone=Asia/Shanghai`。已记录，未强改系统文件。
- [x] 复现前双库快照（数据库最高优先级）：
  - `ops/edit-409-fix-20261122/repro/db-before-pg.sql`（83,523 B，md5 `b8b013021adf13b0245991b68f9ed795`）
  - `ops/edit-409-fix-20261122/repro/db-before-mysql.sql`（40,496 B，md5 `6dbc6be0417f992291f043f987d5d006`）
  - 基线计数：两库均 23 用户 / 4 活动 / 11 参与 / 0 邀请 / 0 通知 / 0 反馈。
- [x] 阶段 1 本地复现（证据 `ops/edit-409-fix-20261122/repro/`）：
  - **PostgreSQL 复现成功**：详情 `updated_at=2026-11-22T23:55:18.319+08:00`、无 `activity_version`；前端同口径派生版本 `...:18.319`；PATCH edit → **409 CONFLICT「活动已变化，请刷新」**，`current_version=2026-11-22T23:55:18.319031`。
    - 证据：`pg-repro.json`、`pg-summary.md`、`pg-run.out`。
  - **MySQL 未复现（实测 200）**：列类型 `DATETIME`（0 位小数），详情 `updated_at=2026-11-22T23:54:55`，派生版本与后端令牌完全相等 → 编辑成功。修复前该缺陷只在 PG 侧存在。
    - 证据：`mysql-repro.json`、`mysql-summary.md`、`mysql-run.out`。
  - 结论：brief 中「双库现存活动 updated_at 都有子毫秒余数」与本地 MySQL 实况不符；**根因是 PG 微秒 vs MySQL 秒的精度差**，如实记录，未按错误前提圆场。
- [x] 阶段 2 精度口径盘点（人工全仓盘点完成；辅助 Workflow 因会话重启中断，不影响结论）：
  - Jackson：仅 `spring.jackson.time-zone=Asia/Shanghai`，无自定义 ObjectMapper/DateFormat；PG 驱动返回 `java.sql.Timestamp` → 序列化为毫秒+偏移（`...319+08:00`）；MySQL 驱动返回 `LocalDateTime` → ISO 无偏移（`...:55`）。
  - 写入：`schema.sql` `TIMESTAMP DEFAULT now()`（微秒）；`schema-mysql.sql` `DATETIME DEFAULT NOW()`（秒）。编辑链 `nowSeconds()` + G03 `max(now, 当前 updated_at+1s)`；改期/取消/报名链用 `nowSeconds()`；封面上传用 `LocalDateTime.now()`（仅 PG 存微秒）。
  - 令牌：`BuddyService.versionOf()=asLocalDateTime(...).toString()`；`requireVersion()` 严格字符串比对，失败 409 + `current_version`。生产方：发布 `activity_version`（ApiV1Controller 内重复的 `versionOf`）、编辑回执、参与记录 `participation_version`；**详情的唯一缺口**。前端仅 `ActivityEditor.vue` 使用活动版本，且**已优先读 `activity_version`**、无该字段才回退解析 `updated_at`。
  - 其他乐观锁：出勤用整数 `version`，与时间精度无关；参与退出的 `version` 前端未使用。
- [x] 阶段 3 实现：`backend/src/main/java/com/campusbuddy/service/BuddyService.java` `activityDetail()` 中新增一行 `out.put("activity_version", versionOf(act.get("updated_at")))`（含两行注释）。契约只做加法，`updated_at` 渲染不变；前端零改动。
- [x] 阶段 3 本地双库 E2E（新 jar）：两库各 **18/18 通过**，覆盖发布→详情→编辑→再详情→旧令牌 409→连续第二次取详情→编辑，含直连库 `updated_at` 与回执版本一致性。
  - 证据：`pg-verify.json/.md`、`mysql-verify.json/.md`、`logs/verify-pg.out`、`logs/verify-mysql.out`。
- [x] 阶段 4 版本补升（本地已完成）：`backend/pom.xml`、`frontend/package.json`、`frontend/src/App.vue` 均为 **1.1.1**；前端已重建（`dist/assets/index-CwEBPCs6.js`，bundle 内含 `1.1.1`）；CHANGELOG 已加 v1.1.1 条目（远端提交待登记）。
- [x] 打包：`backend/target/campus-buddy-1.1.1.jar`，25,511,985 B，md5 `0f93598f6f030ac99580314f615a025c`；`mvn package` BUILD SUCCESS（单测 42 跑 0 失败 7 跳过）；jar 内仅新哈希 `index-CwEBPCs6.js` / `index-y3FyfBaE.css` / `vendor-DlCCThjh.js`，与 `frontend/dist` 逐字节一致；`BOOT-INF/lib` 36 个 jar 全 Stored；classes 34 个。
- [x] 部署前只读核对（未做任何变更）：
  - Azure：jar md5 `50093883…`（25,511,970 B，11-22 21:16）、MainPID 217226、ExecMainStart 11-22 21:17:15、健康 users=24/activities=5、计数 24/5/14/0/14/0、PostgreSQL 16.15。
  - 腾讯云：jar md5 `50093883…`（11-22 22:00）、MainPID 455728、ExecMainStart 11-22 22:00:08、健康 users=23/activities=5、计数 23/5/17/1/18/0、**同为 PostgreSQL**；#5「期末复习搭子局」organizer_id=2（demo01），有 3 名有效参与者。
  - 公网：两台 `https://campusbuddy.abrdns.com` / `https://tangyuxiang.xyz` 均 serving `assets/index-D0vmPG-C.js`，bundle 内版本 `1.1.0`。
  - 证据：`logs/azure-precheck.txt`、`logs/tencent-precheck.txt`、`logs/public-precheck.txt`。
- [x] 测试失败定性 + 零回归证据：旧 jar 1.1.0 夜间对照同样 10 项失败（同病）；本地测试库补 `REMOVAL` CHECK、测试专用 `INVITE_DAY_START_HOUR=0/END=24` 后，双库三套件各 80/80 全绿（详见 §3）。
- [x] Azure 部署 + 全部服务器实况核验 + demo01 线上真实往返编辑 12/12（详见 §3.2）。
- [x] 阶段性报告 `ops/edit-409-fix-20261122/report.md` 落盘（标明已完成/推迟及原因）。
- [x] 待同步清单写入 `daily-simulation/pending-sync-paths.txt`（10 个 UTF-8 文本文件，NUL 分隔；不含日志/JSON/jar/构建产物）。

## 2. 所选修法与理由

**修法（已实施）**：活动详情响应补 `activity_version`（全精度，`versionOf(updated_at)`），与发布/编辑回执同口径；`updated_at` 序列化不动。

- 为什么不选「详情 updated_at 补微秒」：`java.sql.Timestamp` 的 Jackson 序列化天然毫秒，要改就得全局改 Date 序列化/额外类型转换，影响所有含时间的字段，契约扰动大。
- 为什么不选「令牌统一到毫秒」：会削弱乐观锁（同毫秒内的并发修改可能用旧令牌通过），且影响参与记录等其它令牌；红线禁止。
- 为什么加法安全：前端 `ActivityEditor.versionOf()` 早已优先读 `activity_version`，发布/编辑回执早已使用该字段，属于补齐既有契约；旧客户端行为不变。
- 乐观锁未被削弱：旧版本提交仍严格 409（`current_version` 回执、数据不改写）；连续两次「取详情→编辑」均成功。
- 双库一致性：PG 令牌带微秒、MySQL 带秒，但各自「详情值 == 后端令牌」，行为一致（修复前 PG 坏、MySQL 好，才是真实的不一致）。

## 3. 测试套件失败调查现状（关键）

PG 上按 QA 参数 `INVITE_TTL=10 SWEEP_SECONDS=2` 跑（但当时本地时间为 **00:12**）：

| 套件 | 结果 | 失败点 | 当前判断 |
|---|---|---|---|
| test_api | 49 项 / 10 失败 | 退出后候补未收到邀请、递补占用、接受邀请、abandon 递补、移出成员 500 | ①邀请类：当前 00:12 在**白天邀请窗口 8:00–22:00 之外**（2026-11-08 用户批准补丁：夜间不发明邀请）→ 环境/时间问题；②移出成员 500：快照库 `governance_decision_decision_type_check` **不含 `REMOVAL`**（代码注释已注明存量库需另行 ALTER），属存量库缺迁移，与本轮改动无关 |
| test_full_flow | 16 项 / 4 失败 | 同上邀请类 | 同上（夜间窗口） |
| test_audit | 中途 AssertionError | 死锁测试候补未收到邀请 | 同上（夜间窗口） |

已取证：后端日志 `governance_decision ... violates check constraint`；约束定义已查（PG 缺 `REMOVAL`）。**基线对照已完成（2026-11-23 00:17）**：用上一版已部署 jar 1.1.0（md5 `50093883…`）在同一夜间条件、同一快照库跑 `test_api`，结果 **49 项 / 同样 10 项失败、失败名一一对应**（`logs/tests-pg/test_api-baseline-1.1.0-night.log`）——证明这些失败与本轮改动无关，是既有环境/存量库问题。
已采取的测试环境修正（不改产品代码/不放宽断言）：两库快照恢复后，给本地测试库 `governance_decision` 的 CHECK 补 `REMOVAL`（PG 重建同名约束、MySQL 重建为 `governance_decision_decision_type_check`）；两只后端以 `INVITE_TTL=10 SWEEP_SECONDS=2 INVITE_DAY_START_HOUR=0 INVITE_DAY_END_HOUR=24` 启动（夜间测试专用覆盖，生产仍为 8–22）。
**复跑结果：PG 三套件全绿 49+16+15=80/80（exit 0 × 3，`logs/tests-pg-green/`）；MySQL 三套件同样全绿 49+16+15=80/80（exit 0 × 3，`logs/tests-mysql-green/`）。** 结合旧 jar 基线对照（同样 10 项失败），零回归定性成立。
另查：Azure 生产库的 `governance_decision` CHECK **已含 `REMOVAL`**（`logs/azure-gov-constraint.txt`），说明缺约束只是本地恢复快照陈旧，生产无此问题。

## 3.1 部署决策（2026-11-23 00:23）

本地全部验证转绿，当前 00:23（早于 01:20 截止），满足 Azure 单独部署条件 → **开始 Azure 部署**；腾讯云按新令继续推迟。Azure 完成后立即更新本文件与报告。

## 3.2 Azure 部署实况（2026-11-23 00:23–00:29，已完成）

- DB 快照：`/home/azureuser/snapshots/db-before-2026-11-23.sql`，88,916 B，md5 `3db6794ba259c868110ca9d243ec4343`；本地副本 `server-snapshots/azure-db-before-2026-11-23.sql`（md5 相同）。
- 旧 jar 回滚位：`/home/azureuser/campus-buddy-1.0.0.jar.bak-20261123-edit409`，md5 `50093883bc63c912f77a80d107649436`。
- 上传：单进程、唯一远程名 `campus-buddy-1.1.1.jar.upload-edit409-20261123`；装前核远程 25,511,985 B / md5 `0f93598f6f030ac99580314f615a025c`；安装到 ExecStart 路径后 md5 仍为 `0f93598f…`。
- 服务实况：MainPID **220295**，ExecMainStartTimestamp **2026-11-23 00:24:39 CST**，ActiveState=active；本地 curl `/api/health` = `users:24, activities:5, ok:true`；journal 2 分钟内无 err。
- 公网：`https://campusbuddy.abrdns.com` 已 serving `assets/index-CwEBPCs6.js`（sha256 `db6238038e3a66f424f39493e78053708c76ab9c837efaca997dffcc3e716edf`，与本地构建逐字节一致），bundle 内版本 `1.1.1`。
- 线上实测（demo01，`online_edit_roundtrip.py`）：**12/12 通过**——详情含 `activity_version`、两次「取详情→编辑」均 200、版本逐次变化、最终地点改回原值、旧版本仍 409。测试活动 #7 已删除（3 条 change_log 一并清理，0 参与/0 通知），计数回到部署前基线 **24/5/14/0/14/0**。
- 证据：`logs/azure-deploy-1-snapshot.txt` … `-5-cleanup.txt`、`logs/azure-online-edit.json/.out`、`logs/azure-deploy-4-public.txt`。

## 3.3 腾讯云与 GitHub（按新令推迟，未做任何变更）

- 腾讯云：仅做过只读预检（`logs/tencent-precheck.txt`）；**未**做快照/上传/替换/重启中的任何一步。待星驰恢复后按原 brief 补做（jar 同为 `0f93598f…`）。
- GitHub：**未推送**；CHANGELOG v1.1.1 条目已写、远端提交处标注「推送后登记」。`daily-simulation/pending-sync-paths.txt` 已写好待推清单（NUL 分隔，10 个文本文件）；同步记录 `campus-buddy.muse-github-snapshot-sync.json` 待推送成功后追加，清单待成功后再清空。

## 3.4 本轮收尾状态（2026-11-23 00:35）

- 本地双库：均已从复现前快照恢复（PG 与 MySQL 均 23 用户 / 4 活动 / 11 参与 / 0 邀请 / 0 通知 / 0 反馈）；8080/8081 无监听，两只后端已停止（`logs/local-final-state.txt`）。
- 本地代码与 jar 一致：源码修改时间早于构建；`backend/target/campus-buddy-1.1.1.jar` md5 `0f93598f6f030ac99580314f615a025c`。
- 文档：`PROGRESS.md`（本文件）与 `report.md` 均已落盘；`report.md` 已明确标注腾讯云部署/腾讯线上实测/GitHub 推送/远端提交登记为推迟项。
- 本轮结束，不再启动任何服务器变更（临近 02:10 星驰断点）。

## 4. 剩余待办（本轮收尾时点）

**已完成（本轮）**：
- [x] 写 PROGRESS.md（本文件，已随阶段更新至收尾）。
- [x] 失败定性：旧 jar 1.1.0 夜间基线对照（同样 10 项失败）+ 测试环境修正；双库三套件各 80/80 全绿。
- [x] Azure 部署（本地全绿后 00:23 开始，00:29 完成全部核验，早于 01:20/01:55 两条时限）。
- [x] 阶段性 `report.md` 落盘；本地双库恢复快照、本地后端停止。

**待星驰恢复后补做（按原 brief，本轮禁止启动）**：
1. **腾讯云部署**：快照 → 旧 jar 备份 → 单进程 scp 唯一远程名 → 核大小/md5 → 安装 `/opt/campus-buddy/campus-buddy.jar` → 重启 → jar md5/ExecMainStartTimestamp/本机 health/公网 JS+版本核验 → 线上真实往返编辑 → 计数回基线。jar 同为 `0f93598f6f030ac99580314f615a025c`。
2. **腾讯云线上编辑实测**（依赖上一条）。
3. **GitHub 推送 + CHANGELOG「远端提交 + jar md5」登记**：待推清单已写进 `daily-simulation/pending-sync-paths.txt`；推送成功后追加同步记录并清空清单，再把远端提交号补进 CHANGELOG v1.1.1 条目。

## 5. 关键路径与数字速查

- 仓库：`/home/hatch/workspace/campus-buddy`（无 `.git`）
- 新 jar：`backend/target/campus-buddy-1.1.1.jar`，md5 `0f93598f6f030ac99580314f615a025c`
- 旧 jar（线上/本地）：`backend/target/campus-buddy-1.1.0.jar`，md5 `50093883bc63c912f77a80d107649436`
- 证据目录：`ops/edit-409-fix-20261122/{repro,logs,*.json,*.md}`
- 本地端口：PG 5433 / A 8080；MySQL 3306 / B 8081
- 停止应用：按端口 kill，禁用 `kill_backend.py`
