# R2：隔离候选库恢复入口

**状态：工具已实施、离线测试通过；真实双库恢复和实际 SQL 错误回滚尚未验证。不得当作恢复验收或生产操作批准。**

2026-11-20 本轮私有 JVM 重启被权限闸门拒绝；未重试、未换工具绕过。现有临时应用账号也没有新建候选数据库的权限：PG `rolcreatedb=false / rolsuper=false / pg_read_all_settings=false`；MySQL 仅 `cb_fix_verify.*`。没有扩大授权、重建管理员口令或变更认证。证据见 `backend/verification/resume-4/permission-block-20261120.md` 及该目录 `runs/cb-resume4-9yqcnb9b/logs/readonly-closeout-*.json`。

## 采用方案和边界

复用 Python stdlib、现有 `safe-manifest.py` 的确定性逐表摘要/不变量、官方原生 `psql`/`mysql`，不安装依赖、不引入恢复框架。官方行为参考：[psql 16](https://www.postgresql.org/docs/16/app-psql.html)、[MySQL implicit commits](https://dev.mysql.com/doc/refman/8.0/en/implicit-commit.html)、[InnoDB foreign keys](https://dev.mysql.com/doc/refman/8.0/en/create-table-foreign-keys.html)。本轮未重做联网调研，沿用已有作者报告的官方依据；Astra 已知403，未重试。

- `safe-restore.py precheck`：只做离线文件/参数检查，不读取口令、不执行原生客户端、不连接数据库。
- `safe-restore.py restore`：只允许 `127.0.0.1:5545` PG 或 `127.0.0.1:3308` MySQL。主机、端口、源库名及候选名在连接之前检查；共享端口拒绝测试只在离线做。
- 候选名须匹配 `cb_fix_restore_[a-z0-9]+(?:_[a-z0-9]+)*`，且与显式 `--allow-candidate` 中某个名字完全一致；PG 最长63字节、MySQL最长64字节。源库 `cb_fix_verify`、共享库与系统库均不能是目标。
- 仅对不存在的候选库执行 CREATE，不用 `IF NOT EXISTS` 掩盖竞争，不覆盖/复用/删除任何已有库。失败候选留在隔离状态，绝不自动删库或启动应用。成功只代表候选库内容核验通过，不意味着可接流量。
- 恢复前校验文件 SHA256/字节数、方言/端口/源库、对应方言 schema SHA256、正好24表、时区和五项不变量；复制输入到唯一证据目录后再次校验，只执行校验过的副本。
- PG 用 `psql -X -w -v ON_ERROR_STOP=on --single-transaction -f <已校验副本>`；拒绝 dump 内显式 BEGIN/COMMIT 等事务控制。原生客户端非零退出码直接保留；SQL错误3的控制流已模拟测试，**真实回滚/无部分提交未测**。
- MySQL DDL不承诺跨语句回滚，只能进全新候选。原生 mysqldump 的 `FOREIGN_KEY_CHECKS=0` 护栏不执行：对支持的原生单行命名 FK，将 ADD CONSTRAINT 推迟到全部数据导入后，以 `foreign_key_checks=1` 校验；约束不删除、不自动修孤儿。未知格式 fail-closed。已离线核对本轮 dump 的54条 FK 均保留，未在真实 MySQL 执行该重排。
- 导入后重新查询**完整表清单**，逐表计数和按主键稳定排序的行内容SHA256、六个业务锚点、方言版本、时区及五项不变量必须全等（唯一允许的变化为源库名改成显式候选名）。等计数但错行也拒绝。
- 只有全部断言与日志写入成功后，原子发布 `VERIFIED.json` 并打印 `SAFE-RESTORE VERIFIED`；所有失败为非零且无成功标记。恢复日志记录实际原生退出码、无口令的命令参数和阶段；不记录进程环境。源码中未实现任何应用启动/停止操作。

这是**可信本地产生的原生 dump** 的事故防护入口，不是 SQL 沙箱。不能处理外部/恶意 SQL，不能只因摘要相符就信任未知来源；修改 dump 后不得为未知内容随意重签。MySQL重排只支持本项目原生 mysqldump 格式。manifest 由可信封存数据/观测产生，不能用候选库自己产生的观测给自己验收。计数/摘要必须在无并发写者的源快照及候选库上采集。

## 依赖和凭据

- Python 3（本环境3.11以上），同目录 `safe-manifest.py`，项目两份 schema 与24表契约。
- 原生客户端的绝对路径显式传入，不下载、不依赖 PATH 搜索到的其他数据库版本。本环境 PG 示例 `/tmp/pgsql/usr/lib/postgresql/16/bin/psql`；MySQL `/home/hatch/workspace/.portable/mysql-8.0.28/bin/mysql`。`/tmp` 可消失，须由获准的环境恢复流程重备工具后传新绝对路径；恢复入口自身全部在 `backend/tools/`，不依赖 `/tmp` 内孤立脚本。
- `--runtime-root` 需要当前 runner 拥有的 resume-4 `.owner` 标记。工具检查实际端口/地址、时区/版本、datadir；PG 必须是该 root 的 `pg-data`，MySQL 必须是 `mysql-data`。临时数据库服务也必须另行核对PID/命令，工具不代管生命周期。
- 密码只接受当前进程环境 `PGPASSWORD` 或 `MYSQL_PWD`，不接受口令命令参数/文件，不打印、不写环境。调用方只能在已获授权的私有进程内存中传递。子进程环境重建：PG不继承PGHOST/PGPORT/PGDATABASE/PGOPTIONS/服务文件和交互rc；MySQL用 `--no-defaults`、空HOME/空login-path、TLS、禁用local-infile、无 `--force`。
- 恢复身份须另有对**指定候选库**的授权。PG需CREATE DATABASE以及读取datadir所需设置权限；MySQL需候选库CREATE和导入对象权限。这不是建议对现有应用账号提权。本轮没有这样的新授权，实际restore未执行。

## 本轮可安全重跑的命令（离线/只读）

在 `/home/hatch/workspace/campus-buddy`：

```sh
# 从既有封存观测生成新的v1 manifest，校验封存摘要，再离线precheck。
# 不覆盖原快照，不连接数据库。
python3 -I -B backend/verification/resume-4/precheck_sealed.py

# 全部原生客户端mock；不代表真实恢复/回滚验证。
python3 -I -B backend/verification/resume-4/test_safe_restore_offline.py

# 仅GET健康、查元数据与24表内容、不写库；须先确认仍是本轮私有runtime。
python3 -I -B backend/verification/resume-4/inspect_readonly.py
```

生成的v1 manifest位于 `backend/verification/resume-4/r2-offline/sealed-precheck-*/`；原封存仍在 `runs/cb-resume4-9yqcnb9b/snapshots/baseline/`。

未来**另获明确权限**后，restore命令结构为以下内容；这不是本轮已执行命令，不要在当前阻断状态下运行：

```text
python3 -I -B backend/tools/safe-restore.py restore
  --dialect pg|mysql --host 127.0.0.1 --port 5545|3308
  --candidate <已批准且不存在的cb_fix_restore_名字>
  --allow-candidate <同一显式批准名字>
  --snapshot <可信封存SQL绝对路径> --manifest <v1封存manifest绝对路径>
  --schema <schema.sql绝对路径> --schema-mysql <schema-mysql.sql绝对路径>
  --runtime-root <当前已核验owner的私有runtime绝对路径>
  --evidence-dir <已存在backend目录下的新唯一子目录绝对路径>
  --user <获准的候选库恢复身份>
  --psql <psql绝对路径> [--pg-lib-dir <必要的绝对库目录列表>]
  或 --mysql <mysql绝对路径>
```

不使用 `; echo done`、管道末端成功、`|| true` 等掩盖原生错误退出。工具无shell包装器，故 `bash -n` 不适用；Python语法检查和离线测试单独留痕。

## 本轮实际结果与待验证

- 初版35项离线测试全过；扩展后41项首轮40过/1失败：新自测错误地把原生dump的 `ALTER TABLE ... DISABLE KEYS` 也当成推迟的FK ALTER。仅改**本轮新自测**为精确匹配 `ADD CONSTRAINT`；没有改任何既有功能回归断言。失败日志完整保留在 `r2-offline/20261120-231214-b8f27e/`。
- 复核41项全过，最终日志 `r2-offline/20261120-232304-1d00f6/`；全部客户端mock。checksum篡改确实到checksum闸门；计数/等计数错行确实到比较闸门；模拟SQL错误使用校验正确的含错误SQL样本并确实到导入分支，不是被checksum提前挡下。
- 两份真实封存SQL的**离线precheck**均exit0，见 `r2-offline/sealed-precheck-20261120T151235Z-0b1794/`。没有执行恢复。
- 仍缺：双库真实成功恢复、PG实际SQL错误exit/回滚/无部分提交、MySQL实际失败候选隔离、真实恢复后的24表完整比较。本轮R2维持「修复中」，绝不以mock或离线precheck补作这些证据。
- `daily-simulation/RUNBOOK.md`、`DUAL-DB.md` 的历史共享/生产恢复片段未改；不能把新增入口说成所有旧恢复路径已修复。
