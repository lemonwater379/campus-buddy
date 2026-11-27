# 性能测试第三程

日期：2026-11-27（Azure 主机时区 UTC+08:00）

## 范围与环境

- 在 Azure 独立隔离 PostgreSQL 库 `cb_perf2_20261127`、角色 `cb_perf2_user_20261127` 和监听 `127.0.0.1:18083` 上测试；不连接腾讯云，不调用演示重置，不修改产品代码。
- 使用同诊断线种子快照，SHA-256 `25c7ea4695617aec44c97890d8eb66a42b93784353cde6c2065b239f82d8a895`；恢复后 27 张 public 表、用户/活动/参与/通知计数 `23/4/11/0`。测试前另存恢复后快照，SHA-256 `b0ba63f07a6d1f385518bba44262f2b164ed124cb9374d8c1af67e7a52b777ec`。
- 使用原制品 `campus-buddy-1.2.0.jar`，SHA-256 `8eb78c2c62ae3771fd7b9aeb6d797331aa31dce44d2d8ae504dd1b0feca1b3ba`。环境为 Linux Azure、2 vCPU、908392 KiB 内存、OpenJDK 17.0.21.1、PostgreSQL 16.15；时区 `Asia/Shanghai`。
- 调研并复用现成实现：HTTP 请求、`/api/v1` 前缀、登录与报名调用方式取自 `ops/build-out-20261125/acceptance/test_api.py`；该验收脚本没有可复用的 SQL 用户夹具/密码哈希函数，因此依照产品 `AuthService.hash/verify` 使用 PBKDF2WithHmacSHA256、100000 次迭代、16 字节随机 salt、256 位派生值，SQL 直插临时用户，再通过正式登录接口验证凭据。50 个夹具用户均成功登录和报名。
- 每个接口预热 10 次并排除；正式测量每组 100 次。百分位按升序样本 nearest-rank（`ceil(p*n)`）重算。原始样本和事件日志见 `ops/release-20261127/perf/evidence/third-run.jsonl`。

## 关键接口延迟

单位：ms；登录使用种子演示账号 `organizer`。其余接口使用有效会话；登录测量后重新登录以获取新令牌。

| 接口 | 样本 | 平均 | p50 | p95 | p99 | 最大 |
|---|---:|---:|---:|---:|---:|---:|
| 登录 | 100 | 33.815 | 32.992 | 39.952 | 47.598 | 52.895 |
| 大厅分页列表 | 100 | 4.142 | 3.639 | 5.988 | 9.117 | 9.831 |
| 活动详情 | 100 | 7.102 | 6.478 | 9.973 | 11.139 | 15.603 |
| 搜索 | 100 | 3.435 | 3.130 | 4.904 | 5.718 | 6.769 |
| 通知列表 | 100 | 2.771 | 2.344 | 4.724 | 6.019 | 7.701 |
| 我的活动 | 100 | 2.388 | 2.054 | 3.743 | 4.926 | 5.215 |

## 并发报名

- 50 个 SQL 夹具用户同时报名容量为 5 的独立活动；总耗时 `0.782 s`，成功 50/50，无失败。
- 结果：正式 5、候补 45；数据库正式数与 API 结果一致，未超卖。候补名次连续，且 API 返回名次逐项匹配数据库按 `(queued_at, participation.id)` 排序的队列。
- 原始数据库队列用户 ID 和每名候补的 API 名次均保存在原始事件日志 `concurrent_signup` 记录中。

## 发件箱与冷启动

- 发件箱：SQL 造 2000 条到期 `PENDING` 通知；现有 outbox 发布器全部排空。总耗时 `0.486 s`，吞吐 `4117.719 条/秒`，结束待发 `0`。
- 冷启动：从启动隔离 JVM 到 `/api/health` 返回 `ok` 为 `5.235 s`，样本数 1。

## 清理与生产核验

- 清理后 Azure 查询确认隔离数据库数 `0`、隔离角色数 `0`、18083 监听关闭；临时远端工作目录亦已移除。清理事件和应用运行日志见 `ops/release-20261127/perf/evidence/closeout-third.txt`、`ops/release-20261127/perf/evidence/backend-third.log`。
- 开始前及结束后的 `campus-buddy` 均为 `active`，`ExecMainStartTimestamp=Mon 2026-11-23 00:24:39 CST`；用户/活动/参与/通知计数均为 `24/5/14/14`。服务器本地健康接口返回 `ok`、24 用户、5 活动。最终独立服务器核验证据：`ops/release-20261127/perf/evidence/closeout-third.txt`。
- 前后各 62 个 `backend/src`、`frontend/src` 产品源文件 SHA-256 完全一致；清单为 `ops/release-20261127/perf/evidence/product-source-third-before.sha256` 和 `ops/release-20261127/perf/evidence/product-source-third-after.sha256`。

## 执行记录与验证

- 首次完整测量尝试完成登录、大厅、详情、搜索及发件箱，但通知列表、我的活动、活动创建均返回 HTTP `401 UNAUTHORIZED`。根因是认证实现对同一账号再次登录时轮换并撤销旧会话；登录延迟采样的 110 次登录使早先取得的令牌失效。该次结果未与正式测量混算；隔离库、角色、监听和远端工作目录均清理。证据及原因记录在 `ops/release-20261127/perf/evidence/attempt1-analysis.txt`。
- 修正为登录延迟组完成后重新登录并验证令牌，再执行剩余测量；第二次完整运行所有指标组成功。执行器及独立校验器为 `ops/release-20261127/perf/run_perf2.py`、`ops/release-20261127/perf/verify_perf2.py`。
- 独立校验命令 `python3 ops/release-20261127/perf/verify_perf2.py` 通过：6 组、600 个正式 HTTP 样本、60 个预热样本均排除；百分位由原始样本重算；50 并发、2000 条 outbox、隔离资源清理、生产状态及源文件散列核验均通过。
- 一次远端预检因本地 shell 引号转义错误得到 PostgreSQL `syntax error at or near "\\"`，未修改远端状态；以 SSH stdin 执行只读预检后通过，见 `ops/release-20261127/perf/evidence/preflight-third.txt`。一次日志收尾调用因本地 SSH 参数拼写错误报 `unknown option -- U`，该调用未执行远端命令；更正参数后取回日志并完成独立清理核验。
