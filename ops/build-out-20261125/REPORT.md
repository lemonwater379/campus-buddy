# P0/P1/P2 + SDD 承诺模块补齐报告（2026-11-25）

状态：**2026-11-26 本地收尾完成；PostgreSQL 实库验证因环境权限阻塞，未通过冒充**。清单全部已有明确结论；未部署、未推 GitHub、未调用重置接口。最终证据与限制见 §3、§5。

## 0. 执行范围与纪律

- 已完整读取：`AGENTS.md`、`ops/build-out-20261125/BRIEF.md`、`daily-simulation/REQUIREMENTS.md`、`RUNBOOK.md`、`DECISIONS.md`、`DUAL-DB.md`、`design-review-20261115/gap-report.md`、`ops/backend-opt-20261125/REPORT.md`。
- 三份设计基准定位：SRS v1.4 = `/home/hatch/workspace/user/files/_______________v1.4_0_8wul.docx`；SDD v1.3 = `/home/hatch/workspace/user/files/upload.docx`（封面与版本表均为 V1.3 / 2026-11-14；原报告误指 `17.docx`，该文件实际为 V1.0）；A 设计说明书 = `/home/hatch/workspace/user/files/实验项目-第13组-校园活动组队平台-设计说明书.docx`。SDD/A 已有可检索提取文本位于 `design-review-20261115/sdd-v1.3.txt`、`design-g13.txt`。
- 本轮只做本地实现与验证；不部署、不推 GitHub；不调用 `/api/v1/demo/reset`；不改版本号与 `CHANGELOG.md`。
- 首轮基线：后端 43 run / 0 failures / 0 errors / 7 skipped，jar SHA-256 `db83c81550a8de88cb0b5d3724f4021e80e6e59786844bfa96ca354deac90906`（见 `ops/backend-opt-20261125/REPORT.md`）。

## 1. 阶段一：清单

### 1.1 SRS v1.4 §3.2 的 41 项功能分配

> A 设计说明书 §1.2 与附录 B：验收 P0/P1 共 38 项（序号 1–36、40–41），P2 为序号 37–39；本轮用户指令覆盖 P2，因此全部纳入清单。

| 序号 | 模块 / 功能 | 优先级 | 分类 | 证据 / 待办 | 状态 |
|---|---|---:|---|---|---|
| 1 | 用户：注册/登录 | P0 | 已补齐并验证 | SRS §3.3.1.1、§7.1；注册 8–20 位含字母数字，错误附 password 字段；5 次失败锁 15 分钟；`RegistrationContractTest` 6 项 + `AuthServiceLoginPolicyTest` 锁定测试 + 无重置验收注册/登录通过；UI 沿用原错误横幅与焦点模式 | ☑ |
| 2 | 用户：个人信息 | P1 | 已实现并复核 | `/me/profile`；`frontend/src/App.vue` profile 表单 | ☑ |
| 3 | 用户：身份区分 | P0 | 已实现并复核 | 组织者按活动创建关系授权；admin 独立表/接口 | ☑ |
| 4 | 大厅：活动列表 | P0 | 已实现并复核 | `/activities` + `frontend` 大厅分页 | ☑ |
| 5 | 大厅：状态展示 | P0 | 已实现并复核 | 前端状态徽标与详情入口 | ☑ |
| 6 | 大厅：搜索 | P1 | 已实现并复核 | `/activities?` 搜索参数 | ☑ |
| 7 | 大厅：分类筛选 | P1 | 已实现并复核 | 固定类别筛选（不扩类别） | ☑ |
| 8 | 大厅：活动详情 | P0 | 已实现并复核 | `/activities/{id}`；不公开名单/联系方式 | ☑ |
| 9 | 发布：创建活动 | P0 | 已实现并复核 | `/activities` + 发布表单 | ☑ |
| 10 | 发布：人数上限 | P0 | 已实现并复核 | `activity.capacity` 与 R1 校验 | ☑ |
| 11 | 发布：活动时间 | P0 | 已实现并复核 | `deadline/start_time/end_time` | ☑ |
| 12 | 发布：活动地点 | P1/P0 字段 | 已实现并复核 | 不新增校区列，文本承载 | ☑ |
| 13 | 发布：参与条件 | P1 | 已实现并复核 | 不新增水平/费用列，文本承载 | ☑ |
| 14 | 管理：修改活动 | P1 | 已实现并复核 | `/activities/{id}/edit`、`reschedule`、`ActivityEditor.vue` | ☑ |
| 15 | 管理：取消活动 | P1 | 已实现并复核 | `/activities/{id}/cancel` | ☑ |
| 16 | 管理：查看报名人员 | P0 | 已实现并复核 | 组织者名单 `OrganizerRoster.vue`；仅组织者可见昵称 | ☑ |
| 17 | 报名：活动报名 | P0 | 已实现并复核 | `/activities/{id}/signup` | ☑ |
| 18 | 报名：防重复 | P0 | 已实现并复核 | participation 唯一约束与业务校验 | ☑ |
| 19 | 报名：防超员 | P0 | 已实现并复核 | R1：正式 + 未过期邀请 ≤ capacity | ☑ |
| 20 | 报名：取消报名 | P0 | 已实现并复核 | `/participations/{id}/withdraw` | ☑ |
| 21 | 候补：自动入队 | P0 | 已实现并复核 | 满员进 WAITING | ☑ |
| 22 | 候补：排序 | P0 | 已实现并复核 | 按 `created_at,id` 升序 | ☑ |
| 23 | 候补：自动递补 | P0 | 已实现并复核 | `SweepService`/promote | ☑ |
| 24 | 候补：限时确认 | P0 | 已实现并复核 | invitation expires_at | ☑ |
| 25 | 候补：超时顺延 | P0 | 已实现并复核 | `SweepService` | ☑ |
| 26 | 候补：主动放弃 | P1 | 已实现并复核 | `/participations/{id}/abandon` | ☑ |
| 27 | 我的：我报名的 | P0 | 已实现并复核 | `/my` 视图 | ☑ |
| 28 | 我的：我的候补 | P0 | 已实现并复核 | `/my` 视图 | ☑ |
| 29 | 我的：我发布的 | P0 | 已实现并复核 | `/my/organized` | ☑ |
| 30 | 我的历史 | P1 | 已实现并复核 | `/my` 历史视图 | ☑ |
| 31 | 通知：报名成功 | P1 | 已实现并复核 | 通知矩阵与发件箱 | ☑ |
| 32 | 通知：候补 | P1 | 已实现并复核 | 通知矩阵与发件箱 | ☑ |
| 33 | 通知：递补 | P0 | 已实现并复核 | 通知矩阵与发件箱 | ☑ |
| 34 | 通知：活动变更 | P1 | 已实现并复核 | 通知矩阵与发件箱 | ☑ |
| 35 | 通知：已读/未读 | P1 | 已实现并复核 | 单条 `/notifications/{id}/read` 与 read-all | ☑ |
| 36 | 反馈：自动完成 | P1 | 已实现并复核 | CEM08 实库验收结束/出勤定版状态推进通过 | ☑ |
| 37 | 反馈：简单评价 | P2 | 已实现并复核 | CEM08：1–5 分/500 字、7 日修改、资格/正文隐私/统计通过 | ☑ |
| 38 | 后台：用户管理 | P2 | 已实现并复核 | CEM09 69/69 覆盖任命/撤销、封禁/解封、恢复；浏览器工作台及失败处置按钮贯通，见 §3.1 | ☑ |
| 39 | 后台：活动管理 | P2 | 已实现并复核 | CEM09 未结束取消式下架、已结束只停展示、恢复后不恢复名额；失败取消按原决定重试 7/7，见 §3.1 | ☑ |
| 40 | 任务：状态自动更新 | P1 | 已实现并复核 | CEM08 实库结束状态及核对期届满定版通过 | ☑ |
| 41 | 任务：候补超时检查 | P0 | 已实现并复核 | `SweepService` | ☑ |

