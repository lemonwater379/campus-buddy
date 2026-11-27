# GitHub 待推文件清单（v1.1.1 以来）

目标：`lemonwater379/campus-buddy` 的 `main` 分支。整理日期：2026-11-27。大小单位：字节（B）。

## 范围与依据

- 先读取 `daily-simulation/pending-sync-paths.txt`（NUL 分隔，共 10 条），保留其中尚待同步的 v1.1.1 修复代码、文档和脚本；与后续三轮记录取并集，按仓库相对路径去重。
- 第一轮：`ops/backend-opt-20261125/REPORT.md` 的“改动文件总清单”及本轮补丁记录。
- 第二轮：`ops/build-out-20261125/REPORT.md` 的累计改动清单、`REPORT-FIX1.md` 及各执行线补丁记录；同时核对 `acceptance/` 脚本、`migrations/` SQL 和本轮 BRIEF/REPORT 文档。
- 第三轮：`ops/release-20261127/REPORT.md`、本轮 BRIEF 文档与补丁记录；版本变更核实涉及 `backend/pom.xml`、`frontend/package.json`、`frontend/src/App.vue`、`CHANGELOG.md`。
- 本清单自身也是新增文本文件，纳入下方路径、大小与末尾合计。

沿用 `daily-simulation/DECISIONS.md` 的 2026-11-06 推送内容规则及 `.gitignore`：只列代码、测试、迁移和项目文档等 UTF-8 文本；排除任意 `runs/`、截图、日志、jar、二进制、依赖目录及 `target/`、`dist/`、后端 `static/` 构建产物。三轮 `evidence/` 下的运行输出、数据库快照、构建摘要等验收证据不作为源码或文档推送；`acceptance/redact_log.py` 是测试辅助源码，保留。日志只作为本地改动记录读取，不进入待推清单；仓库外临时文件不纳入。

核对方法采用 Python 标准库解析 NUL 清单、合并去重，并逐个读取文件核对 UTF-8、无 NUL 字节与实际字节数，无新增依赖。当前工作副本无 `.git`，因此本表是指定本地记录的累计清单，未声称已与远端逐文件比较。发布报告“改动文件”仍写“待执行”，故第三轮以实际补丁路径和磁盘内容补核；本次不修订原报告，也不据此确认部署状态。

## 待推文件

以下每行一个仓库相对路径及当前磁盘大小，按路径排序。

