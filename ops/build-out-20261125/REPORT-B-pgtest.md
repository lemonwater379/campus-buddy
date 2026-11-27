# 并行线 B：PostgreSQL 本地测试环境攻坚报告（2026-11-25）

## 0. 范围与核对

- 已完整读取 `BRIEF-B-pgtest.md`，并按要求核对 `REQUIREMENTS.md`、`RUNBOOK.md`、`DECISIONS.md`、`DUAL-DB.md`、第一轮报告与既有运行日志。
- 未发现同名报告；`codex-run-B.log` / `codex-run2-B.log` 只是历史执行日志。`codex-run2-B.log` 显示前次执行只完成了文档读取与环境复查，未产生 A 库验证证据，不能续算为通过。
- 本轮未修改 `backend/`、`frontend/` 源码；未调用 `/api/v1/demo/reset`；未写任何既有 PG/MySQL 数据目录。所有 PG 探测仅使用 `/tmp` 新目录。

## 1. 成熟方案取舍

| 方案 | 结论 |
|---|---|
| 用户命名空间 `unshare -Ur` | 优先尝试。失败：`unshare: cannot open /proc/self/uid_map: Read-only file system`。 |
| 系统包 / Docker / Podman | Docker、Podman 均不存在；`apt-get` 在无 capabilities 的 root 环境下无法降权取包，系统目录只读，不可用。 |
| 既有便携 PostgreSQL 16.2 | 采用为首选运行来源：二进制完整，位于 `/home/hatch/workspace/.portable/pgsql/usr/lib/postgresql/16/bin`。这是仓库文档既有成熟资产，无需重新下载。 |
| `proot` 用户态降权 | 尝试官方 `proot.gitlab.io` 静态二进制（SHA-256 `90375de3807212b8f948ff98ed66020f7c9cf7ea447c8734f1af02a2643c8d26`）。失败原因见第 2 节，不采纳。 |
| `LD_PRELOAD` 模拟 `getuid/geteuid` | 仅作为最小诊断尝试。失败于 PostgreSQL 子进程校验真实 UID/目录属主，不采纳且已清理临时 so/源码。 |

## 2. PostgreSQL 启动复现结果

### 2.1 已确认可用的部分

- 便携二进制版本：`initdb (PostgreSQL) 16.2 (Ubuntu 16.2-1ubuntu4)`、`postgres (PostgreSQL) 16.2 (Ubuntu 16.2-1ubuntu4)`。
- 需要设置 `LD_LIBRARY_PATH=/home/hatch/workspace/.portable/pgsql/usr/lib/x86_64-linux-gnu:/home/hatch/workspace/.portable/pgsql/usr/lib/postgresql/16/lib` 才能加载自带的 `libpq.so.5`。
- 当前容器身份：`uid=0(root) gid=0(root) groups=0(root)`，但 `capsh` 显示全部 capability 集为空且 `NoNewPrivs: 1`、`Seccomp: 2`。

### 2.2 阻塞链路

1. 直接初始化：
   - 命令使用 `/tmp/campus-buddy-pgtest` 新目录。
   - 失败：`initdb: error: cannot be run as root`。
2. `unshare -Ur`：
   - 失败：`unshare: cannot open /proc/self/uid_map: Read-only file system`。
3. `proot`：
   - 首次错误：`can't retrieve loader path (/proc/self/fd/)`。
   - `strace` 进一步定位到 `ptrace(TRACEME): Operation not permitted`、`execve("/bin/true"): Operation not permitted`；`PROOT_NO_SECCOMP=1` 无效。当前沙箱禁止 ptrace，用户态降权方案不可用。
4. `LD_PRELOAD` 最小诊断：
   - 只伪造 `geteuid=65534` 时：`postgres: real and effective user IDs must match`。
   - 同时伪造 `getuid/geteuid=65534` 时：`data directory ... has wrong ownership`；即使目录权限为 `0777`，内核仍报告属主不匹配。
   - 这证明 PostgreSQL 会继续依赖真实 UID 与目录属主校验，且当前进程无法改变真实身份，不能用该方式继续。