### 1.2 A 设计说明书承诺但缺口报告曾列为缺口

| # | 承诺 | 分类 | 现状证据 / 待办 | 状态 |
|---|---|---|---|---|
| A1 | `participation_events` 参与审计历史 | 已实现并复核 | 双库 schema + `/participations/{id}/events` | ☑ |
| A2 | `command_receipts` + `Idempotency-Key` | 已补齐并验证 | 业务与回执同一 Spring READ_COMMITTED 事务，锁占位防回收竞态；回执故障注入回滚、原键重试/重放、失败版本冲突重试 6 项通过；基线并发测试继续复验 | ☑ |
| A3 | 列表/我的活动/通知/名单统一分页 | 已实现并复核 | `test_api_contract` 实测大厅、我的、我发布、通知、组织者名单五类分页字段、数值与 ID 类型均通过 | ☑ |
| A4 | `Result{success,code,msg,data,serverTime}` 统一返回体 | 已补齐并验证 | `ApiSupportContractTest` 3/3：msg/message 兼容、上海 +08:00、嵌套/列表/大 ID 精度，数量与版本保留数值；实库协议随最终回归复核 | ☑ |
| A5 | `saveProfile` 资料修改 | 已实现并复核 | `/me/profile` | ☑ |
| A6 | 通知单条已读 | 已实现并复核 | `/notifications/{id}/read` | ☑ |
| A7 | `abandon` 与 `withdraw` 两个操作 | 已实现并复核 | 独立路由 | ☑ |

### 1.3 SDD v1.3 承诺模块

