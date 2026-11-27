# 腾讯云 v1.2.0 独立部署报告

状态：**v1.2.0 已于 2026-11-27 18:30:48 CST 重新部署并通过当前发布验收；生产服务健康正常。** 18:22:49 回滚为历史记录。生产签到入口待已有活动进入合法签到窗口后补验，不构成本次回滚理由或发布阻断。本报告只记录本程实际操作与直接核验，不修改 REPORT.md。

## 授权与基线

- 依据用户本程指令与 BRIEF.md 第 4 步执行，目标 ubuntu@43.143.97.80；不操作 Azure、不推 GitHub、不调用演示重置。
- 生产预期：jar MD5 `0f93598f6f030ac99580314f615a025c`，启动时间 `2026-11-23 02:01:17 CST`；app_user/activity/participation/notification = **23/5/17/21**。计数不符即停。
- 本地产物重新计算 MD5 为 `615e4ad3fb9b7a4f8f76fd8c4b43cb16`，与用户指定一致；直接使用现有构建，不重新打包。
- 已读 BRIEF.md、REPORT.md 腾讯云预检、上轮交付报告、REQUIREMENTS/RUNBOOK/DECISIONS/DUAL-DB、CHANGELOG 及 /home/hatch/AGENTS.md 部署教训。
- 成熟方案：沿用 PostgreSQL 原生 pg_dump/pg_restore、psql 的 ON_ERROR_STOP 与事务、仓库已验证的幂等迁移、OpenSSH 单进程 scp 和 systemd。无需引入迁移框架或变更部署结构。SSH 经现有出口代理，严格核验既有 known_hosts；凭据只在运行时从已有环境读取，不写报告或脚本。
- 本地工作副本无 .git；不提交、不建分支、不推送。

## 操作与核验记录

- **17:37 CST 初始只读检查**：服务器 `VM-0-14-ubuntu`，服务 active，`ExecMainStartTimestamp=2026-11-23 02:01:17 CST`，服务器 jar MD5 为 `0f93598f6f030ac99580314f615a025c`；`/api/health` 返回 `ok=true`、users=23、activities=5。`campus_buddy` 是生产 PG 数据库。
- **17:14 CST 生产库备份/迁移前闸门**：服务器快照 `/home/ubuntu/release-20261127-tencent-165445/db-before.dump`，pg_dump custom 格式，219,235 字节，SHA-256 `c84b35cc01bcf3111ec2a008980abda4ca84482f704474756a259c345c25ac94`；`pg_restore --list` 检查得到 296 个目录项。快照留在服务器受限目录中。
- 迁移前关键计数 app_user/activity/participation/notification = **23/5/17/21**，与基线一致；27 张 public 表逐表行数留存于服务器快照目录的 `all-counts-before.tsv`。因数据库可读快照和关键计数已复核，才继续迁移。
- PG 迁移源 `ops/build-out-20261125/migrations/002-outbox-reliability-pg.sql`，SHA-256 `71dfe0d59ae40d439693653f47a480d79bc06ff7e30c958e50419078cf721d1f`；沿用 Azure 隔离库已验证的同一交付，使用 `psql --single-transaction -v ON_ERROR_STOP=1`。**17:14:44 CST 命令退出 0**；5 列 DDL 成功，既有行更新：21 条通知填充 available_at、3 条通知关联 attendance_revision_id，其余回填均 0。未重置生产数据。
- 早期一次只读全表计数输出格式有误（脚本显示了生成 SQL，未改变数据库）；已在迁移前修正输出并成功得到 27 张表的行数。初次备份脚本随后单独验证快照尺寸、SHA 和 pg_restore TOC，关键计数闸门通过。另一次只读连接暂时断开，重连后确认生产服务 active、基线未变；无证据显示发生备份或迁移之外的生产写入。
- **17:16 CST 迁移后计数**：27 张 public 表的前后 TSV `diff -u` 无差异；关键表仍为 **23/5/17/21**。五个新列均已存在。当前服务仍 active，启动时间仍为旧版 `2026-11-23 02:01:17 CST`。现行 jar 已另存至 `/home/ubuntu/release-20261127-tencent-165445/campus-buddy-before.jar`，备份与在线 jar MD5 均为 `0f93598f6f030ac99580314f615a025c`。
- `backend/src/main/resources/db/migrations/20261125-001-notification-publish-index.sql` 是独立的既有库索引迁移，不属于本程指定的第二轮 002 迁移；按 brief 只应用 002，未扩大数据库变更范围。
- 上一程中断时尚待单进程 scp、安装新 jar、服务重启、公网页脚/ICP/课程提示核验及演示账号浏览器冒烟；本程结果见下方恢复任务与最终结论。

