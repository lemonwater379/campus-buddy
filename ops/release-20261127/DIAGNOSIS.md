# PostgreSQL 隔离验收诊断（2026-11-27）

状态：已完成。三组 baseline 已复现并定性；测试修正后 Azure PG 七组 230/230、本地隔离 MySQL 八组 244/244，全部套件 exit=0；Azure 隔离环境已清理，生产启动时刻与计数均未变。

范围：仅 Azure 专用隔离 PostgreSQL 与本地独立 MySQL 副本；不连接腾讯云，不调用演示重置，不改生产服务。

本文测试时间均为 Asia/Shanghai（UTC+08:00），两库会话与 JVM 业务时区分别实测为 Asia/Shanghai / +08:00，服从 DECISIONS.md 的上海墙钟决定。

## 原始脚本与最小适配

使用仓库 `ops/build-out-20261125/acceptance/` 中的无重置验收脚本。上一程临时 PG 版不作为本轮测试源。`tests/test_audit.py` 的重置项仍排除，79/79 口径沿用已交付的 acceptance 副本。

复现阶段仅适配数据库连接和 SQL 方言：本机 MySQL socket 改为隔离 PG 的 sudo/psql；MySQL SIGNAL/触发器改为 PostgreSQL plpgsql/RAISE EXCEPTION；INTERVAL、TIMESTAMPDIFF 转为等价 PG 表达式；布尔结果统一为 1/0，消除客户端 t/f 文本差异。断言与测试时序保留。

已复现的测试差异：

- CEM10 原始脚本 MySQL 更正夹具使用 `CREDIT_APPEAL_MINUTES`（默认 2 分钟），PG 分支却硬编码 `interval '7 day'`，后续最多等待 180 秒。产品以当前 revision.appeal_until 为结算门，此差异复现了四个连带失败。
- 幂等脚本把详情 `updated_at` 当作 expectedVersion；产品已有 `activity_version`，其精度与格式才是乐观锁契约。PG Timestamp 的 JSON 展示含偏移/毫秒，MySQL LocalDateTime 的展示偶然与令牌相同。
- 旧 PG runner 给服务设置 2 分钟申诉期，但没有 export 给测试；outbox 断言默认读 1 分钟。本程复现故障回滚与重试后，SQL 确认两处时钟相同，只有窗口预期错误。

新 runner 每组启动前校验旧种子快照 SHA-256，已有隔离库先另做快照，再重建并恢复；恢复后核对六表计数与全部 27 张 public 表计数。远端长任务统一 nohup 写日志，单条 SSH 内短 sleep 后读日志；不反复轮询同一任务。

原始 `tests/test_cem10.py` 会调用演示重置入口，不能直接执行。本程使用仓库已交付的无重置 acceptance 副本；三组原始文件散列见 `diagnosis/evidence/original-scripts.sha256`，远端 baseline 保存逐字副本。

本轮应用层方案调研：优先复用现有 Spring 事务、已有 activity_version 契约与仓库 runner，不先设计新产品机制。数据库层采用官方 psql、pg_dump 与 PostgreSQL plpgsql 原生故障注入；MySQL 使用现有独立 mysqld runner，不接入日常库。

采纳理由：既有组件已能复现真实事务故障并保存精确时间；修正测试输入即可对照同一 jar，因果关系最清楚。未采纳驱动升级、事务重写、外部 MQ 或缩短产品默认申诉期：未找到对应产品缺陷证据，且会扩大本 brief 范围。SDD 的默认 7 日规则保留，2 分钟仅为隔离验收配置。

