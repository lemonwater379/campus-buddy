# 并行线 C：独立复核报告（只读审查）

## 0. 复核范围、方法与结论摘要

- **范围**：严格按 `ops/build-out-20261125/BRIEF-C-review.md`，只读审查后端与规格/报告，不修改 `backend/`、`frontend/` 源码。
- **文档**：已读 `AGENTS.md`、`daily-simulation/REQUIREMENTS.md`、`daily-simulation/DECISIONS.md`、SRS v1.4、`17.docx`、《实验项目-第13组-校园活动组队平台-设计说明书》、`ops/backend-opt-20261125/REPORT.md`、`ops/build-out-20261125/REPORT.md`。
- **版本口径**：SRS 标称 v1.4，与 brief 一致；brief 点名 “SDD v1.3”，但当前 `17.docx` 文内标称 **v1.0**。本报告不把 v1.0 伪作 v1.3，以下按实际文件内容称 SDD，并把该文档口径差异列为问题。
- **验证**：重新执行后端单元测试，结果 `43 run / 0 failures / 0 errors / 7 skipped`，`BUILD SUCCESS`。未做实库写库验证，未调用 `/api/v1/demo/reset`。
- **总体结论**：第一轮 9 个改动文件中，8 个“报告说法与代码实际一致”，1 个**有问题**：发件箱分批发布 SQL 使用 MySQL 语法 `UPDATE ... LIMIT`，但首轮报告声称未改 PG 方言；代码实际是通用语句，PG 不能执行该语法。另有测试覆盖口径与首轮报告不符。第二轮报告当前仅有阶段一清单一项已完成，除清单本身外无可复核实现项。

## 1. 第一轮 9 个改动文件复核

| # | 文件 | 首轮声明 | 独立复核结论 | 证据 |
|---|---|---|---|---|
| 1 | `backend/src/main/java/com/campusbuddy/service/AuthService.java:280` | 改密码更新与旧会话删除同一事务提交 | **通过** | `UPDATE app_user` 与 `DELETE auth_session` 在同一个 `tx().executeWithoutResult(...)` 内执行：`AuthService.java:296-299`；删除助手为 `AuthService.java:308-310`。 |
| 2 | `backend/src/main/java/com/campusbuddy/service/BuddyService.java:1566` | 通知改 SQL `COUNT + LIMIT/OFFSET`，邀请状态一次 `LEFT JOIN` | **通过（局部口径待修正）** | `COUNT(*)` 在 `BuddyService.java:1571-1574`，分页查询和 `LEFT JOIN invitation` 在 `BuddyService.java:1575-1580`；返回 `LinkedHashMap` 可供控制器追加 `unread`，`BuddyService.java:1581-1587`。方法注释仍写“controller 分页”，与实现不一致，但不影响运行行为。 |
| 3 | `backend/src/main/java/com/campusbuddy/controller/ApiV1Controller.java:1295` | 控制器不再全量切片、不再逐条回查邀请状态 | **通过** | 控制器只解析分页与 unread 参数、调用服务层、追加未读数：`ApiV1Controller.java:1295-1309`；未见逐条 `latestInvitationStatus` 循环。 |
| 4 | `backend/src/main/java/com/campusbuddy/service/SweepService.java:150` | 仅 MySQL 使用 `UPDATE ... LIMIT 500` 分批，PG 未改 | **有问题** | 实际代码无条件执行 `UPDATE notification ... LIMIT 500`：`SweepService.java:161-167`。MySQL 支持该语法，PostgreSQL 不支持；因此首轮报告“PG 本轮未改对应语句”的说法与代码不符。复现思路：在 PG 15 执行同等语句，应得到语法错误；或启动 A 实例让调度命中到期 PENDING 通知，观察日志/表状态。本轮按只读要求未修。 |
| 5 | `backend/src/main/resources/schema.sql:84` | PG 新库新增 `(status, publish_at)` 索引 | **通过** | `CREATE INDEX IF NOT EXISTS idx_notif_status_publish ON notification(status, publish_at)`，`schema.sql:83-84`。 |
| 6 | `backend/src/main/resources/schema-mysql.sql:94` | MySQL 新库新增同名索引 | **通过** | `INDEX idx_notif_status_publish (status, publish_at)`，`schema-mysql.sql:92-94`。 |
| 7 | `backend/src/main/resources/db/migrations/20261125-001-notification-publish-index.sql:3` | PG 存量库幂等迁移 | **通过** | 使用 `CREATE INDEX IF NOT EXISTS`，`20261125-001-notification-publish-index.sql:1-4`；重复执行同名索引不会重建。 |
| 8 | `backend/src/main/resources/db/migrations/20261125-001-notification-publish-index-mysql.sql:5` | MySQL 存量库幂等迁移 | **通过** | 先查 `INFORMATION_SCHEMA.STATISTICS`，存在则跳过，不存在才 `ADD INDEX`，执行后删除临时过程：`20261125-001-notification-publish-index-mysql.sql:5-26`。 |
| 9 | `backend/src/test/java/com/campusbuddy/service/AuthServiceChangePasswordTest.java:24` | 回归测试证明两个写操作走同一事务回调 | **通过（覆盖窄）** | 测试捕获两条 SQL，断言顺序为密码更新、会话删除：`AuthServiceChangePasswordTest.java:32-50`。它验证调度顺序，不模拟撤销失败回滚；首轮已另有 MySQL 触发器实测，本轮未重做。 |

