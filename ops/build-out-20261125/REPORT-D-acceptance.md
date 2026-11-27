# D 线验收报告：无重置版 Python 套件实跑

## 结论

- 最终实跑结果：**79/79 通过**。
  - `test_api.py`：49/49 通过。
  - `test_full_flow.py`：16/16 通过。
  - `test_audit.py`：14/14 通过。
- 全部运行在隔离 MySQL 空库上：MySQL `127.0.0.1:3308`，应用 `127.0.0.1:8082`；未连接、未修改既有 `3306/8081` 数据目录或数据库。
- `tests/` 三个原件未修改，SHA-256 保持不变。
- 测后 `/tmp/campus-buddy-acceptance-mysql` 已删除，3308/8082 无监听，无对应 Java/MySQL 残留进程。

## 成熟方案选择

- 直接沿用项目既有 Python 验收脚本、Spring Boot `DB_SCHEMA` 初始化/种子机制、便携 MySQL 8.0.28、JDK 17 与 Maven 3.9.16；不引入新测试框架或额外服务。
- 隔离方式选择“临时数据目录 + 随机 root 空密码实例 + 应用空库播种”，比复制或修改既有 MySQL 数据目录更符合最高优先级数据库纪律。
- 不采纳“调用 `/api/v1/demo/reset` 后再跑测试”：即使目标库是临时库，仍违反本轮明示的无重置要求。

## 副本与替换说明

副本目录：`ops/build-out-20261125/acceptance/`；原件目录：`tests/`。

| 脚本 | 无重置替换 | 等效性 |
|---|---|---|
| `test_api.py` | 删除启动前 `/api/v1/demo/reset`，从隔离空库种子状态直接开始 | 等效。空库由 `DB_SCHEMA=classpath:schema-mysql.sql` 建表，`SeedRunner` 播种后达到同一业务起点。 |
| `test_full_flow.py` | 删除 `/demo/reset`；适配 `/api/v1` ID 字符串化；报名后补查 `/my`；活动时间改为不与前置脚本重叠的独立窗口 | 等效。业务断言仍覆盖注册、发布、报名、候补、递补、邀请过期、重报、取消；时间窗口只避免同一 demo 用户跨脚本时间冲突，不改变被测业务。 |
| `test_audit.py` | 删除 `/demo/reset`；A8 改为清空隔离库 `auth_session`；A10/A10b 直接改隔离库账号状态 | A8 等效验证“旧 token 不能冒用新注册用户”；A10/A10b 原脚本本来就是直连 MySQL 改状态，仅切换 socket。 |

### 不可等效项

- 原审计脚本 **A9「匿名调用演示重置应被拒绝」** 依赖真实调用 `/api/v1/demo/reset`。在“绝不调用演示重置”的硬约束下没有等效替代，因此副本移除该检查。
- 由此历史审计脚本 15 项变为 14 项；这 1 项不是产品失败，而是本轮无法在不违反约束的情况下执行。

## 构建与隔离实况

- 构建命令：`mvn -Dmaven.repo.local=/home/hatch/workspace/campus-buddy/.tmp-maven-repo -DskipTests package`。
- Maven 输出：`BUILD SUCCESS`。
- 当前源码构建产物：`backend/target/campus-buddy-1.1.1.jar`。
- SHA-256：`23c900ec8415c34119c641a58ceffe258ad43dba88fa21a5358417ef8117a75c`。
- 构建后立即复制到 `/tmp/campus-buddy-acceptance-mysql/campus-buddy-1.1.1.jar`，副本 SHA-256 与构建产物一致。
- MySQL 启动版本实测：`8.0.28`。
- 应用健康实测：`{"users":23,"activities":4,"ok":true,...}`，`INVITE_TTL=10`、`SWEEP_SECONDS=2`。

## 基线核对与文档偏差

- `RUNBOOK.md` / `DUAL-DB.md` 对 B 版仍写 **21/4/11**（用户/活动/参与）。
- 当前源码 `SeedRunner` 会确保 `admin` 与 `admin2` 两个管理员存在，因此隔离空库实测种子为 **23/4/11/0/0/0**（用户/活动/参与/邀请/通知/反馈）。
- 本轮验收按当前实现的 23 用户基线断言，并在报告中显式记录该文档↔实现不一致；未自行修改 `RUNBOOK.md` / `DUAL-DB.md`，也未改 `SeedRunner`。

## 失败清单与归因

最终通过前曾复现一次 `test_full_flow.py` 失败：

- 现象：`test_api` 先运行后，demo01/demo02 已持有同时间段正式报名；`test_full_flow` 再报名时被时间冲突规则拦截，`my_status` 为空并引发 `TypeError`。
- 归因：**副本串行执行的状态污染 / 副本改写问题**，不是产品缺陷。时间冲突拦截本身按需求生效。
- 修复：仅把 `test_full_flow.py` 的活动截止/开始/结束移到 day+8/day+9 独立窗口，业务断言不变。
- 复验：同一隔离环境重建后完整重跑，`test_full_flow.py` 16/16 通过。

最终失败清单：**无**。

## 历史 80/80 口径对应

| 原脚本 | 历史计数 | 本轮计数 | 差异 |
|---|---:|---:|---|
| `tests/test_api.py` | 49 | 49 | 无 |
| `tests/test_full_flow.py` | 16 | 16 | 无 |
| `tests/test_audit.py` | 15 | 14 | A9 依赖 `/demo/reset`，无法无重置等效保留 |
| **合计** | **80** | **79** | **-1 为 A9 不可等效项** |

## 原件完整性

- `tests/test_api.py` SHA-256：`e773ca505e94904df8e1987c94d4e7304761e2e8496bf106d0fb8d1beac42d74`
- `tests/test_full_flow.py` SHA-256：`48ad5e3393def1df552845c1cb100ba98f5069ac6aa95e7b3df4ae6f989eb7e8`
- `tests/test_audit.py` SHA-256：`2ae96f35a26b5a727031502d6c569acf228edf7c6f628f803d611822efcdec54`

## 清理证据

- `/tmp/campus-buddy-acceptance-mysql` 不存在。
- `/tmp/campus-buddy-acceptance-mysql/mysql.sock` 不存在。
- 监听检查未发现 `3308` 或 `8082`。
- 进程检查未发现该隔离 MySQL、对应 Spring Boot jar 或 8082 Java 残留。