SQL 适配参考 PostgreSQL [日期/时间运算](https://www.postgresql.org/docs/16/functions-datetime.html) 与 MySQL [TIMESTAMPDIFF](https://dev.mysql.com/doc/refman/8.0/en/date-and-time-functions.html#function_timestampdiff)：以 `TRUNC(EXTRACT(EPOCH FROM (end-start))/60)` 保留整数分钟语义，不按分钟字段取余。双库实测 `2 分钟 → 2`、`7 天 → 10080`，说明引擎正确解释了 SQL，差异在夹具参数。PG boolean 为 t/f、MySQL 为 1/0；adapter 只统一返回文本，断言不因此减弱。证据 `diagnosis/evidence/sql-pg.txt`、`sql-mysql.txt`。

本地 MySQL 已完成原始原子性 6/6、原始 outbox 9/9；随后仅删除测试进程的 `CREDIT_APPEAL_MINUTES`，同一 outbox 在第 5 项出现相同失败。实际 SQL 显示通知和修订 available_at 相等（1）、窗口为 2 分钟，脚本却断言默认 1 分钟。反证见 `diagnosis/evidence/mysql-outbox-missing-config.log`。

PG 已读到更正夹具真实值：2026-11-27 17:39:04.273129 → 2026-12-04 17:39:04.273129，窗口 10080 分钟且 `still_in_appeal=t`。SDD v1.3 §6.11 明文“复核更正出勤后重新通知并计算新申诉期”，`CreditService.recalcUserInTx` 在 `now > appeal_until` 前保持旧投影，属于符合规则的门控。baseline 于 17:42 完整结束，CEM10 明确 26/30，之后才修改测试。

同一详情端点实测：PG `updated_at=2026-11-27T15:42:39.833+08:00`，`activity_version=2026-11-27T15:42:39.833054`；MySQL 两者均 `2026-11-27T17:32:36`。PG 数据列精度 6，MySQL DATETIME 默认精度 0。现有 `frontend/src/components/ActivityEditor.vue` 与 BuddyService 详情都已使用专用版本令牌；测试不应把展示字段直接作为并发令牌。证据 `diagnosis/evidence/version-and-correction-pg.txt`、`version-mysql.json`。

## baseline 复现与定性

| 组 | 本程原始脚本实测 | 定性 | 直接证据 |
|---|---|---|---|
| CEM10 | 26/30；相同四项失败 | 测试夹具错误；7 天门控尚未到期 | `diagnosis/evidence/pg-baseline/baseline/test_cem10/acceptance.log` 与同目录 `sql-evidence.txt`：新 version=3、流水 fact_version=2、delta=-10、score=92、重算历史 0 |
| 幂等 | 前 5 项 PASS，纠正后仍 409 `CONFLICT` / 活动已变化，请刷新 | 测试误用展示时间；并非失败幂等键被占住 | `.../test_idempotency_atomicity/acceptance.log`：updated_at=`2026-11-27T17:42:14.712+08:00`，activity_version=`2026-11-27T17:42:14.712437` |
| Outbox | 前 4 项 PASS，第 5 项失败 | 测试配置未继承；并非发布与时钟非原子 | `.../test_outbox_contract/sql-evidence.txt`：status=PUBLISHED、retry_count=1、通知与修订 available_at 完全相同、实际窗口 2 分钟；测试默认预期 1 分钟 |

三组测试进程 exit 均为 1，runner 继续独立恢复后跑下一组。PG boolean 已先统一成 1/0，因此这次 outbox 失败不能归因于 t/f 文本。上一程临时适配源已删除，无法证明其具体写法；本程以仓库原始代码和可重复的配置差异定性。

## 最小改动

- `ops/build-out-20261125/acceptance/test_cem10.py`：只把 PG 更正夹具的 7 天改为读取与 MySQL 相同的测试申诉分钟数，保留 30 条原断言、真实时钟与等待。
- `.../test_idempotency_atomicity.py`：只用现有 `activity_version` 原样回传，保留旧版本 409、失败后原键重试、业务唯一性和全部故障注入断言。
- `.../test_outbox_contract.py`：原文件无修改；新 PG runner 将服务的 `CREDIT_APPEAL_MINUTES=2` 同值 export 给测试。
- `.../run_isolated_mysql.sh`：修复历史 jar 文件名 1.1.1 为当前 1.2.0，并支持显式 `ACCEPTANCE_JAR` 选择已核对制品；只在未传已建 jar 时执行既有构建。独立数据目录、3308 / 8082、快照恢复逻辑沿用原实现。
- `diagnosis/run_pg.py`、`run-pg-suite.sh`、`run-pg-batch.sh`、`cleanup-pg.sh`、`finish-pg.sh`：可审查的连接/方言适配、种子恢复、证据采集、隔离实例与清理。baseline 与 fixed 均来自仓库 acceptance 脚本，只替换 sql 辅助函数。

产品代码无修改；已有事务、时钟和并发令牌按规范工作，无需新增产品机制。修改差异保存于 `diagnosis/evidence/acceptance-fixes.diff`。逐项对比 AST，三组所有原 assert/check 调用完全一致，没有删减或放宽断言；outbox 原文件 SHA-256 前后相同。`diagnosis/evidence/review-checks.txt` 记录该检查、49 个产品源文件散列逐一未变，以及原 jar MD5。

## 执行配方与隔离

- Azure 新建私有目录 `/home/azureuser/release-20261127-diagnosis/`（0700），原目录 `/home/azureuser/release-20261127-pgtest/` 留作历史证据。仅复制已校验的种子快照和原 jar；角色缺失时在 maintenance database 创建 `cb_release_20261127 NOLOGIN`，runner 启动前生成临时密码并只经进程环境传递，不输出或保存凭据。
- 隔离 DB 固定 `cb_pgtest_20261127`，应用固定回环 `127.0.0.1:18080`；客户端 SQL 只显式指定此 DB。每组先核 PID 对应的私有 jar，按测试端口停应用，再对现存隔离 DB pg_dump；drop/create/restore 后核 `23/4/11/0/0/0` 及所有 public 表计数，启动服务，健康检查成功才跑测试。
- 种子 SHA-256 `25c7ea4695617aec44c97890d8eb66a42b93784353cde6c2065b239f82d8a895`，恢复 SQL 同时保存 schema、迁移列及全部种子，不重建生产种子、不调用 demo API。
- baseline 目录为修改前原脚本；fixed 目录为最小修改后脚本，分别带原 `http_contract.py`。远端 runner 与 SQL adapter 为本报告同目录 diagnosis 中的源码。

远端实际入口（在私有目录中执行）：

```bash
nohup bash run-pg-batch.sh baseline test_cem10 test_idempotency_atomicity test_outbox_contract >baseline-batch.log 2>&1 </dev/null &
sleep 40
tail -8 baseline-batch.log
```

确认三组 baseline 的错误与 SQL 证据后，上传测试修正，执行：

```bash
nohup bash run-pg-batch.sh fixed test_idempotency_atomicity test_outbox_contract test_cem10 test_api test_full_flow test_cem08 test_cem09 >fixed-batch.log 2>&1 </dev/null &
sleep 40
tail -14 fixed-batch.log
```

本地实际入口：

```bash
ACCEPTANCE_JAR="$PWD/backend/target/campus-buddy-1.2.0.jar" \
ACCEPTANCE_SUITES='test_api test_full_flow test_audit test_cem08 test_cem09 test_cem10 test_idempotency_atomicity test_outbox_contract' \
ACCEPTANCE_EVIDENCE_DIR="$PWD/ops/release-20261127/diagnosis/evidence/mysql" \
bash ops/build-out-20261125/acceptance/run_isolated_mysql.sh
```

MySQL 为从空目录初始化的独立 mysqld（8.0.28，3308，专用 socket）和 8082 应用；先从应用种子生成完整快照，测试结束停应用、恢复快照、核全部表计数后才关闭并移除临时实例。与日常 MySQL 数据目录没有连接。

收尾程检查发现，上述 MySQL 批次的进程已消失，3308 / 8082 均无监听且 socket 连接被拒；CEM10 仅留下 26 条 PASS、没有最终摘要，不计为通过。完整原目录保留在本机 `/tmp/campus-buddy-acceptance-mysql-interrupted-20261127-1802/`；快照 SHA-256 为 `d954cf82b2215cd96874b9654bea3f218352b0240060b59e181aefd915c5c4f0`。前五组完整日志、快照及计数另存 `diagnosis/evidence/mysql-prior/`，已逐项核对 49/49、16/16、14/14、51/51、69/69 与对应 exit=0；详见 `mysql-prior-status.json` 和前程 `mysql-run.log`。

最终三组以新固化入口 `bash ops/release-20261127/diagnosis/run-mysql-final-20261127.sh` 执行，沿用修正后的 `run_isolated_mysql.sh`、原 jar、`CREDIT_APPEAL_MINUTES=2`，仅指定 `test_cem10 test_idempotency_atomicity test_outbox_contract`；完整断言日志保存到 `diagnosis/evidence/mysql-final/`，批次输出保存到 `mysql-final-batch.log`。新快照 SHA-256 为 `c1873749a1a4c807d3801fed2257073b40bae81cafaa447e4eac6fc5c19d084a`，恢复基线仍为 `23/4/11/0/0/0`。

本地最终批次于 18:12:04 完整结束，CEM10 30/30、幂等 6/6、Outbox 9/9，三组与批次 exit 均为 0；27 张表恢复前后逐行比较完全一致，六表计数回到 `23/4/11/0/0/0`，3308 / 8082 均关闭，最终临时实例目录已移除。证据 `mysql-final/{test_cem10,test_idempotency_atomicity,test_outbox_contract}.log`、`mysql-final/batch.exit`、`mysql-final/{all-before,all-restored}.txt`、`mysql-final/verification.txt`。`mysql-final/inputs.sha256` 全部复核通过，执行期间未改写 runner 或测试源文件。

远端另以 nohup 启动 `finish-pg.sh`；只在 fixed 全部套件 exit=0 后，按测试 PID/私有 jar/18080 身份停实例、对隔离库做最终快照、删隔离 DB 和角色、核生产服务启动时刻，并打包脱敏验收证据。失败时保留现场，不自动覆盖失败证据。

## 回归与清理

### 本程证据采集问题与补跑

第一次 fixed CEM10 在 17:53 得到进程 exit=0，SQL 实况也显示 EXEMPT/version=3、两条流水均 (100,100)、更正历史 1 条；但验收日志为 0 字节，不能据此计为 30/30。本程曾在该组运行中原地上传 runner，导致 Bash 继续按原文件偏移读新内容，并再次执行了日志重定向。

已在本地最小复现：同一脚本运行中原地加一行后，exit 仍 0、验收日志变成 0 字节；对照使用新文件加原子 replace 后，完整保留两条 PASS。证据 `diagnosis/evidence/running-shell-rewrite-reproduction.txt`。这是本程执行操作造成的日志问题，与三组产品定性无关。

已停止旧收集器并保留第一次现场；固化运行脚本后由新收集器在全套结束后完整补跑 CEM10。补跑前继续快照/恢复/核计数，必须保存 30/30 明确摘要和全部断言日志才允许最终清理；第一次空日志保留在 `fixed/test_cem10-log-interrupted/`，不计入通过数。后续不再覆盖运行中的 shell 源文件。

收尾程另在原 `fixed-batch.log` 尾部看到调度器在 CEM09 完整结束后报 `SQL: command not found` 与 `done` 解析错误；原调度器进程不记为 exit=0。该原始日志另存远端 `fixed-batch-original-dispatch-error.log`。当前固化脚本的 `bash -n` 检查通过，执行期间散列不变；此现象与前程已复现的运行中覆写风险一致，但不据此猜改产品或正在执行的脚本。各套件的退出码、完整断言日志与恢复计数单独验证，最终 `fixed/batch.exit` 由固化后的新收集器在 CEM10 完整补跑、七组套件 exit=0 且日志非空后生成。收尾诊断证据为 `closeout-dispatch-diagnosis.txt`。

该诊断同时保留时间证据：原批次首组健康日志为 17:43:44，`run-pg-batch.sh` 的修改时间为 17:46:01、`run-pg-suite.sh` 为 17:48:23。收尾程先记录全部运行源文件 SHA-256，未再覆写这些文件。为确保双库均通过才清理，18:02:12 核对 PID 身份后暂挂现有收集器，PG 套件继续执行；本地最终三组与全表恢复验证通过后才恢复收集器，并以 `closeout-mysql-final.exit=0`、`closeout-mysql-gate.txt` 留档。

| 套件 | Azure PG（测试修正后） | 本地隔离 MySQL |
|---|---:|---:|
| api | 49/49，exit=0 | 49/49 |
| full_flow | 16/16，exit=0 | 16/16 |
| audit（排除重置项 A9） | 本程 PG 不要求该组 | 14/14 |
| CEM08 | 51/51，exit=0 | 51/51 |
| CEM09 | 69/69，exit=0 | 69/69 |
| CEM10 | 30/30，完整补跑 exit=0 | 30/30，exit=0 |
| 幂等原子性 | 6/6，exit=0 | 6/6，最终批次 exit=0 |
| Outbox | 9/9，exit=0 | 9/9，最终批次 exit=0 |

MySQL 共 244 条通过：前程五组完整日志 199 条，加收尾程最终三组 45 条；每组均有 exit=0 记录。两次中断的 CEM10 现场均不计入通过数。MySQL 最终三组日志及恢复表计数散列见 `diagnosis/evidence/mysql-final.sha256`；其中 CEM10 完整日志 SHA-256 为 `2e859b9f46ccf36d9c58bd3b14c2c7fbb45c951a233cf327069596ff3da35e1a`。

PG 改用正确版本令牌后，SQL 可见 `acceptance-atomic-receipt` 与 `failed-version` 各一条 HTTP 200 回执，活动标题更新为“原键纠正后修改”。这直接排除了失败键残留占位的产品假设。证据 `diagnosis/evidence/pg-fixed/fixed/test_idempotency_atomicity/sql-evidence.txt`。

前程 Maven 全套：`mvn -o -f backend/pom.xml -Dmaven.repo.local=<仓库>/.tmp-maven-repo test`（JAVA_HOME 为仓库手册的 JDK 17），BUILD SUCCESS；58 run / 0 failures / 0 errors / 7 skipped，即 51 条实际执行。7 条为既有 BuddyServiceSignupTest 不可行路径，未改。证据 `diagnosis/evidence/unit-tests.log`、`unit-tests.json`；收尾程未改产品代码，不重复构建或改换制品。

原制品 `backend/target/campus-buddy-1.2.0.jar`：MD5 `615e4ad3fb9b7a4f8f76fd8c4b43cb16`，SHA-256 `8eb78c2c62ae3771fd7b9aeb6d797331aa31dce44d2d8ae504dd1b0feca1b3ba`；Azure 测试实例与本地隔离实例使用同一制品。产品代码未修改，不触发“产品改动后重新 clean package”条件，保留原 jar 身份便于因果比较；未生成或宣称新 jar。

### 最终证据与清理实况

Azure PG 最终七组共 230 条通过。CEM10 固化收集器补跑保存了全部 30 条 PASS 和明确的“共 30 项，失败 0 项”，套件 exit=0；完整日志为 `diagnosis/evidence/pg-closeout/fixed/test_cem10/acceptance.log`（4631 字节），SHA-256 为 `eb3973dd522ad86b638b9c2221377c057388edde666c5c2fdf8ccc4c478b6b9a`。同目录 `sql-evidence.txt` 显示更正缺席为 EXEMPT / fact_version=3 / delta=0，两条流水均为 (100,100)，申诉窗口均为 2 分钟，更正重算历史为 1。第一次 0 字节日志连同原 exit、SQL 与恢复计数原样保留在 `pg-closeout/fixed/test_cem10-log-interrupted/`，不计通过。

PG 七组每次恢复后的全部 27 张表，均逐行对照 `pg-closeout/all-seeded.txt` 一致；种子六表计数为 `23/4/11/0/0/0`。MySQL 最终批次停止应用后恢复其自身快照，27 张表全部一致，六表计数同样回到基线。逐组 PASS 数、失败数、日志字节数与 SHA-256 已独立复核并记录在 `diagnosis/evidence/closeout-verification.json`。49 个产品源文件最终散列全部未变，见 `product-source-final-checks.txt`；MySQL runner、三个测试脚本及 jar 的执行前后散列也全部一致，见 `mysql-final/input-final-checks.txt`。Azure 全部运行源文件的前后散列校验通过，见 `pg-closeout/closeout-runtime-before.sha256` 与 `closeout-verification.txt`。

双库套件全部通过后，既有 `finish-pg-recheck.sh` 按 `finish-pg.sh` 口径执行清理：按 PID / 私有 jar / 18080 身份停测试应用，最终快照成功后才删除 `cb_pgtest_20261127` 和 `cb_release_20261127`，查询确认两者均不存在（`0|0`）、18080 无监听。删除前快照仍保留在 Azure 私有目录的 `final-before-drop.sql`，SHA-256 为 `6391eb4d8d4f4b97b7d4d7062408004dd78af9009e13fafcca934cb70e965716`。清理日志为 `pg-closeout/cleanup.log`，固化收集器日志为 `pg-closeout/finish-pg-recheck.log`，最终聚合结果 `pg-closeout/fixed/batch.exit=0`，清理后独立核验器 `pg-closeout/closeout-finalizer.exit=0`。

18:22:18 的清理后核验与 18:24:10 的再次服务器直查均确认：`campus-buddy` 为 active，`ExecMainStartTimestamp=Mon 2026-11-23 00:24:39 CST`，app_user / activity / participation / notification 仍为 `24/5/14/14`；服务器本机 `127.0.0.1:8080/api/health` 返回 ok、24 用户、5 活动。直查证据为 `diagnosis/evidence/azure-final-live-state.txt`，独立核验详情为 `pg-closeout/closeout-verification.txt`。原 jar 的服务器与本地 MD5、SHA-256 均与本文原制品记录一致。未重启生产服务，未改产品代码，未连接腾讯云，未调用演示重置；收尾程未覆盖任何正在执行的 shell 文件。

已拉回并校验两个完整证据包，均保存在 `diagnosis/evidence/pg-closeout/`：

- `diagnosis-evidence.tar.gz`：SHA-256 `f7eb015b6d4992fadbe7b458fbb64e3cbdaea7ada4232b4af5cec40719c05ac4`，含 baseline / fixed 全部断言日志、逐组 exit、SQL 证据、恢复计数、健康检查，以及原空日志现场。
- `diagnosis-closeout-extra-20261127.tar.gz`：SHA-256 `6c596b8ba38b856a6d6491c5cdeff2abae462b6a46a4b8c2089d6fdd0744d7ca`，含全表种子计数、源文件散列、双库清理门控、原调度器错误、清理后生产核验。

证据包 SHA-256 与服务器 `closeout-bundles.sha256` 一致；本机 UID 映射不允许恢复远端属主，解包采用 `tar --no-same-owner --no-same-permissions -xzf`，归档内容未修改。收尾执行记录见 `diagnosis/evidence/closeout-ledger.txt`，最终证据文件散列清单见 `diagnosis/evidence/closeout-artifacts.sha256`。回归、全表恢复、最终散列与隔离清理均已完成，无剩余待填项。