| 模块 | 规格摘要 | 分类 | 现状证据 / 待办 | 状态 |
|---|---|---|---|---|
| CEM-03 有据移出 | 组织者凭依据移出单个参与者，影响预览 + 二次确认 | 已补齐并验证 | API 验证权限/依据/释放名额/决定审计/重报限制；浏览器先红后绿补影响确认，取消不写、确认才释放，3/3 | ☑ |
| CEM-04 冲突确认 | 报名时间冲突检测与确认 | 已实现并复核 | `test_api_contract` 实测重叠首次 409、确认后报名、首尾相接不冲突，3 项通过 | ☑ |
| CEM-07 通知可靠性 | 业务同事务 outbox、扫描发布、唯一、退避 | B 库已验证；A 库实测阻塞 | `test_outbox_contract` 9/9；MySQL 迁移连续两次及恢复计数通过；PG 迁移文件已交付，当前环境不能运行 PG，见 §5 | ☑ |
| CEM-08 出勤与反馈 | 签到码、签到、资格快照、24h 核对、事实版本、评价 | 已实现并复核 | 本程无重置 `test_cem08.py` 51/51，签到码轮换/幂等限频、权限/版本/定版及评价完整流程通过；浏览器定向范围见 §3.1 | ☑ |
| CEM-09 平台治理 | 管理员、封禁、下架、举报、申诉、恢复、审计、期限 | 已实现并复核 | 历史副本 69/69；失败恢复 7/7；工作日期限/延期/到期复核 8/8；受限会话实际 12/12；后台浏览器实点通过 | ☑ |
| CEM-10 信用 | 初始 100、事实流水、7 日结算、30 日 3 缺席审查、个人查询 | 已实现并复核 | 历史副本 30/30；到场 +2/缺席 -10/零分值、上下限、事实顺序、防重、分页/隐私、审查去重、更正重算历史通过；首发时钟故障注入通过 | ☑ |
| §6.12 API 约定 | `/api/v1`、字符串 ID、分页、serverTime/traceId、fieldErrors、幂等、乐观锁 | 本清单核心协议已实测通过 | `test_api_contract` 20/20（含 CEM03/04）：成功/失败封装、上海偏移、五类分页、实库超 JS 安全整数 ID、幂等重放/异内容冲突、过期版本 409、GET 不改参与事实；原子性故障注入 6/6 | ☑ |

### 1.4 冲突 / 不做项

| 项 | 冲突或裁定出处 | 处理 |
|---|---|---|
| 扩充类别（篮球、跑步、语言交流等） | `REQUIREMENTS.md` 硬约束 1；SRS §3.3.2.2；A 设计 §1.2 | 跳过；仅保留既成事实 `OTHER`，不新增类别 |
| 新增校区、水平、费用、重复、面向范围等字段 | `REQUIREMENTS.md` 硬约束 6；SRS §3.4.1.2；A 设计 §3.1.2 | 跳过；仅用现有文本字段/提示承载 |
| 公开详情展示参与者名单或联系方式 | `REQUIREMENTS.md` 硬约束 3；SRS §3.3.1.3、§3.3.2.2 | 跳过；名单只给组织者，联系方式不公开 |
| 组织者不能报名或免占名额 | `REQUIREMENTS.md` 硬约束 2；SRS §3.3.3.1 | 跳过；组织者报名必须自行报名且占名额 |
| 未登录开放完整大厅/详情 | 用户 2026-11-10 亲定“未登录只见登录页”；`DECISIONS.md` 2026-11-13 ① | 跳过；保留登录页仅标题/人数/开始时间预览 |
| 注册密码与登录锁定 | SRS §7.1；`DECISIONS.md` 2026-11-20 ⑪ 为 PM 缓办，非硬约束 | 原报告跳过有误；按 BRIEF 用户指令纳入。种子密码保留，验收注册样本使用合规密码；同时核对 5 次失败锁 15 分钟 |
| 受限账号登录后的受限会话页 | SDD v1.3 §6.2、§6.7、§6.10；`DECISIONS.md` 2026-11-20 ⑫ 为 PM 缓办 | 原报告跳过有误；按 BRIEF 纳入，限制为本人决定/救济/恢复，普通业务必须拒绝 |
| 站外推送 / 群聊 / 周期活动 / 类别二级标签等 | `DECISIONS.md` 多次裁定；多数还触碰硬约束 | 跳过，不在本轮授权范围 |

### 1.5 阶段二队列（按优先级）

1. 逐项复核 SRS 1–41，将“待复核”改为“已实现/未实现”，并补证据。
2. 对未实现项按 P0 → P1 → P2 → SDD 模块实现；每项先复现/建立验收测试。
3. 数据库结构改动前建立隔离库快照；迁移保持 PG/MySQL 双份、幂等。
4. 单元测试 + 前端构建 + 可用的隔离库烟测；PG 环境若仍无法初始化则如实记录。

## 2. 阶段二执行记录