### 1.1 首轮报告中的其他不一致

1. **核心流程覆盖夸大——有问题**
   - 首轮报告 `ops/backend-opt-20261125/REPORT.md:35` 称 42 个 `BuddyServiceSignupTest` 覆盖“报名、候补递补、通知矩阵、编辑活动等核心流程”。
   - 实际该测试类主要围绕 `signup()` 及其内部过期、递补、条件确认、冲突分支；未直接测试 `withdraw()`、`abandon()`、`cancelActivity()`、`editActivity()`、邀请响应、通知列表分页和通知矩阵全链路。
   - 结论：不能以这 42 个用例宣称上述全链路已由测试覆盖。静态审查未发现这些流程明显违背硬约束，但测试证据不足。

2. **SDD 版本文档口径不一致——有问题（文档口径，非代码缺陷）**
   - brief 要求读 “SDD v1.3”；实际 `17.docx` 内标称 v1.0。
   - 结论：本轮按实际文档内容复核，不能在报告中把 v1.0 文件圆场为 v1.3。若需以 v1.3 为基准，应先提供或指认真实 v1.3 文档。

## 2. 第二轮已完成项复核

当前 `ops/build-out-20261125/REPORT.md` 的执行记录只有一项：

| 勾选项 | 独立复核结论 | 证据 |
|---|---|---|
| 阶段一清单初稿 | **有问题（清单自身存在待办/勾选混用，不能作为完成项通过）** | `ops/build-out-20261125/REPORT.md` 的 A1–A7、CEM-03/04/07/08/09/10、§6.12 均标为“待复核”或“部分实现（待复核）”，状态列为 ☐；执行记录仅写“阶段一清单初稿 ☑”。除该清单外，报告没有任何已完成实现项可独立复核。 |

因此，本轮不能声称第二轮 A1–A7、CEM 模块或 SRS 1–41 已通过。清单中的“现状证据 / 待办”只是待验证索引，不是实现验收证据。

## 3. 全局核心流程与硬约束复核

### 3.1 报名 / 容量 / 候补

- **结论：通过（静态复核）**
  - 组织者没有免占名额或禁报分支：`signup()` 以活动与用户为输入，不排除组织者；正式名额按 `formalCount + reservedCount` 核算，组织者同样进入 `FORMAL/WAITING`：`BuddyService.java:420-488`。
  - 活动行 `FOR UPDATE` 后再取服务器时间、清理过期邀请、核算容量，避免锁前旧计数：`BuddyService.java:423-439`。
  - 已有候补队列时新报名直接 `WAITING`，不越过 `(queued_at, id)` 队列：`BuddyService.java:466-472`。
  - 递补先锁活动，容量按正式人数 + 有效待确认邀请计算，候补按 `ORDER BY p.queued_at, p.id`：`BuddyService.java:302-320`。
  - 邀请期限取 `now + inviteTtlSeconds`，若超过报名截止则截止时间：`BuddyService.java:336-341`。

