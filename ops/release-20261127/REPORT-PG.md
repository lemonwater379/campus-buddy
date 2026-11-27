# Azure PostgreSQL 隔离验收与清理报告

> 执行日期：2026-11-27。范围仅限 Azure 隔离环境；未执行腾讯云操作。

## 验收结果

| 套件 | 结果 | 证据 |
|---|---:|---|
| CEM08 签到/出勤/评价 | 51/51 通过 | `/home/azureuser/release-20261127-pgtest/acceptance-test_cem08.log`；SHA-256 `36f56e971cb24e5b3cc7c8ee82dfa8d8d3e3f0bfa68f1ca62e376fe2175048cb` |
| CEM09 治理 | 69/69 通过 | `/home/azureuser/release-20261127-pgtest/acceptance-test_cem09.log`；SHA-256 `cb09a6667799bfdb80a250d07137999cd64ff05c7a18937e33453da71ba841ca` |
| CEM10 信用 | 26/30；4 项失败 | `/home/azureuser/release-20261127-pgtest/acceptance-test_cem10.log`；SHA-256 `598ed943cded47f8a021d59ef7c47b6551b97b5613375ab2d8ac0aa35f5e1b2e` |
| 幂等回执 | 5 项通过后失败，runner exit 1 | `/home/azureuser/release-20261127-pgtest/acceptance-test_idempotency_atomicity_pg.log`；SHA-256 `1df99db98060845e1552d755caa550d43ef18cc6806d12c0f2ef880b63c4531f` |
| Outbox 发件箱 | 4 项通过后失败，runner exit 1 | `/home/azureuser/release-20261127-pgtest/acceptance-test_outbox_contract_pg.log`；SHA-256 `0e456f26574ac39103382dd0858d485c69b0cdf995c33c609c1e1fa520a852a8` |

每个 suite runner 在测试前均校验并恢复隔离库快照，报告的恢复计数为 `23/4/11/0/0/0`（用户/活动/参与/邀请/通知/反馈）。快照 SHA-256 为 `25c7ea4695617aec44c97890d8eb66a42b93784353cde6c2065b239f82d8a895`。

### 未通过项

- CEM10 的 4 项均与更正后的信用重算有关：更正后 fix 仍为 92 分而非预期 100；原缺席流水仍为 `ABSENT_VERIFIED`、delta=-10（预期豁免并重算）；更正后的到场流水导致总分 92 而非 100；预期的 1 条更正重算历史未生成。其他 26 项通过。
- 幂等组：回执写入故障时业务回滚、原键重试与重放、对象唯一性、过期版本冲突等前 5 项通过；纠正版本后重试编辑仍返回 HTTP 409 `CONFLICT`，未通过。
- Outbox 组：未发布通知不提前启动申诉时钟、旧定版事实不提前结算、发布与时钟更新故障回滚并退避、单条故障不阻断其他通知等前 4 项通过；解除故障后的重试未满足“首次可查询时间与申诉截止同时写入”断言，未通过。
- 幂等与 Outbox 的 PG 适配脚本原先不在远端测试目录，因此从仓库中现有验收逻辑临时适配后运行；测试完成后已移除脚本及其字节码，只保留验收日志。未修改产品代码。

## 清理与生产核对

- 测试实例以核对过的 PID/Jar/18080 监听身份停止；停止后 18080 无监听，suite 与验收进程均已结束。
- 隔离库 `cb_pgtest_20261127` 与角色 `cb_release_20261127` 已删除，并查询确认均不存在。
- 最终核对时本机 `127.0.0.1:18081` 无监听，SSH ControlMaster socket 也不存在；未发现活动的本地隧道。
- Azure 生产 `campus-buddy` 服务保持 active，`ExecMainStartTimestamp=Mon 2026-11-23 00:24:39 CST`；生产计数 app_user/activity/participation/notification 为 `24/5/14/14`，与基线一致。
- 未触碰 Azure 生产库或 8080 服务，未调用演示重置入口。

## 本程文件变更

- 新增本报告：`ops/release-20261127/REPORT-PG.md`。
- 未修改 `ops/release-20261127/REPORT.md` 或产品代码。