| 时间 | 项目 | 文档依据 | 实现/验证结果 | 状态 |
|---|---|---|---|---|
| 2026-11-25 | 阶段一清单 | BRIEF 阶段一 | 初稿已写入本报告 | ☑ |
| 2026-11-25 | 当前基线复核 | BRIEF 阶段二、RUNBOOK 构建配方 | 复跑离线 Maven test：43 run / 0 failures / 0 errors / 7 skipped，`BUILD SUCCESS`；jar SHA-256 `db83c81550a8de88cb0b5d3724f4021e80e6e59786844bfa96ca354deac90906` | ☑ |
| 2026-11-25 | 无重置验收副本（B 库） | BRIEF 双库测试；历史 tests/test_api、test_full_flow、test_audit | 隔离 MySQL 空库以 schema+seed 初始化，未调用 `/demo/reset`；实跑 `test_api` 49/49、`test_audit` 15/15；`test_full_flow` 副本 14/16，2 项失败归因为副本兼容缺陷（未从 `/my` 合并状态导致 `my_status=None`，非产品问题） | ☑ |
| 2026-11-26 | 断点：无重置全流程复跑 | BRIEF；SRS §3.3.5–6 | 本轮亲自执行 `bash ops/build-out-20261125/acceptance/run_isolated_mysql.sh`，退出 0；api 49/49、full_flow 16/16、audit 14/14，共 79/79；A9 必须调用禁用重置入口，明确排除 1 项，不冒称 80/80。临时 3308/8082 已清理。完整输出 `/tmp/campus-buildout-baseline.log` | ☑ |
| 2026-11-26 | 文档口径复核 | BRIEF 阶段一优先级 | 纠正 SDD 原件路径；已先报告 PM 缓办与本轮用户指令冲突并纳入两项。RUNBOOK 种子 21 用户与当前实现含 2 管理员共 23 用户的偏差沿用 D 线显式记录。目录无 `.git`，按本地工作副本处理，不提交、不推送 | ☑ |
| 2026-11-26 | P0-1 注册密码 / 登录锁定 | SRS §3.3.1.1、§7.1 | 先测得到 4 个弱/越界密码被错误接受（HTTP 200）与锁定提示 10 分钟；修后单元套件 50 run / 0 failures / 0 errors / 7 skipped，前端 Vite 构建通过。注册 UI 同步硬校验、8–20 文案；种子登录凭据保留。无重置验收副本注册样本改用合规密码，原 `tests/` 未改；79/79 复验退出 0（`/tmp/campus-buildout-auth-integration.log`） | ☑ |
| 2026-11-26 | SRS 补充验收 | §3.3.1–8；A §4 | `test_srs_contract.py` 在已快照的隔离 MySQL 实跑通过：字段非法值拒绝、组织者自行报名、名单/联系隐私、资料保存、搜索+类别、分页、四视图、编辑越权/版本冲突、变更通知、取消及历史。只增加独立测试账号，不调用重置 | ☑ |
| 2026-11-26 | A2 原子性缺口复现 | SDD v1.3 §6.12；A §3.2.7 | 回执故障红测及事务修复见后行；本程同一触发器 6/6 复验通过，持久证据 `evidence/finish-contracts/test_idempotency_atomicity.log` | ☑ |
| 2026-11-26 | P1 自动推进 / P2 评价 / CEM08 | SRS 36、37、40；SDD §6.9 | 隔离无重置 CEM08 51/51，退出 0；测后恢复快照，全表计数一致（23/4/11/0/0/0）；`/tmp/campus-buildout-cem08.log`。测试专用签到窗口/核对期缩短，不改变生产默认值。测试运行旧 jar，不作为新幂等修复证据 | ☑ |
| 2026-11-26 | A2 原子性修复复验 | SDD §6.12；A §3.2.7 | 新 jar `63e677816afc1a1520c136acc45d6c48ecb555fd0c724d5cd91aa9fa4ba09cc7` 实跑原触发器复现：500 时业务 0 条；删除故障后原键重试且仅 1 条；409 不变形且失败键可纠正重试，6/6。`/tmp/campus-buildout-atomic-governance-credit.log`，该隔离批次尚在继续 | ☑ |
| 2026-11-26 | 受限会话补齐 | SDD §6.2、§6.7、§6.10 | 持久会话 + OncePerRequestFilter 门禁和本人对象授权；本程隔离 MySQL 实际 12/12、浏览器登录/本人申诉/恢复/三档刷新及不请求受限业务验证通过，日志见 §3.1 | ☑ |
| 2026-11-26 | A4 / §6.12 协议缺口 | A §4；SDD §6.12 | 原测试复现缺 msg/时间偏移/嵌套 ID；已采用 message 兼容别名、JDK OffsetDateTime 上海时区、递归 ID 转换；最终单元测试 3/3，实库协议通过，见 §3.1 | ☑ |
| 2026-11-26 | CEM07 文档偏差登记 | SDD §6.8 | 原提前启钟与缺退避已修；本程故障注入 9/9、MySQL 幂等迁移通过；PG 运行环境阻塞单列 §5，不以 B 库结果代替 A 库 | ☑ |
| 2026-11-26 | A4 协议补齐复验 | A §4；SDD §6.12 | 同一 3 项协议测试修后全绿，`/tmp/campus-buildout-protocol-green.log`；不变更存储的上海墙钟，只让 serverTime 带明确偏移 | ☑ |
| 2026-11-26 | 幂等并发 / CEM10 初验 | BRIEF；SDD §6.11–12 | 原子性 6 项 + 既有无重置 79/79 + 信用 30/30 通过；全表恢复一致。CEM09 停在历史副本误用管理员密码（种子明确与演示账号同口径），已纠正副本，待复跑；不算产品失败或通过。批次日志 `/tmp/campus-buildout-atomic-governance-credit.log` | ☑ |
| 2026-11-26 | CEM07 实库复现 / CEM10 时钟偏差 | SDD §6.8、§6.11 | 提前起算红测后统一首次可查询时钟；CEM09 副本改为期内申诉，CEM10 独立验证已结算更正重算。本程原故障注入、CEM09 69/69、CEM10 30/30 全部通过；原快照 SHA 记录保留在上一程日志，持久新证据见 §3.1 | ☑ |
| 2026-11-26 | CEM07 / CEM10 首发时钟复验 | SDD §6.8、§6.11 | `test_outbox_contract` 9 项通过：未发不启钟/不结算、发布与修订同步回滚、持久退避、不阻塞正常消息、重发不延长、到期才结算、业务不重做；`/tmp/campus-buildout-reliability-relief.log`。保留数据库 outbox，采用现有 Spring TransactionTemplate 与逐条重试，不引入外部 MQ；MySQL 5 个新列来自新库 schema，迁移幂等另验 | ☑ |
| 2026-11-26 | 受限管理员附件越权复现 | SDD §6.2、§6.10 | EvidenceService 已排除 active ban；本程同一 `test_restricted_session` 实际 12 项全部通过，包含受限管理员读取他案及下载他人附件的拒绝 | ☑ |
| 2026-11-26 | 受限会话 / 迁移复验 | SDD §6.2、§6.10；BRIEF 数据库纪律 | `test_restricted_session` 全部 13 项通过（含五方法 × 八业务路径、本人申诉、受限管理员对象/附件权限、救济复用、服务端登出与解封）；MySQL 迁移在独立探针库先移除新列，再连续执行两次通过，恢复原快照全表计数 0 一致。`/tmp/campus-buildout-modules-final.log`；主隔离批次尚在跑 CEM10 | ☑ |
| 2026-11-26 | 密码全流程统一 | SRS §7.1；SDD §6.2 | 两项测试实际复现改密/找回允许 21 位（期望拒绝但未抛异常）；统一 PasswordPolicy 覆盖注册/改密/恢复，默认 8–20；保留既有种子改密豁免。公开无敏感策略端点供 UI 同步参数；长度、失败阈值/锁定、会话参数支持 JVM 配置。修后 8 项密码测试通过（`/tmp/campus-buildout-password-update-green.log`）；最终浏览器与全套待跑 | ☑ |
| 2026-11-26 | 治理逐项失败恢复缺口 | SDD §6.10；§6.12 | 原触发器红测已在 `codex-run6-devroute.log:30793` 核对：封禁返回 500。上一程已实现 Spring NESTED/保存点隔离、原决定重试入口及管理 UI；本程同一 `test_governance_recovery.py` 7/7 通过（封禁/下架失败持久化、故障未解除仍失败、解除后恢复、不重做完成项、越权拒绝），runner 退出 0。持久证据 `evidence/finish-governance-run.log` 与 `finish-governance/`；恢复全部表计数一致，核心 23/4/11/0/0/0 | ☑ |