### 3.2 邀请响应 / 退出 / 放弃候补

- **结论：通过（静态复核；测试覆盖不足已另行记录）**
  - 邀请响应遵循活动 → 参与 → 邀请锁序，锁后取时间并复核 PENDING、最新邀请、参与状态、过期时间、活动状态、容量与时间冲突：`BuddyService.java:731-792`。
  - 接受成功后邀请 `ACCEPTED`、参与 `FORMAL`，并通知组织者与本人：`BuddyService.java:793-813`。
  - 正式退出要求本人、二次确认、未开始且当前 `FORMAL`；状态改 `WITHDRAWN` 后递补，并通知本人和组织者：`BuddyService.java:539-580`。
  - 候补/待确认走 `abandon()`；`INVITED` 未过期时先拒绝邀请、释放预留并递补；本人和组织者均收到通知：`BuddyService.java:590-637`。

### 3.3 活动编辑 / 取消 / 下架

- **结论：通过（静态复核；边界语义未见冲突）**
  - 编辑仅限组织者、`OPEN` 且未过报名截止，要求 `expectedVersion`，只允许白名单字段；类别为固定中文集合，非法值拒绝：`BuddyService.java:968-1013`。
  - 容量不得低于正式人数 + 有效预留，新截止不得早于未决邀请过期时间；扩容后触发递补：`BuddyService.java:1015-1057`。
  - 变更通知发送给快照中的 `FORMAL/WAITING/INVITED` 成员：`BuddyService.java:1042-1064`。
  - 取消要求组织者、二次确认、原因且活动未结束；取消前锁定有效参与快照，作废邀请、更新状态并逐人通知：`BuddyService.java:910-958`。
  - 下架在治理决策落库后取消活动并逐个通知原有效参与者：`GovernanceService.java:1120-1155`。

### 3.4 通知矩阵

- **结论：通过（静态复核；未做实库全链路验证）**
  - 正式报名：本人通知含活动名称、时间地点；组织者收到报名通知：`BuddyService.java:501-514`。
  - 候补：本人收到名次、邀请窗口和顺延说明；组织者收到候补通知：`BuddyService.java:515-524`。
  - 退出/放弃候补：本人和组织者均收到通知：`BuddyService.java:566-579`、`BuddyService.java:630-636`。
  - 递补确认：本人和组织者均收到通知：`BuddyService.java:802-813`。
  - 变更：通知所有受影响有效成员；取消：通知有效成员并说明原邀请作废：`BuddyService.java:1035-1064`、`BuddyService.java:933-958`。
  - 下架：通知原有效参与者：`GovernanceService.java:1143-1151`。

### 3.5 公开详情隐私

- **结论：通过（静态复核）**
  - 未登录 `userId == null` 只返回公开计数并立即返回：`BuddyService.java:1370-1388`。
  - 普通登录者走 `detail(activityId, userId)`，未见名单输出；名单、待确认邀请、留言仅组织者视角返回：`BuddyService.java:1390-1400`。
  - 组织者名单只返回参与记录和昵称，未返回联系方式字段：`BuddyService.java:1392-1413`。

### 3.6 双库 schema 一致性

- **结论：通过（仅针对本轮索引/通知相关差异）**
  - PG 与 MySQL 均有 `notification(status, publish_at)` B-tree 索引：`schema.sql:83-84`、`schema-mysql.sql:92-94`。
  - 通知唯一键逻辑一致：PG `UNIQUE (user_id, event_key)`，MySQL 同列唯一；建表差异属于各库原生语法。
  - 本轮未做双实库结构对比和迁移实测，不能扩大结论到全库所有表。

## 4. 问题清单与复现思路（只记录，不修）

