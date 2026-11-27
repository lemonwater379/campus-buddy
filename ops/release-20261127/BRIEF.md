# 发布程：v1.2.0 构建 + Azure PG 实库验证 + 腾讯云部署

用户 2026-11-27 已宣布额度恢复、项目暂停解除，并定：微软云（Azure）不再做展示部署、只作长任务机；展示只剩腾讯云。本程把第一、二轮本地改动正式发布到腾讯云，并在 Azure 上补做 PostgreSQL 实库验证。

## 先读
- `ops/build-out-20261125/REPORT.md`（两轮改动与最终状态、未执行项）
- `CHANGELOG.md`（版本规则与登记格式）
- `~/AGENTS.md` 的部署核验教训与 Azure SSH 教训（scp 单进程+唯一远程文件名；部署只认服务器实况：jar md5、systemctl ExecMainStartTimestamp、服务器本地 curl + 公网抓取；SSH 走出口代理 ProxyCommand、known_hosts 用 /home/hatch/.ssh/known_hosts）
- `daily-simulation/REQUIREMENTS.md` 硬约束速览

## 步骤
1. **版本号**：两轮含新功能（签到/出勤/评价/治理/信用/管理后台/受限会话等），按 CHANGELOG 规则升 minor → **v1.2.0**。同步 `backend/pom.xml`、`frontend/package.json`、`frontend/src/App.vue` 的 APP_VERSION（页脚显示「找个搭子 v1.2.0」）。CHANGELOG 追加 v1.2.0 条目：变更摘要 + 部署 jar md5（第 4 步算出后回填）；远端 commit 一栏先写「待推送后补登」。
2. **构建**：`mvn clean package`（注意过期静态文件教训：用 `jar tf` 核对 jar 内只有新哈希 JS、无旧文件残留）；单元测试全套跑一遍并记录（口径如实：run 总数/实际执行/skipped）。
3. **Azure PG 实库验证**（只测不展示）：SSH azureuser@40.74.66.63（key ~/.ssh/campusbuddy_key993.pem）。在服务器 PG 上建隔离测试库（如 cb_pgtest_20261127），用本轮 PG schema/迁移初始化；把新 jar 以测试实例方式指向测试库、监听 18080 启动；跑验收（可复用 ops/build-out-20261125/acceptance 的无重置套件，改 base URL 与 PG 口径；至少覆盖：启动健康、注册/登录、报名全流程、签到、评价、治理、信用、幂等、发件箱）；结束停掉测试实例并 DROP 测试库。**红线：绝不触碰生产库、绝不重启 campus-buddy 生产服务（8080）、绝不调用 /api/v1/demo/reset。** 结果逐项记录，失败如实写。
4. **腾讯云部署**（唯一展示目标）：ubuntu@43.143.97.80（key ~/.ssh/campusbuddy_tencent.pem）。
   - 部署前：**先 pg_dump 备份生产库**到服务器留底（数据库最高优先级）；记录迁移前关键表计数。
   - 应用本轮 PG 迁移（幂等脚本，来自仓库内第二轮交付的 PG 迁移文件；先在第 3 步的 Azure 测试库已验过同一套）。
   - 备份现行 jar；scp 单进程上传新 jar（唯一远程文件名），核 md5 后安装；重启 campus-buddy 服务。
   - 核验（只认实况）：服务器上 jar md5 与本地一致、systemctl ExecMainStartTimestamp 为本次、服务器本地 curl 健康、公网 https://tangyuxiang.xyz 返回 200 且页脚版本 v1.2.0、ICP 号与课程设计提示仍在；迁移后表计数核对（只增不减、种子与真实数据都在）；用演示账号做一遍登录+大厅+详情冒烟。
   - 任一步失败：用备份 jar + 备份库回滚，报告里写清回滚点。
5. **报告**：全部结果写 `ops/release-20261127/REPORT.md`：版本与 jar md5、单测结果、Azure PG 验证逐项结果、腾讯云迁移前后计数与核验清单、改动文件清单、待办（GitHub 推送与 CHANGELOG commit 补登由主助手随后处理，不要自己推 GitHub）。

## 纪律
- 不推 GitHub、不动 Azure 的展示部署（8080 生产服务保持原样运行旧版即可，不要给它换 jar）。
- 数据库动前必备份；迁移幂等；计数核对不上立即停并报告。
- 前后逻辑自查：版本号四处一致、页脚与 CHANGELOG 一致、迁移与 schema 一致。