## 3. 验证结果

- 收尾开局证据核对：源码已有治理 `/admin/decisions/{id}/retry`、保存点隔离与前端失败重试入口，故不重复实现；报告所引 `/tmp/campus-buildout-*.log` 在当前环境均已不存在，不能据此直接认定复验通过。本程沿用原验收副本，新增可选 `ACCEPTANCE_EVIDENCE_DIR` 留存脱敏日志、快照及恢复计数到项目 `evidence/`；既有 A/B 数据目录均不启动、不写入。
- CEM03 收尾发现文档↔实现偏差：移出原因 prompt 后直接请求，没有 §6.4 要求的影响预览/二次确认。先在浏览器实点复现（`evidence/removal-red.log`，退出 1，断言缺确认），再沿用现有原生 confirm 模式补充原因、正式/预留名额释放或候补退出、递补通知和不可自动恢复说明；不新增组件或后端接口。首次脚本误停在默认“已报名”页签，定位后改点“我发布”，该次选择器失败不作为产品红测。

- 2026-11-25，`JAVA_HOME=/home/hatch/workspace/.portable/jdk-17.0.21+9 PATH=$JAVA_HOME/bin:$PATH /home/hatch/workspace/.portable/apache-maven-3.9.16/bin/mvn -s /tmp/maven-settings.xml -Dmaven.repo.local=.tmp-maven-repo -f backend/pom.xml test`：43 run / 0 failures / 0 errors / 7 skipped，`BUILD SUCCESS`。
- 2026-11-25，隔离 MySQL 验收（`ops/build-out-20261125/acceptance/run_isolated_mysql.sh`）：`test_api=0`、`test_audit=0`、`test_full_flow=1`；日志显示 `test_api` 49/49 PASS、`test_audit` 14/15 显示但失败 0（脚本汇总口径为 15 项），`test_full_flow` 前两项失败为副本缺陷。
- 2026-11-25，验收环境隔离证据：MySQL 数据目录仅 `/tmp/campus-buddy-acceptance-mysql/data`，应用仅 8082，未触碰既有 A/B 数据目录；测后脚本 shutdown 并清理 `/tmp/campus-buddy-acceptance-mysql`。

### 3.1 BRIEF-FINISH 最终实测（2026-11-26）