| # | 级别 | 问题 | 证据 | 复现思路 |
|---|---|---|---|---|
| C-1 | P0 | `publishOutbox()` 的 `UPDATE ... LIMIT 500` 是通用 SQL，PG 不支持；首轮报告却称 PG 方言未改。PG 到期通知发布会持续失败，通知保持 PENDING。 | `SweepService.java:161-167`；首轮报告“未改 PG 方言”声明。 | 在 PG 中直接执行 `UPDATE notification SET status='PUBLISHED' WHERE status='PENDING' AND publish_at <= now() LIMIT 500`，应报 `syntax error at or near "LIMIT"`。更贴近运行的方式：隔离 PG 库插入一条到期 PENDING 通知并启动 A 实例，观察 500ms 调度日志与通知状态。 |
| C-2 | P1 | 首轮测试覆盖声明夸大：42 个 `BuddyServiceSignupTest` 不能证明退出、放弃、取消、编辑、邀请响应、通知列表、完整通知矩阵均被测试覆盖。 | 首轮报告 `REPORT.md:35` 与测试类实际范围不一致。 | 逐个运行/统计测试方法引用的公共入口；应为 `signup` 及其内部分支，缺少上述入口的直接调用。 |
| C-3 | P1 | SDD 版本口径不一致：brief 称 v1.3，实际文件标称 v1.0。 | `17.docx` 提取文本内版本声明。 | 无需代码复现；需文档 owner 指认 v1.3 原件或修订 brief。 |
| C-4 | P3 | `listNotifications()` 注释仍写“controller 分页”，而实现已下沉 SQL 分页。 | `BuddyService.java:1565` 与 `1570-1587`。 | 代码阅读即可复现；不影响行为。 |
| C-5 | P2 | 第二轮阶段一清单大量项仍为 ☐/“待复核”，报告却只有“阶段一清单初稿 ☑”，无法据此验收已完成项。 | `ops/build-out-20261125/REPORT.md` 各表状态列与执行记录。 | 复核报告文件本身即可复现；后续应逐项改状态并附代码/接口/测试证据。 |

## 5. 验证证据

### 5.1 后端单元测试（fresh 复验）

命令：

```bash
JAVA_HOME=/home/hatch/workspace/.portable/jdk-17.0.21+9 \
/home/hatch/workspace/.portable/apache-maven-3.9.16/bin/mvn \
  -s /tmp/maven-settings.xml -o \
  -Dmaven.repo.local=/home/hatch/workspace/campus-buddy/.tmp-maven-repo \
  test
```

结果：

- `AuthServiceChangePasswordTest`：`1 run / 0 failures / 0 errors / 0 skipped`。
- `BuddyServiceSignupTest`：`42 run / 0 failures / 0 errors / 7 skipped`。
- 汇总：`43 run / 0 failures / 0 errors / 7 skipped`。
- Maven 输出：`BUILD SUCCESS`。
- 本轮未执行 package，也未部署。

### 5.2 未执行项与原因

- **实库写库验证未执行**：本线为只读审查；且 C-1 已静态定位 PG 语法缺陷，按“先复现后修复”与范围纪律只记录问题，不启动/修改数据库、不修复代码。
- **`/api/v1/demo/reset` 未调用**：遵守数据库最高优先级纪律。首轮 Python 验收脚本开头调用该入口，不能原样执行。
- **公网/服务器核对未执行**：brief 未授权部署或外部服务器操作。

## 6. 最终结论

- 第一轮：9 个文件中 8 个实现/迁移与报告主体相符；`SweepService.java` 的 PG 方言声明与代码实际不符，判定**有问题**；测试覆盖声明亦判定**有问题**。
- 第二轮：当前仅完成阶段一清单初稿；清单中的待复核项不能当作已完成项，判定**有问题**。
- 全局核心流程：报名、候补递补、通知矩阵、编辑/取消/下架、公开详情隐私与硬约束静态复核一致；但除 `signup` 相关单测外，缺少对应全链路测试证据。
- 单元测试 fresh 复验通过：`43 run / 0 failures / 0 errors / 7 skipped`，`BUILD SUCCESS`。