5. 根目录属主实验：
   - 尝试在既有 `nobody:nogroup` 便携目录下创建探测目录，返回 `Read-only file system`。该目录只读，无法复制为可写非 root 属主集群。

### 2.3 结论

- 根因不是缺少 PostgreSQL 二进制，而是当前沙箱是“名义 root + 空 capability + no_new_privs + seccomp + `/proc` 只读”的组合，禁止真实降权和用户态 ptrace。
- 因此 PostgreSQL 集群无法在本容器内初始化或启动，A 库（应用 8080）不能进行真实烟测。以下任务未完成，不能宣称通过。

## 3. 已完成的替代验证

### 3.1 当前源码构建与测试

命令：

```bash
export JAVA_HOME=/home/hatch/workspace/.portable/jdk-17.0.21+9
export PATH="$JAVA_HOME/bin:$PATH"
/home/hatch/workspace/.portable/apache-maven-3.9.16/bin/mvn \
  -o -Dmaven.repo.local=/home/hatch/workspace/campus-buddy/.tmp-maven-repo \
  -f backend/pom.xml test package
```

结果：

- `AuthServiceChangePasswordTest`：1 run，0 failures，0 errors，0 skipped。
- `BuddyServiceSignupTest`：42 run，0 failures，0 errors，7 skipped。
- 汇总：43 run，0 failures，0 errors，7 skipped。
- `BUILD SUCCESS`，完成时间 `2026-11-25T23:12:51+08:00`。
- 当前构建产物：`backend/target/campus-buddy-1.1.1.jar`，SHA-256 `db83c81550a8de88cb0b5d3724f4021e80e6e59786844bfa96ca354deac90906`。
- 该 SHA 与第一轮报告一致，说明本轮源码状态与第一轮成功构建产物同源。
- 首次在线构建尝试失败于阿里云镜像返回 `Unsupported or unrecognized SSL message` 并触发 JaCoCo 插件元数据解析失败；改用已有本地缓存离线构建后成功。该问题只影响构建通道，不影响源码与产物校验。

### 3.2 首轮 jar 与当前产物核对

- 第一轮报告记录最终 jar SHA-256：`db83c81550a8de88cb0b5d3724f4021e80e6e59786844bfa96ca354deac90906`。
- 当前仓库 jar 实测 SHA-256 与其完全一致。
- 因此“第一轮 jar”就是当前可用的 `backend/target/campus-buddy-1.1.1.jar`；没有需要另存的同名旧 jar。

## 4. 未完成的 A 库实测项

因 PostgreSQL 无法启动，以下项均未实测，不能借用 B 库结果替代：

| 项 | 状态 |
|---|---|
| 应用 8080 健康检查 | 未执行 |
| 注册 / 登录 | 未执行 |
| 活动列表 | 未执行 |
| 通知分页 | 未执行 |
| 改密码事务触发器复验 | 未执行 |
| `20261125-001-notification-publish-index.sql` 在 PG 执行 | 未执行 |
| PG `EXPLAIN` 验证 `idx_notif_status_publish` | 未执行 |

记录性核对（非替代实测）：迁移文件内容为 `CREATE INDEX IF NOT EXISTS idx_notif_status_publish ON notification (status, publish_at);`，与第一轮报告中的 PG 索引设计一致。

## 5. 数据纪律

- 未调用 `/api/v1/demo/reset`。
- 未触碰既有 MySQL 数据目录、既有 `pgdata`/`pgrun`。
- PG 初始化尝试仅使用 `/tmp/campus-buddy-pgtest*` 临时目录；失败后未继续向任何持久数据目录写入。
- `proot` 二进制仅下载到 `/tmp/campus-buddy-tools/proot`，未进入仓库。
- 临时 `LD_PRELOAD` 源码 / so 未写入仓库。

## 6. 结论

- 已核实既有便携 PostgreSQL 16.2 二进制可用性，并完整复现环境阻塞根因。
- 当前构建与单元测试通过，产物 SHA 与第一轮一致。
- A 库烟测仍未完成；需要宿主环境提供以下任一条件后在同一 brief 下续做：真实非 root 用户 shell、允许用户命名空间的 `/proc` 写入、可用容器运行时，或可写的非 root 属主 PG 数据/二进制目录。