下列路径均相对 `ops/build-out-20261125/`。先前执行记录里的 `/tmp` 日志描述原时点；本表是最终结论。每个失败补验批次均已恢复快照，不复跑已经成功的 79/79、51/51、69/69、30/30。

| 验证 | 实际结果 | 退出码 | 持久日志 |
|---|---|---:|---|
| Maven 全套单元测试 | 58 run / 0 failures / 0 errors / 7 skipped；7 条为既有不可行路径 @Disabled，51 条实际执行成功 | 0 | `evidence/finish-build/unit.log`、`unit.exit` |
| 最终前端 Vite 构建 | 1734 modules；最终应用 `index-yl0_MIsh.js`，构建成功 | 0 | `evidence/finish-build/vite.log`、`vite.exit` |
| 无重置 test_api | 49/49 | 0 | `evidence/finish-final/test_api.log` |
| 无重置 test_full_flow | 16/16 | 0 | `evidence/finish-final/test_full_flow.log` |
| 无重置 test_audit | 14/14；A9 调重置的原测试明确排除，不计入分母 | 0 | `evidence/finish-final/test_audit.log` |
| 无重置验收合计 | **79/79** | 三套均 0 | `evidence/finish-final-run.log` |
| CEM08 全套 | **51/51**，签到/核对/事实版本/评价 | 0 | `evidence/finish-final/test_cem08.log` |
| CEM09 已纠正历史副本 | **69/69**，管理员、封禁/解封、活动下架/恢复、举报、独立申诉、信用审查消费、密码找回/封禁复核、审计 | 0 | `evidence/finish-final/test_cem09.log` |
| CEM10 历史副本 | **30/30**，分值/时序/钳制、防重、分页/隐私、审查去重、已结算事实更正重算 | 0 | `evidence/finish-final/test_cem10.log` |
| 治理逐项失败恢复 | 7/7；原触发器测试，封禁与下架均验证 | 0 | `evidence/finish-governance/test_governance_recovery.log`、`finish-governance-run.log` |
| SRS 补充端到端契约 | 23/23 | 0 | `evidence/finish-contracts/test_srs_contract.log` |
| 幂等原子性故障注入 | 6/6 | 0 | `evidence/finish-contracts/test_idempotency_atomicity.log` |
| 通知/救济/结算首发时钟故障注入 | 9/9 | 0 | `evidence/finish-contracts/test_outbox_contract.log` |
| 受限会话及对象/证据权限 | **12/12** PASS 行（另含 5 方法 × 8 路径循环）；原报告 13 为汇总误差，本表纠正 | 0 | `evidence/finish-contracts/test_restricted_session.log` |
| MySQL 增量迁移 | 两次执行幂等 + 恢复原快照全表计数，2/2 | 0 | `evidence/finish-contracts/test_schema_migration.log` |
| §6.12 + CEM03/04 实库契约 | 20/20；含五类分页、大于 JS 安全整数 ID、成功/失败时间与追踪、幂等、版本、冲突与移出 | 0 | `evidence/finish-contracts/test_api_contract.log` |
| 治理期限/延期/到期复核 | 8/8；2/5 工作日、周末、累计延期、通知、逾期保留待办、到期封禁 1 工作日复核 | 0 | `evidence/finish-browser/test_governance_deadlines.log` |
| 最终真实浏览器 | 13/13；资料保存、服务端登出、受限登录/申诉/恢复/刷新、360/768/1366 无横向溢出、后台原决定重试、有据移出二次确认；捕获的 JS 异常为 0 | 0 | `evidence/finish-browser-final/test_browser.log`、`finish-browser-final-run.log`、`finish-browser-final.exit` |
| PostgreSQL 实库 | initdb 拒绝 root；runuser 无法设置组；未启动数据库 | initdb=1、runuser=1 | `evidence/finish-build/pg-probe.log` |

**批次退出码如实记录**：`finish-final.exit=1` 的原因是上述六套主回归均已通过后，新增契约样本试图修改已有活动主键被审计外键拒绝，随后浏览器文本精确匹配误含关闭按钮；`finish-contracts.exit=1` 是浏览器监听误将登录前公开预览计入受限登录请求；`finish-browser.exit=1` 是复用测试时嵌套 Playwright Sync 上下文。均为验收脚本问题，已按各自原失败路径修正：大 ID 改独立 INSERT 样本，提示条定位容器，受限请求只统计带 Authorization 的请求，移出测试在原 Playwright 上下文退出后运行。最终协议 20/20 与浏览器批次退出 0；保留所有失败日志，不将中途批次冒称全绿。移出确认的产品缺陷另有 `evidence/removal-red.log`，最终绿色证据为 `finish-browser-final/test_browser.log` 末三项。

**成熟方案取舍**：后端沿用 Spring `TransactionTemplate`、`DataSourceTransactionManager`、NESTED 保存点及数据库 outbox；无需新 MQ 或第二套事务框架。密码沿用统一 `PasswordPolicy` 与配置项。UI 沿用现有 Vue 组件、管理台重试按钮及原生 prompt/confirm，未引入新组件库。验收沿用现有 Python urllib、MySQL 客户端与 Playwright；浏览器 MCP 未暴露，使用现有 Playwright 环境。治理工作日沿用 DECISIONS 2026-11-20 ⑨ 的周一至周五口径，未新建节假日日历。

