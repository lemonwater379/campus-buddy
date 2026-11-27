# 紧急修复 FIX-1：SweepService 发件箱分批 SQL 的 PG 方言错误

来源：并行线 C 独立复核（REPORT-C-review.md §1 #4、§6）。第一轮把发件箱发布改成 `UPDATE notification ... LIMIT 500` 并声称「PG 未改对应语句」，但代码实际无条件执行该 MySQL 语法（backend/src/main/java/com/campusbuddy/service/SweepService.java:161-167），PostgreSQL 执行会报语法错误 — A 库（PG）扫任务命中到期 PENDING 通知时即触发。本代码尚未部署，必须在部署前修掉。

要求：
1. 先复现/坐实：静态确认该语句在 PG 下不合法（PG 不支持 UPDATE ... LIMIT），并在隔离 MySQL 副本上确认现状行为；PG 本地跑不起来（见 REPORT-B-pgtest.md），不要假装实测 PG。
2. 修复：改为双库都合法的分批发布实现，成熟方案优先 — 如 `UPDATE ... WHERE id IN (SELECT id FROM notification WHERE ... ORDER BY publish_at LIMIT 500)` 子查询式（PG/MySQL 通用），或按数据源方言分支；选型理由写进报告。保持每批 500、循环至无到期记录、行为与第一轮 P3 实测口径一致。
3. 验证：单元测试全套通过；在隔离 MySQL 副本上重跑第一轮 P3 场景（6000 条到期 PENDING，限时内全部发布、计划走新索引）；PG 侧给出语法合法性依据（官方文档/语法证据）并明确标注「PG 实库未测，待部署环境验证」。
4. 同步修正第一轮报告口径：在 ops/backend-opt-20261125/REPORT.md 末尾追加勘误节，写明原声明与代码不符及本次修复，不改原正文。
5. 结果写 ops/build-out-20261125/REPORT-FIX1.md。不部署、不推 GitHub。
