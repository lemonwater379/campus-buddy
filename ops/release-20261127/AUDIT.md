# v1.2.0 发布一致性审计

审计日期：2026-11-27  
范围：本地只读核查 `backend/pom.xml`、`frontend/package.json`、`frontend/src/App.vue`、`CHANGELOG.md`、`ops/release-20261127/REPORT.md` 与本地 jar。未访问服务器，未改动代码。

## 结论

1. **三处版本号：通过。** `backend/pom.xml:14`、`frontend/package.json` 的 `version`、`frontend/src/App.vue:1268` 均为 `1.2.0`。

2. **CHANGELOG 与发布报告范围：部分一致，发布完成状态不一致。** `CHANGELOG.md:20-29` 存在 v1.2.0 条目，列出的活动/参与、治理/信用、幂等/通知可靠性及数据库迁移主题与本次 BRIEF 设定的功能范围相符，登记 MD5 也与本地 jar 一致。但 `REPORT.md:19、26-27、32` 明确记载验收仍进行中、部分 Azure 验收待执行、腾讯云部署尚未开始；因此 changelog 所列验证范围不能视为全部已完成的发布实绩。报告还同时在 `REPORT.md:17-18` 标注构建完成，在 `:25` 又将版本同步、构建和单测列为待执行，状态自相矛盾。不能据此认定 v1.2.0 已完成发布。

3. **Jar MD5 与静态资源：通过（以本地文件为限）。** 对 `backend/target/campus-buddy-1.2.0.jar` 现场计算所得 MD5 为 `615e4ad3fb9b7a4f8f76fd8c4b43cb16`，与要求值相同。环境没有 `jar` 命令，使用 `unzip -Z1` 检查归档目录：包内静态 JS/CSS 为 `index-C90UArt8.js`、`vendor-Iwy7w2vB.js`、`index-DEPVW7io.css`，与 `frontend/dist` 及 `backend/src/main/resources/static` 中列出的当前构建资源一致；未发现额外的旧哈希 JS/CSS 文件。此结论不代表服务器部署实况。

4. **报告改动文件清单：无法核对，审计项不通过。** `REPORT.md:35-37` 的“改动文件”一节内容仍为“待执行”，没有可供逐项抽查的文件清单。当前工作区的 `git status` 也无法提供变更基线（返回“not a git repository”）。因此不能验证报告所称改动文件与磁盘实际变更是否对应；仅能确认上述被点名文件和构建资源在磁盘存在，不能把存在等同于本次有改动。

## 总体判断

版本标记与本地构建产物的两个核对点通过；发布记录仍未收口：发布状态、验证进度与改动文件清单存在缺项或矛盾。应先修正并补全 `REPORT.md`，再判定发布一致性；本审计未尝试补写或推断缺失的发布事实。