**本地打包一致性**：收尾发现 `backend/src/main/resources/static` 仍是旧前端。已先备份旧 assets 到 `/tmp/campus-finish-static-assets-before`，按既有构建配方同步 Vite dist 并重新 Maven package；无服务器操作。最终 jar 为 `backend/target/campus-buddy-1.1.1.jar`，SHA256 `c8501e352d3d64e15043f8b17e2da0e01fa09bc1e585a1b8a8b6ce2e32b6581b`。zip 内容逐项核对：38 个 Java 类与 79/51/69/30 全回归产物完全一致，依赖也完全一致；jar 内全部 static 文件与最终 Vite dist 内容一致。证据 `evidence/finish-build/artifact-verification.json`。因此无需为纯前端确认框重复运行已经通过的后端长回归。

### 3.2 快照、恢复、隔离与实况

- 所有写入仅在新建隔离 MySQL `127.0.0.1:3308` / 应用 `8082` / 数据目录 `/tmp/campus-buddy-acceptance-mysql/data`。既有 A/B 数据目录未启动、未修改。
- 各批次播种后、验收写入前生成 `before.sql` 与 `all-before.txt`。主回归快照 SHA256 为 `8b548bc604c3ffa3ce72e6c411a2cdf9ed3b8832eec13065a7ca98fdb9675282`；最后浏览器批次快照 SHA256 为 `946bdd67248d748e089b0feeaeda58c059d56598400b009fb78d52ffb74127dc`。文件分别保存在 `evidence/finish-final/`、`evidence/finish-browser-final/`；其余批次也在同名 evidence 目录留存。
- 每批测后先停应用，再 DROP/CREATE 隔离库并导入该批快照，比较全部 **27 张表** 的 `all-before.txt` 与 `all-restored.txt`；全部一致，日志均有 `restore_all_table_counts=matched`。核心计数均恢复至 **23 用户 / 4 活动 / 11 参与 / 0 邀请 / 0 通知 / 0 留言**。迁移探针库另行恢复并核对全部表为 0 后删除。
- 最终端口实况已核对：3308、8082、4173 均已关闭，临时隔离数据目录清理完成。持久 evidence 保留快照、脱敏日志、计数与 jar 摘要，避免再依赖易失 `/tmp` 日志。
- 截图已检查：`evidence/restricted-360.png`、`restricted-768.png`、`restricted-1366.png`、`admin-recovery-1366.png`、`removal-confirmed-1366.png`。浏览器定向覆盖本程 UI 改动；51/69/30 指接口/实库验收数量，不是同数量浏览器用例。

## 4. 改动文件总清单

以下覆盖主 BRIEF 开始至本次 FINISH 的累计实际源码改动，依据执行日志中的补丁记录与当前文件时间/内容交叉核对。本目录没有 `.git`，不伪造 git diff。既有只读 brief、原始 `tests/`、版本号和 CHANGELOG 均未改。

### backend

- `backend/src/main/java/com/campusbuddy/config/SchemaReadinessChecker.java`
- `backend/src/main/java/com/campusbuddy/controller/ApiSupport.java`
- `backend/src/main/java/com/campusbuddy/controller/ApiV1Controller.java`
- `backend/src/main/java/com/campusbuddy/controller/RestrictedAccountFilter.java`
- `backend/src/main/java/com/campusbuddy/service/AttendanceService.java`
- `backend/src/main/java/com/campusbuddy/service/AuthService.java`
- `backend/src/main/java/com/campusbuddy/service/BuddyService.java`
- `backend/src/main/java/com/campusbuddy/service/CreditService.java`
- `backend/src/main/java/com/campusbuddy/service/EvidenceService.java`
- `backend/src/main/java/com/campusbuddy/service/GovernanceService.java`
- `backend/src/main/java/com/campusbuddy/service/IdempotencyService.java`
- `backend/src/main/java/com/campusbuddy/service/OutboxPublisher.java`（新增）
- `backend/src/main/java/com/campusbuddy/service/PasswordPolicy.java`（新增）
- `backend/src/main/java/com/campusbuddy/service/SweepService.java`
- `backend/src/main/resources/schema.sql`
- `backend/src/main/resources/schema-mysql.sql`
- `backend/src/test/java/com/campusbuddy/controller/RegistrationContractTest.java`（新增）
- `backend/src/test/java/com/campusbuddy/controller/RestrictedAccountFilterTest.java`（新增）
- `backend/src/test/java/com/campusbuddy/controller/ApiSupportContractTest.java`（新增）
- `backend/src/test/java/com/campusbuddy/service/AuthServiceLoginPolicyTest.java`（新增）
- `backend/src/test/java/com/campusbuddy/service/PasswordUpdatePolicyTest.java`（新增）
- 生成静态文件：`backend/src/main/resources/static/index.html`；新增 `static/assets/index-yl0_MIsh.js`、`static/assets/index-DEPVW7io.css`、`static/assets/vendor-Iwy7w2vB.js`（后三项均相对 `backend/src/main/resources/`）。替换并删除旧 `static/assets/index-CwEBPCs6.js`、`static/assets/index-y3FyfBaE.css`、`static/assets/vendor-DlCCThjh.js`；其他静态文件内容未变。
- 生成构建产物 `backend/target/campus-buddy-1.1.1.jar` 及编译/测试输出；源码清单不把 Maven 缓存和逐个 target 文件冒充人工改动。