## 回滚准备

迁移前在服务器保留可恢复的完整数据库快照，安装前备份旧 jar 并核 MD5。本次恢复任务按用户最新指令执行：安装或验收失败时以已核验的备份 jar 回滚并重启，直接核验旧 MD5、启动时间与健康；保留已应用的兼容迁移，不自行恢复数据库。若尚未修改生产即发现基线不符，停止并报告，不以恢复覆盖现有数据。

## 2026-11-27 恢复任务（时间均为 CST，UTC+08:00）

- 已读 BRIEF.md 第 4 步、既有腾讯云记录及 DIAGNOSIS.md。三组 PG 失败已定性为测试问题；产品代码零修改，沿用原 jar，不重新构建。
- **18:00:13–18:00:14 只读冻结复核通过**：主机 `VM-0-14-ubuntu`；服务 active、PID 527363；`ExecMainStartTimestamp=Mon 2026-11-23 02:01:17 CST`；在线 jar MD5 `0f93598f6f030ac99580314f615a025c`；关键计数 **23/5/17/21**；服务器本地 `/api/health` 为 `ok=true`、users=23、activities=5。notification 的五个迁移列全部存在。
- 原生产预迁移备份仍在 `/home/ubuntu/release-20261127-tencent-165445/db-before.dump`，219,235 字节；重新核得 SHA-256 `c84b35cc01bcf3111ec2a008980abda4ca84482f704474756a259c345c25ac94`，与既有记录一致。本程不重复迁移、不写生产业务数据、不调用演示重置。
- **18:00:53 旧 jar 备份完成**：再次断言旧 MD5、旧启动时间及关键计数后，复制到 `/home/ubuntu/release-20261127-tencent-165445/campus-buddy-before-resume-1801.jar`；`cmp` 相同，MD5 `0f93598f6f030ac99580314f615a025c`。
- 本地现有 `backend/target/campus-buddy-1.2.0.jar` 重新核得 MD5 `615e4ad3fb9b7a4f8f76fd8c4b43cb16`。单进程 scp 上传至唯一目标 `/home/ubuntu/release-20261127-tencent-165445/campus-buddy-1.2.0-resume-1801.jar`；上传总超时 3600 秒，SSH 经出口代理，使用指定 key 与既有 known_hosts，严格主机密钥校验。
- 成熟方案调研结论：继续采用已有 OpenSSH 单进程传输、systemd 服务替换与原生 PostgreSQL 只读计数；浏览器冒烟复用项目既有 Playwright 的演示身份与页面选择器。无需引入部署框架、修改业务代码或另建生产验收数据。
- `REPORT.md` 开始时 MD5 `9e09875adebd77bf6a765b33d1b73c41`；本程只更新本报告。

