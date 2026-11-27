# 并行线 C：独立复核（只读审查，不改源码）

角色：独立检查者，不信任实施者自查。**不修改 backend/、frontend/ 任何源码**，只写复核报告。

必读：AGENTS.md、daily-simulation/REQUIREMENTS.md、daily-simulation/DECISIONS.md、SRS v1.4、SDD v1.3、设计说明书、ops/backend-opt-20261125/REPORT.md（第一轮）、ops/build-out-20261125/REPORT.md（第二轮进行中，以文件现状为准）。

任务：
1. 复核第一轮 9 个改动文件：逐项核对报告说法与代码实际是否一致（改密码事务、通知分页与 N+1 消除、发件箱分批、索引与迁移脚本幂等性、双库 schema 一致性）。
2. 复核第二轮已完成项（按 REPORT.md 勾选状态）：文档依据是否真实存在、实现与规格是否一致、前端↔后端接口是否对齐、同一流程首尾口径是否一致。
3. 全局扫一遍后端核心流程（报名/候补递补/通知矩阵/编辑活动）与 REQUIREMENTS 硬约束的符合性，发现问题给出文件:行号与复现思路，只记录不修。
4. 报告写 ops/build-out-20261125/REPORT-C-review.md：每项结论 通过/有问题（附证据），不要泛泛而谈。