### frontend

- `frontend/src/App.vue`（密码策略/受限会话、治理重试；本程补移出影响确认）
- `frontend/src/components/RestrictedAccount.vue`（新增本人受限状态/申诉/恢复页）
- 生成 `frontend/dist/`；具体文件及 SHA256 见 `evidence/finish-build/artifact-verification.json` 的 `frontend_files`。

### ops

- `ops/build-out-20261125/REPORT.md`
- `ops/build-out-20261125/acceptance/run_isolated_mysql.sh`
- `ops/build-out-20261125/acceptance/http_contract.py`
- `ops/build-out-20261125/acceptance/redact_log.py`
- `ops/build-out-20261125/acceptance/test_api.py`
- `ops/build-out-20261125/acceptance/test_full_flow.py`
- `ops/build-out-20261125/acceptance/test_audit.py`
- `ops/build-out-20261125/acceptance/test_cem08.py`
- `ops/build-out-20261125/acceptance/test_cem09.py`
- `ops/build-out-20261125/acceptance/test_cem10.py`
- `ops/build-out-20261125/acceptance/test_srs_contract.py`
- `ops/build-out-20261125/acceptance/test_idempotency_atomicity.py`
- `ops/build-out-20261125/acceptance/test_outbox_contract.py`
- `ops/build-out-20261125/acceptance/test_restricted_session.py`
- `ops/build-out-20261125/acceptance/test_schema_migration.py`
- `ops/build-out-20261125/acceptance/test_governance_recovery.py`
- `ops/build-out-20261125/acceptance/test_browser.py`
- `ops/build-out-20261125/acceptance/test_api_contract.py`（本程新增）
- `ops/build-out-20261125/acceptance/test_browser_removal.py`（本程新增）
- `ops/build-out-20261125/acceptance/test_governance_deadlines.py`（本程新增）
- `ops/build-out-20261125/migrations/002-outbox-reliability-mysql.sql`
- `ops/build-out-20261125/migrations/002-outbox-reliability-pg.sql`
- 前序独立执行线报告：`REPORT-B-pgtest.md`、`REPORT-C-review.md`、`REPORT-D-acceptance.md`、`REPORT-FIX1.md`（均相对 `ops/build-out-20261125/`，本程只读核对）；这些报告的旧结论以本报告最终实测为准。
- 证据产物：`evidence/finish-build/`、`finish-governance/`、`finish-final/`、`finish-contracts/`、`finish-browser/`、`finish-browser-final/` 的日志/快照/计数/摘要，同名顶层 `*-run.log` 与退出码 `.exit`；找回的 `evidence/governance-red-recovered.log`、移出 `removal-red.log` / `removal-green.log`、上述五张截图。`removal-green.log` 是中途脚本提示条定位失败，最终绿色结论以 `finish-browser-final/test_browser.log` 为准。

## 5. 最终状态与未执行项

- **已完成**：治理逐项失败恢复的原触发器复验及工作台实点；CEM09 历史副本明确 69/69；CEM10 30/30；§6.12 清单核心协议实测；CEM03 二次确认先红后绿；CEM04 冲突分支；Maven 全套、Vite、79/79、CEM08 51/51；受限权限、通知时钟、原子性、MySQL 幂等迁移；隔离库全部恢复计数一致；源码与最终本地 jar/前端资源一致性；所有清单空框清零。
- **未执行——PG 实库全回归、PG 迁移幂等与执行计划复验**：真实环境 `initdb` 拒绝 root，`runuser` 无法设置组（均退出 1）。已交付 PG schema/迁移与保留此前双库 SQL 修复，但不能声称 PG 实测通过；需要具备非 root 身份的运行环境才能完成。证据 `evidence/finish-build/pg-probe.log`。
- **明确排除——原 audit A9**：该项必须调用 `/api/v1/demo/reset`，与 brief 禁令冲突；保留 79/79 口径，不报 80/80。未触碰原 `tests/` 资产。
- **既有跳过——7 条单元测试路径**：`BuddyServiceSignupTest` 的 P16–P22 已标为不可行路径（前置条件互相矛盾），本轮未改；58 是 run 总数，实际执行 51，不能称 58 条全部执行。
- **按授权未执行——部署、GitHub 推送、版本登记与 CHANGELOG**：本 brief 明令不做。服务器及外部持久状态无变更；本地 jar 已具体可复核，未触发部署审批。
- **保持的冲突/范围项**：§1.4 已逐项列明的固定类别、非文档字段、公开名单/联系方式、组织者规则、游客完整大厅、站外推送等均不做。上海墙钟存储继续服从用户决定；业务日期字段不据 SDD 的 UTC 文字重新迁移，统一响应 `serverTime` 已带 `+08:00`。工作日日历未建模法定节假日，沿用用户授权的既定口径。