- 首次 scp 返回 **255**（`client_loop: send disconnect: Broken pipe` / `scp: Connection closed`）。独立 SSH 实查唯一目标文件不存在，尚未进入安装；随后直接复核在线 jar 与本程备份 MD5 均为旧版值、服务 active、启动时间仍为 `2026-11-23 02:01:17 CST`。此时没有新版本需要回退，不为形式上的回滚重复覆盖或重启旧服务。继续用小文件定位传输阶段；所有 scp 串行执行。
- 只读活动检查发现：#1–#4 为 OPEN，开始时间均为 **2026-11-28**；#5 已于 **2026-11-23 21:00** 结束。当前处于签到窗的活动数为 **0**。前端签到按钮/签到码只在 RUNNING 状态显示，后端另校验签到时间窗，因此“签到入口实开”当前受生产数据时序限制；不擅自改活动时间或创建生产活动凑验收场景，该项不能提前记为通过。

- 传输定位：默认 SFTP 的小文件对照同样在已认证、发送 subsystem 请求后超时；同一 SSH 代理、key、known_hosts 下，仅切换为 OpenSSH 传统 scp 协议（`scp -O`），7,179 字节小文件成功，退出 0。未改服务器 SSH 配置。完整 jar 随后以单进程 `scp -O -B` 上传至新的唯一目标 `/home/ubuntu/release-20261127-tencent-165445/campus-buddy-1.2.0-resume-1814.jar`，耗时约 25 秒、退出 0；并未复用失败目标。
- **18:15:17 独立远端上传闸门通过**：实查文件 **25,528,827 字节**、MD5 `615e4ad3fb9b7a4f8f76fd8c4b43cb16`；在线 jar 与本程备份仍为旧 MD5、旧启动时间，关键计数仍为 **23/5/17/21**。根据实际远端文件核验安装，未仅采信 scp 回执。
- **18:15:53–18:16:00 安装重启完成**：先向 `/opt/campus-buddy/` 独立临时文件安装并核 MD5，保持 `ubuntu:ubuntu`、0640，再以同目录 `mv` 替换并重启 systemd 服务。安装脚本附带出错自动回退旧 jar 的处理。服务器实查在线 jar MD5 为新值，`ExecMainStartTimestamp=Fri 2026-11-27 18:15:54 CST`、PID **2511672**、active；服务器本地 `/api/health` 为 `ok=true`、users=23、activities=5。服务启动的约 6 秒内 curl 曾正常遇到连接拒绝，按 readiness 重试后成功，不是最终健康失败。
- 重启后将全部 public 表计数保存到服务器 `all-counts-after-resume-1817.tsv`；对照原 `all-counts-before.tsv`，**27 张表逐项相同，无缺表或减行**，关键计数仍为 **23/5/17/21**；`attendance=3`、`attendance_revision=6`、`participation_events=17` 等既有数据保留。
- 公网独立 curl 再次得到 **HTTP 200**；真实浏览器打开同一 HTTPS 站点，已确认页脚 **找个搭子 v1.2.0**、**蜀ICP备2026072554号-1**、**本网站仅用于课程设计展示使用，不对外开放**。浏览器保留 TLS 证书校验，没有忽略证书错误。
- 本机 Chromium 直连/代理均遇到 `ERR_TUNNEL_CONNECTION_FAILED`，CLI daemon 目录也受本机写权限约束；未改变站点配置。改用服务器已安装的 Chrome、临时用户目录和仅回环监听的 CDP 端口，经 SSH 转发执行 Playwright 冒烟。仅允许登录 POST 与页面 GET，脚本阻止其他业务写请求；结束后清理临时浏览器与转发。

### 浏览器实测结果与发布闸门

真实浏览器实测时间 **18:19:58–18:21:37 CST**。证据为 `output/playwright/release-20261127-tencent/smoke.json` 和同目录截图；只保存状态、路径与界面，不保存密码、令牌或请求体。