```text
CHANGELOG.md	12716 B
backend/pom.xml	2522 B
backend/src/main/java/com/campusbuddy/config/SchemaReadinessChecker.java	11188 B
backend/src/main/java/com/campusbuddy/controller/ApiSupport.java	7149 B
backend/src/main/java/com/campusbuddy/controller/ApiV1Controller.java	100043 B
backend/src/main/java/com/campusbuddy/controller/RestrictedAccountFilter.java	2555 B
backend/src/main/java/com/campusbuddy/service/AttendanceService.java	43105 B
backend/src/main/java/com/campusbuddy/service/AuthService.java	16651 B
backend/src/main/java/com/campusbuddy/service/BuddyService.java	108022 B
backend/src/main/java/com/campusbuddy/service/CreditService.java	23807 B
backend/src/main/java/com/campusbuddy/service/EvidenceService.java	10491 B
backend/src/main/java/com/campusbuddy/service/GovernanceService.java	119410 B
backend/src/main/java/com/campusbuddy/service/IdempotencyService.java	14909 B
backend/src/main/java/com/campusbuddy/service/OutboxPublisher.java	5805 B
backend/src/main/java/com/campusbuddy/service/PasswordPolicy.java	927 B
backend/src/main/java/com/campusbuddy/service/SweepService.java	8979 B
backend/src/main/resources/db/migrations/20261125-001-notification-publish-index-mysql.sql	759 B
backend/src/main/resources/db/migrations/20261125-001-notification-publish-index.sql	215 B
backend/src/main/resources/schema-mysql.sql	29513 B
backend/src/main/resources/schema.sql	22060 B
backend/src/test/java/com/campusbuddy/controller/ApiSupportContractTest.java	1860 B
backend/src/test/java/com/campusbuddy/controller/RegistrationContractTest.java	2673 B
backend/src/test/java/com/campusbuddy/controller/RestrictedAccountFilterTest.java	3268 B
backend/src/test/java/com/campusbuddy/service/AuthServiceChangePasswordTest.java	2333 B
backend/src/test/java/com/campusbuddy/service/AuthServiceLoginPolicyTest.java	2778 B
backend/src/test/java/com/campusbuddy/service/PasswordUpdatePolicyTest.java	2679 B
frontend/package.json	364 B
frontend/src/App.vue	322821 B
frontend/src/components/RestrictedAccount.vue	5269 B
ops/backend-opt-20261125/BRIEF.md	3187 B
ops/backend-opt-20261125/REPORT.md	10980 B
ops/build-out-20261125/BRIEF-B-pgtest.md	1229 B
ops/build-out-20261125/BRIEF-C-review.md	1212 B
ops/build-out-20261125/BRIEF-D-acceptance.md	1090 B
ops/build-out-20261125/BRIEF-FINISH.md	1321 B
ops/build-out-20261125/BRIEF-FIX1-sweep-pg.md	1684 B
ops/build-out-20261125/BRIEF.md	3556 B
ops/build-out-20261125/REPORT-B-pgtest.md	6731 B
ops/build-out-20261125/REPORT-C-review.md	14271 B
ops/build-out-20261125/REPORT-D-acceptance.md	5175 B
ops/build-out-20261125/REPORT-FIX1.md	7993 B
ops/build-out-20261125/REPORT.md	34528 B
ops/build-out-20261125/acceptance/http_contract.py	1558 B
ops/build-out-20261125/acceptance/redact_log.py	295 B
ops/build-out-20261125/acceptance/run_isolated_mysql.sh	7131 B
ops/build-out-20261125/acceptance/test_api.py	24557 B
ops/build-out-20261125/acceptance/test_api_contract.py	7223 B
ops/build-out-20261125/acceptance/test_audit.py	10500 B
ops/build-out-20261125/acceptance/test_browser.py	7737 B
ops/build-out-20261125/acceptance/test_browser_removal.py	3110 B
ops/build-out-20261125/acceptance/test_cem08.py	18342 B
ops/build-out-20261125/acceptance/test_cem09.py	29783 B
ops/build-out-20261125/acceptance/test_cem10.py	17101 B
ops/build-out-20261125/acceptance/test_full_flow.py	7000 B
ops/build-out-20261125/acceptance/test_governance_deadlines.py	3608 B
ops/build-out-20261125/acceptance/test_governance_recovery.py	3416 B
ops/build-out-20261125/acceptance/test_idempotency_atomicity.py	2725 B
ops/build-out-20261125/acceptance/test_outbox_contract.py	6137 B
ops/build-out-20261125/acceptance/test_restricted_session.py	4014 B
ops/build-out-20261125/acceptance/test_schema_migration.py	2571 B
ops/build-out-20261125/acceptance/test_srs_contract.py	4627 B
ops/build-out-20261125/migrations/002-outbox-reliability-mysql.sql	3203 B
ops/build-out-20261125/migrations/002-outbox-reliability-pg.sql	2112 B
ops/edit-409-fix-20261122/PROGRESS.md	14519 B
ops/edit-409-fix-20261122/online_edit_roundtrip.py	5724 B
ops/edit-409-fix-20261122/report.md	14467 B
ops/edit-409-fix-20261122/repro/repro_409.py	6379 B
ops/edit-409-fix-20261122/verify_edit409.py	8857 B
ops/release-20261127/BRIEF.md	3882 B
ops/release-20261127/BRIEF2.md	2269 B
ops/release-20261127/PUSH-LIST.md	7593 B
ops/release-20261127/REPORT.md	5282 B
```

## 缺失

应推文本文件：无。合计内的文件均已逐个核对存在。

以下是第二轮改动记录中提及、当前磁盘已不存在的构建产物，按规则原本就不推，单列说明且不计入合计：

- `backend/src/main/resources/static/assets/index-CwEBPCs6.js`：缺失，无可计大小；第二轮报告明确记载替换并删除的旧 static 资源；不推。
- `backend/src/main/resources/static/assets/index-y3FyfBaE.css`：缺失，无可计大小；第二轮报告明确记载替换并删除的旧 static 资源；不推。
- `backend/src/main/resources/static/assets/index-yl0_MIsh.js`：缺失，无可计大小；第二轮生成的应用 JS；当前已不存在，属于 static 构建产物，不推。
- `backend/src/main/resources/static/assets/vendor-DlCCThjh.js`：缺失，无可计大小；第二轮报告明确记载替换并删除的旧 static 资源；不推。
- `backend/target/campus-buddy-1.1.1.jar`：缺失，无可计大小；第二轮旧版本 jar；target 构建产物，不推。

## 合计

总数：72 个文件。

总大小：1213550 B（字节）。
