# 并行线 B：PostgreSQL 本地测试环境攻坚 + 第一轮改动双库复验

背景：第一轮报告（ops/backend-opt-20261125/REPORT.md）记录 A 库（PostgreSQL）因沙箱 root 且禁止切换用户而无法初始化，A 库验证未完成。本线只解决这个问题，**不改 backend/ 与 frontend/ 源码**；发现源码问题只记录、不动手。

任务：
1. 尝试在本地把 PostgreSQL 跑起来：可试用户命名空间（unshare -U）、已有 postgres 用户的其他提权路径、从可信来源获取便携 PG 二进制以非 root 方式运行等成熟办法；注意 AGENTS.md 的成熟方案优先。
2. 跑通后：用 A 库方式（PG、应用 8080）对第一轮 jar（SHA 见第一轮报告）+ 当前 backend 源码构建的 jar 做烟测：健康、注册登录、活动列表、通知分页、改密码事务复验（触发器法同第一轮）、发件箱索引迁移在 PG 上执行并 EXPLAIN 验证。
3. 数据纪律：只用 /tmp 下的隔离 PG 数据目录，绝不碰任何既有数据目录，绝不调用 /api/v1/demo/reset。
4. 结果写 ops/build-out-20261125/REPORT-B-pgtest.md：用了什么办法、每项验证的实测结果、仍跑不通的如实写明原因。