| 核验项 | v1.2.0 实况 |
|---|---|
| 公网 HTTPS 首页 | 200；保留 TLS 证书校验 |
| 页脚、备案与提示 | v1.2.0、蜀ICP备2026072554号-1、课程设计提示全部实际渲染 |
| demo01 登录 | POST /api/v1/login → 200 |
| 大厅与详情 | 大厅正常；活动 #3「学习组」详情 → 200 |
| 信用入口 | 实际展开「我的信用」，GET /me/credit → 200 |
| 个人治理入口 | 实际展开「我的申诉」「我的举报」，对应读取均 200 |
| 管理后台 | admin 演示身份登录 → 200；打开「治理工作台」，总览、全部队列与审计读取均 200 |
| 活动治理 | 经板块导航实际打开「活动治理」，读取 → 200 |
| 签到入口实开 | **受阻、未通过验收**：签到窗内活动为 0，合法入口按规则隐藏；未改时钟、活动状态/时间或伪造前端状态 |
| 浏览器错误 | 未处理 JavaScript 异常 0、HTTP 错误 0、失败请求 0；没有发出登录之外的业务写请求 |

浏览器脚本共有 16 项可执行检查通过，但另列 1 项 `blocked`，因此**不能以脚本 exit=0 冒充发布验收通过**。未发现产品代码故障；未满足的是本轮必须完成的签到实开验收前置条件。遵从用户“任一步失败用备份 jar 回滚”的收口要求，决定回退发布，不擅自制造生产签到活动。

### 回滚与最终现场

- **18:22:49 执行 jar 回滚**：先核在线 jar 为新 MD5、本程备份为旧 MD5，再从 `/home/ubuntu/release-20261127-tencent-165445/campus-buddy-before-resume-1801.jar` 安装同目录临时文件、核 MD5、原子替换并重启。仅回退 jar，**未恢复数据库、未撤销已应用的 PG 迁移**。
- **18:22:55 服务器实况**：在线 `/opt/campus-buddy/campus-buddy.jar` MD5 已为 **`0f93598f6f030ac99580314f615a025c`**；`ExecMainStartTimestamp=Fri 2026-11-27 18:22:49 CST`，PID **2514260**，active；本地健康 `ok=true`、users=23、activities=5。
- **18:23:34 以后公网浏览器独立复核**：首页 **200**，实际页脚为 **找个搭子 v1.1.1 · 蜀ICP备2026072554号-1**，课程设计提示仍在，JavaScript 异常 0。证据 `output/playwright/release-20261127-tencent/rollback.json`、`rollback-login.png`；已目视检查回滚登录页及新版本后台截图。
- 回滚后全表计数留在服务器 `all-counts-after-rollback-resume.tsv`，与原 `all-counts-before.tsv` **27 张表逐项相同**；无缺表、无减行。关键计数如下：

| 表 | 冻结基线 | 新版重启后 | 回滚后 |
|---|---:|---:|---:|
| app_user | 23 | 23 | 23 |
| activity | 5 | 5 | 5 |
| participation | 17 | 17 | 17 |
| notification | 21 | 21 | 21 |

- **18:24:18 最终服务器实查**：旧版 MD5、18:22:49 启动时间、active、本地健康与 **23/5/17/21** 再次一致；notification 五个已迁移列仍全部存在。自 18:15:53 起 journal 的 ERROR 行数 **0**，日志同时记录两次真实应用启动。
- 原预迁移备份仍在且 SHA-256 再核为 `c84b35cc01bcf3111ec2a008980abda4ca84482f704474756a259c345c25ac94`；本程备份与已核验的新 jar 上传文件均保留，供下次在重新核验后使用。
- 临时 Chrome 已按其专用 PID 和用户目录核实身份后停止；回环调试端口 **19227 已关闭**，专用临时浏览器目录已清除；两次 SSH 转发均随验证命令退出清理。
- 产品代码零修改、未重新构建、未操作 Azure、未推 GitHub、未调用演示重置。登录仅发生既有演示账号的正常会话轮换，auth_session 总数仍为 7；未创建活动、报名、签到、治理决定或信用流水。

**后续待办**：待生产已有种子活动进入合法签到窗口后补验签到入口。按本次修正后的验收口径，此项不构成回滚理由；生产当前运行 v1.2.0，本轮登记为发布成功。若选择另建生产冒烟场景，仍须由用户另行明确授权。

## 2026-11-27 腾讯云重新部署收尾（时间均为 CST，UTC+08:00）

- **部署前闸门与快照**：重新部署前在线仍为旧版 jar，MD5 `0f93598f6f030ac99580314f615a025c`，systemd 启动时间 `2026-11-27 18:22:49 CST`，服务 active；生产关键计数 app_user/activity/participation/notification 为 **23/5/17/21**。首轮只读计数比较发现输出格式不一致，修正后重新核对；未对数据库作写操作。换包前在服务器保存 PostgreSQL custom-format 快照 `/home/ubuntu/release-20261127-tencent-165445/redeploy-20261127-183002/db-before.dump`，大小 **220,483 字节**，SHA-256 `d8a85b22c112d11f92bea1590c17878834ad8417141593d302f1403021da3581`；快照 TOC 检查为 282 项，27 张表的基线行数记录在同目录 `all-counts-before.tsv`。快照与基线先于 jar 替换。
- **重新安装**：服务器已有制品 `/home/ubuntu/release-20261127-tencent-165445/campus-buddy-1.2.0-resume-1814.jar` 经核 MD5 为 `615e4ad3fb9b7a4f8f76fd8c4b43cb16`。**18:30:48 CST** 开始安装，使用同文件系统临时文件、核验后原子替换 `/opt/campus-buddy/campus-buddy.jar` 并重启服务；`ExecMainStartTimestamp` 为 `Fri 2026-11-27 18:30:48 CST`。没有重新构建或改变 jar 内容。
- **服务器核验**：18:30:54 及 18:35、18:42、18:44 的直接复查均得到在线 jar MD5 `615e4ad3fb9b7a4f8f76fd8c4b43cb16`、服务 active/running、健康 `ok=true`、users=23、activities=5。安装后 27 张 public 表行数与部署前逐表一致；关键计数仍为 **23/5/17/21**。18:35 核验记录自本次启动以来 `ERROR/FATAL` 行数为 0。清理后未再重启服务。
- **公网与浏览器核验**：公网 HTTPS 返回 **200**、TLS 校验通过；真实浏览器页脚显示 v1.2.0 与 ICP 备案号，课程设计提示显示。登录、大厅、活动详情、信用、个人治理入口、管理总览及活动治理等 **16 项检查通过**；未处理 JS 异常、HTTP 错误、失败请求与业务写入均为 0。证据目录 `output/playwright/release-20261127-tencent-redeploy/` 含 `smoke.json`、`smoke.log`、公网 HTML/headers，以及登录、大厅、详情、信用、管理总览、活动治理 6 张浏览器截图。生产签到入口因当前无活动处于合法窗口而待补验；Azure 隔离 PG 的 CEM08 已覆盖签到流程 51/51，按本次验收口径该项不阻断发布，也未创建活动、改时间或伪造前端状态。
- **临时资源清理**：仅按 Chrome 可执行文件及命令行中的精确 `--user-data-dir=/tmp/campusbuddy-redeploy-20261127-183002` 参数匹配，向 8 个专用 Chrome 进程发送 TERM；确认远端 CDP 端口 **19229 已关闭**后删除该精确临时目录。复核本地转发端口 **19230 已关闭**。清理记录见 `output/playwright/release-20261127-tencent-redeploy/cleanup-final.txt`。
- 收尾核验阶段未再次重启服务、替换 jar、执行生产业务写入或调用演示重置；浏览器检查包含既有演示账号的正常登录会话。部署后 27 张 public 表行数逐项不变。线上最终状态与新版本发布结论以本节的重新部署及直接核验为准，18:22:49 回滚段落保留作历史记录。
