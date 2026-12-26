# 耗易达 ERP：从 ERPNext 切换到华夏ERP（jshERP）

日期：2026-12-25。状态：**迁移第 1 阶段（平台切换/可登录开发站）已完成；需求功能尚未逐项移植。**
本文记录的事实以实际检查为准，不表示所有需求已在华夏ERP实现或通过。

## 上游与许可

- 上游：[jishenghua/jshERP](https://github.com/jishenghua/jshERP)，现名管伊佳ERP（原名华夏ERP）。
- 采用 `master` 提交 `53301dbbee29674f99e543041530d06dd9241f2a`（2026-12-24，pom 版本 `3.6-SNAPSHOT`）；
  最新 GitHub Release 是更早的 `v3.5`，本开发站以该 `master` 源码构建。
- 仓库 `LICENSE` 为 **Apache License 2.0**，README 也明确“100%开源，遵守 Apache-2.0协议，企业可以商用”。
  上游 LICENSE、README 未改动；后续我们新增的代码保持同样许可并注明基于该上游。
- 技术栈：Spring Boot 2.0.0、MyBatis(-Plus)、JDK 8、Vue 2.7.16、Ant Design Vue 1.5.2、MySQL、Redis、Nginx。

## 旧 ERPNext 的处理（已执行）

按用户 2026-12-25 的直接授权，旧平台不再作为开发/运行目标：

- 旧 ERPNext 的 15 个 dev/QA 容器、`hyd_dev_*`/`hyd_qa_*` 卷与网络、`hyd-dev-local` 镜像及其
  旧 Frappe/ERPNext 镜像/缓存已停止并删除；Docker prune 回收 1.766GB。
- VM 上的 `/home/erp/hyd-dev`、`~/hyd-shared`、`git/haoyida-erp.git`、旧 state、旧备份包已删除；
  `hyd-lan` 的 80 端口代理停用并禁用；新 Nginx 接管 80。
- 本地 `D:\CodexWork\haoyida-erp` 活动仓库已删除。为防不可恢复损失，只保留了一个本地退役归档
  `D:\CodexWork\_archive\haoyida-erp-erpnext-retired-20261225.tar.gz`（不属于新仓库，未上传）。
- 需求原文 `REQUIREMENTS.md` 与协作约定 `DEEPSEEK.md` 已复制到本目录，作为继续开发的业务依据。
  旧实现（Python/Frappe JS）不迁移到新仓库；需要时只按需求在新平台重做，不把旧代码当作新平台实现。

## 开发/验证站（已部署，合成测试数据）

- 内网入口：`http://192.168.1.106/`（仅当前内网开发验证，不宣称生产就绪）。
- 租户用户 `jsh` 已改为强随机密码；只保留该管理员用于开发联调（显示名“耗易达管理员”）。
  种子用户 `admin` 的初始密码也已重置为强随机密码；`test123` 已封禁。全部随机密码只在
  VM 的 `/opt/huaxia/application.yml`（600）和本地不复用的临时记录中，**未写入仓库或本文**。
- 合成公司名已从“公司test”改为“耗易达模拟商贸甲”。测试数据是 **jshERP 原始种子数据**，
  并未导入旧 ERPNext 的合成单据，也不是生产账套。
- 后端：`/opt/huaxia/jshERP.jar`，systemd 单元 `huaxia-backend.service`，JDK8，`127.0.0.1:9999`；
  配置 `/opt/huaxia/application.yml`（600），MySQL 专用最小权限用户 `jsh_app@localhost`。
- MySQL：Ubuntu 26.04 的 `mysql-server` **8.4.13**，数据库 `jsh_erp` 导入上游 `jsh_erp.sql` 32 张表；
  Redis **8.0.5** 设 requirepass，只监听本机默认端口；Nginx 1.28.3 提供 Vue `dist` 并反代
  `/jshERP-boot/` 到 9999。MySQL/Redis 端口未向 LAN 开放。
- 构建记录：Temurin JDK8u514 + Maven 3.8.6 `mvn -DskipTests package` 成功；
  Node 20.17.0 / npm 10.8.2 `npm install` 后 `npm run build` 成功（需
  `NODE_OPTIONS=--openssl-legacy-provider` 配合旧 Webpack）；生成 Vue `dist` 与 fat jar。
  Maven 使用可访问的国内镜像才完成依赖解析。Windows 的 D: 盘上 JDK8 报 target 目录“拒绝访问”，
  改用 C: 工作副本构建成功；这是本机环境现象，不作为项目已解决项。
- 健康验证：`GET /` 200、`/jshERP-boot/doc.html` 200；通过登录页真实验证码完成浏览器登录，
  跳转 `/dashboard/analysis`，页面出现“首页/零售管理/采购管理/销售管理/仓库管理/财务管理/
  报表查询/商品管理/基础资料/系统管理”和中文仪表盘；非登录态未当作已验证。
- 2026-12-25 在 VM 上用 `tests/haoyida/smoke_live.py` 跑通可复跑的活站冒烟（标准库 Python）：
  正常 `randomImage` 验证码 → 登录拿 token → `getUserSession` 身份一致 → 读商品/单位列表
  （9/4）→ 健康端点 UP；输出 `SMOKE_OK login=jsh user=耗易达管理员 materials=9 units=4 health=UP`。
  它只读，不创建业务单据，不能替代业务流程/权限/财务验收。
- 后续增强并重跑冒烟（2026-12-25）：确认静态管理页可加载；未带 token 访问
  `haoyida/customer-price/list` 被后端 `loginOut`（HTTP500）拒绝；登录后能读取
  客户价列表与客户信用状态。输出
  `SMOKE_OK login=jsh user=耗易达管理员 materials=9 units=4 health=UP extensions=OK`。
- 首张合成业务单据已通过原生 API 创建并回读：销售订单 `XSDD00000000674`（id 277），
  客户1、1 件衣服、单价 14、税率 12%、税额 1.68、状态 0（未审核）；明细见
  [合成业务冒烟-销售订单-20261225.md](合成业务冒烟-销售订单-20261225.md)。
  后续已审核该订单（status 1）、创建并审核关联销售出库 `XSCK00000000675`（id 278），
  订单变为 status 2。**但该流程暴露 seed 库存不一致：写单前回读库存 5，建出库后变 -1
  （期初库存表为空、minusStockFlag=1 允许负库存）。不能算库存闭环通过，未收款/未验证
  成本利润。**随后用原生采购入库 `CGRK00000000676`（id 279，供应商1，10件×12元）
  建立库存，保存后库存变为 **9**（0期初+10入库-1出库），审核后仍 9。随后按
  `getStatementAccount` 实际待付款清单确认采购应付120（注意不是 info 的静态 allNeedPay=4），
  并通过原生付款120（FK00000000677/id127）与收款14（SK00000000678/id128）把供应商1/客户1
  的待付/待收清零，账户1余额100→-20→-6。详见
  [合成业务冒烟-采购入库-20261225.md](合成业务冒烟-采购入库-20261225.md)。
  应收/应付对账在合成链路已一致；总账/成本/利润/退货/发票仍未验。
- 首个业务缺口模块已实现并实测：客户专属价格 v0.1（新表 `jsh_haoyida_customer_price`、
  租户隔离服务、`/haoyida/customer-price/{effective,list,save}` API，接入销售取价；
  客户58/衣服/件 13.50 优先于原生 14，过期回退 14、price=0 拒绝、客户59 不受影响）。
  后端之外已加独立最小管理页 `/jshERP-boot/haoyida-admin.html`（客户价/信用账期查看、
  保存、信用状态、到期日；不在原生菜单）；仍缺细粒度权限、审批/历史或保存端价格校验。详见
  [客户专属价格-v0.1.md](客户专属价格-v0.1.md)。
- 客户信用/账期 v0.1 + 新出库信用拦截：新增 `jsh_haoyida_customer_term`
  与 `/haoyida/customer-term/{get,list,due-date,save}`；dev 实测客户58设置额度500、账期30天，
  2026-12-25 → 到期日2027-01-24，负额度被 code400 拒绝。后续又接入**新增销售出库**的
  信用检查：发现并修复 raw allNeed 未计算的漏拦 bug 后，520 应收 + 14 新出库被50991拒绝；
  结清后500应收（正好等于额度）允许、再14被拒。后补编辑增量拦截和并发行锁：**其它入口与
  多实例/压力仍未覆盖**
  已有独立最小管理页做配置与实时状态查看，但没有逾期清单、催收/审批或账龄规则；**详见
  [客户信用与账期-v0.1.md](客户信用与账期-v0.1.md)。
  新增只读 `customer-term/credit-status`，实测客户58 `outstanding=500, creditLimit=500,
  availableCredit=0, overLimit=false`。
  随后补了**编辑既有销售出库的增量检查**：把500改为600被50991拒绝、降到400允许并同步应收、
  3秒后恢复500成功；快速重提曾被原生8500032防重复提交拦截（非信用错误）。
  并发：add/update改为READ_COMMITTED并在额度检查时SELECT客户行FOR UPDATE；两个线程同时
  新增10元（当时应收486、可用14），结果691被50991拒绝、692成功，应收变496、库存0，
  **只成功1单**。后补销售订单占用：草稿/已审核/部分履约按表头剩余金额占用，
  `credit-status.openOrderAmount` 已加；客户59临时额度650下新增订单704成功→占用40可用10，
  下一个705被50991拒，编辑704排除自身成功，两并发订单706/707仅1成功。**仍非行级精确占用**；
  订单其它入口/编辑并发/压力未验。详见[订单信用占用-v0.2.md](订单信用占用-v0.2.md)。
  后续修复出库检查遗漏的订单占用：未关联出库708（31元）在授信650/应收600/订单占用20时被拒；
  关联订单696的出库709（20元）成功后应收620、订单占用0、可用30（不双计）。
  部分关联出库714（10元）后应收610、订单占用10、订单status3；再出715（10元）后
  应收620、订单占用0、订单status2，并已删除测试草稿/临时额度恢复原状。
  另发现把关联出库297的link移除后订单289仍status2（应收650/订单占用0）；
  已加护栏禁止修改已关联订单出库的link并复测（XSCK713被500拒、状态不变），
  换客户已做正反例：59的360元草稿改到已满的58被50991拒；临时58授信1000时改成功，
  58应收500→860、59应收600→240，已改回并恢复授信500。未关联改关联尚未完整验。
  详见[出库关联订单修改防护-20261225.md](出库关联订单修改防护-20261225.md)。
- 首批代码改动：新增匿名 liveness 探针 `GET /jshERP-boot/haoyida/health`（只报进程存活，
  不连库/不泄露数据），并在 `LogCostFilter` 的免登录白名单中精确加入该路径。
  `HaoyidaHealthControllerTest` 通过 Spring MVC standalone 验证 JSON（1 测试通过）；
  移除了上游 `maven-compiler-plugin` 固定 `<skip>true</skip>` 以便真正编译/执行测试。
  `mvn -Dtest=HaoyidaHealthControllerTest test` 与重新打包成功；重启后约 **75.7 秒**
  探针返回 200：`{"status":"UP","service":"haoyida-erp","platform":"jshERP","timestamp":"..."}`。
  随后再次用真实验证码浏览器登录成功（显示“耗易达模拟商贸甲 / 耗易达管理员”）。
- 多单位实测与修复：种子单位15“个/(箱=12个)”+商品579买/卖1箱→基础数量12、库存正确；
  但首测发现箱单价直接覆盖默认“个”价（20→240、30→360，放大12倍）并致 allPrice 2880 错误。
  **已修复** `updateMaterialExtendPrice`：保存前按 ratio 归一化为基本单位价；用商品577复测：
  采购1箱120→stock12、purchase仍10、allPrice120正确；销售1箱240→stock0、wholesale仍20。
  已定向修复579被污染的默认价20/30。详见 [多单位换算实测-20261225.md](多单位换算实测-20261225.md)。
- **风险/未验**：第一次启动日志为 `Started ErpApplication in 756.253 seconds`，启动阶段 JVM
  高 CPU；本轮重启后到探针就绪约 75.7 秒（改善可能只是 JIT/缓存冷热不同），未查清首次慢的
  根因，也未做多次重启/长期运行稳定性/并发测试。MySQL 8.4 / Redis 8 高于上游推荐
  8.0.24 / 6.2.1，只是本轮在 Ubuntu 26.04 上跑通种子/登录，不表示兼容性全部验证。
  仍使用上游默认 Fastjson 1.2.83、Spring Boot 2.0 等旧依赖；生产前必须做安全审计与升级评估。

## 需求迁移对照（现状 → 下一步）

上游页面/源码现有模块：零售、采购、销售、仓库、财务、报表、商品、基础资料、系统管理。
数据库已有客户/供应商、仓库、商品、单位、期初库存、单据、收付款、账户、角色、用户、租户等表。
**模块存在 ≠ 耗易达需求实现或验收通过**；以下全部是从 0 开始的新平台对照，不沿用 ERPNext
的“已完成”结论。

| 耗易达需求 | 华夏ERP可承接的基础（已有源码） | 当前判定/下一步 |
|---|---|---|
| 商品、多规格、多单位、条码、批次序列号 | 商品/单位/属性/多规格/批次序列号等表与菜单存在 | 待逐项用合成样例重新验收单位换算、条码唯一性、期初成本 |
| 采购订单、入库、供应商价、退货 | 采购管理和供应商基础资料存在 | 待验证多单位取价、部分到货、应付/发票衔接；不能声称已迁移 |
| 快速开单、客户独立价、客户账期 | 销售单页及进/销/零售价字段存在；客户取价原生只有“客户最近成交价”或统一批发价 | 原生无客户价目表/有效期/账期；已自研客户专属价格 v0.1（API+取价集成+独立最小管理页）与信用账期 v0.1/出库信用拦截；细粒度权限、审批、价格保存校验仍缺 |
| 客户信用额度、账期、结算日、逾期催收 | 种子表没有客户信用/账期字段；对账单可查真实应收/应付 | 客户信用/账期 v0.1/v0.2 已建 API+新增/编辑出库拦截+订单占用+多组并发；逾期清单、催收、结算日和审批仍缺 |
| 库存、调拨、盘点、可用量/部分履约 | 仓库、库存、出入库菜单存在 | 待检查多仓、调拨、盘点、可用量与预留；原 HYD-026 的验收不继承 |
| 订单利润、经营费用、老板看板 | 有 dashboard、financial、report 模块 | 待按需求重做订单成本、运费、月结和看板指标 |
| 打印（送货单/三联/针式连续纸） | bill 页面与打印配置待查 | 重新实测纸张、模板与浏览器打印；原打印结论不迁移 |
| 中文界面、操作体验 | 默认简体中文、原生菜单为中文 | 新建任何自定义界面必须同时提供中文；不沿用 ERPNext `zh.csv` 补丁 |
| 数据导入/导出、期初、对账、备份 | 有 SQL 种子和基础导入/报表入口 | 重新设计期初导入校验与回滚，先合成数据后生产；旧 HYD-031 样例不能直接导入 |
| 多公司/公司间业务、权限分工 | 源码有 `jsh_tenant`（SaaS租户）和角色/用户关系 | **重要差距**：租户不等于集团多公司。需评估公司级隔离、共享主数据、内部交易/抵销；不能假设现成支持 |
| 开源、可维护 | 上游 Apache-2.0，允许商用 | 建我们自己的公开 fork 和变更记录；见下节 |

下一阶段先做 **需求差距审计**（按 `REQUIREMENTS.md` 一条条落成对照，不再以旧任务号声称完成），
再选最高价值、可独立验证的小功能以“华夏ERP模块 + 测试 + 中文说明”方式实现。v0.1 静态审计
已写入 [需求差距审计-v0.1.md](需求差距审计-v0.1.md)，包含原生候选、明确缺口和待动态验证项目。

## GitHub 开源状态（已发布）

- **公开仓库：https://github.com/2451067095/haoyida-erp**，默认分支 `feature/haoyida-migration`。
  本地分支同名，`origin` 仍指向上游 `https://github.com/jishenghua/jshERP.git`；
  新仓库 remote 为 `haoyida`。上游 commit 固定为上面列出的 SHA，便于审计差异。
- 2026-12-25 用户在本机 Edge 真实登录 GitHub 账号 `2451067095`；其后 GitHub CLI v2.108.0
  通过 device flow 获授权，用 `gh repo create --public` 创建新仓库并推送分支。
  首次推送的本地 HEAD 为 `f6fad14`（26 个我们的提交）；之后文档更新继续推同分支。
  GitHub API 回读仓库 `private=false`、`default_branch=feature/haoyida-migration`，远端提交
  SHA 与本地 HEAD 一致。发布记录与细节见[开源发布记录](开源发布准备-20261225.md)。
- 之前确实没有可用写权限；本次是用户实际完成浏览器登录并授权后才成功，不伪报。
- 当前是 public 的**独立新仓库**（不是 GitHub 网页 fork 按钮的 fork），保留上游 Apache-2.0
  `LICENSE` 和原作者署名；没有提交实际密码、数据库导出、私有业务数据或 SSH 私钥。

## 部署摘要（不含密码，供复现）

1. 用 JDK8/Maven 构建 `jshERP-boot` 得 fat jar；用 Node20 构建 `jshERP-web/dist`。
2. Ubuntu 安装 `mysql-server redis-server nginx openjdk-8-jre-headless`；建专用数据库用户；
   导入 `jshERP-boot/docs/jsh_erp.sql`；配置强随机数据库/Redis 密码。
3. 复制 jar 到 `/opt/huaxia/jshERP.jar`、前端 dist 到 `/opt/huaxia/frontend/`；
   `application.yml` 用独立 600 文件，JDBC URL 增加 `allowPublicKeyRetrieval=true`（适配本机
   MySQL 8.4 默认 `caching_sha2_password`）；创建上传/导出/临时/日志目录并交给运行用户。
4. systemd 运行 Java（`-Xms256m -Xmx1024m`），Nginx 80 服务静态文件并反代
   `/jshERP-boot/` → `http://127.0.0.1:9999/jshERP-boot/`，使用 history fallback `/index.html`。
5. 登录页验证码由 `/jshERP-boot/user/randomImage` 生成并保存在 Redis `captcha_codes:<uuid>`；
   验证登录用真实验证码，不关闭 `checkcode_flag` 来走捷径。

首个**同机备份/临时库恢复**已完成（32张表名单及14张关键表行数一致，临时库已删除，详见
[备份恢复演练-20261225.md](备份恢复演练-20261225.md)）；但这只是开发站基线，**没有**异机/异地
副本、加密归档、完整 runtime-files 的从零重建、定时任务或告警。**未做**：重启速度优化、
HTTPS、生产域名、权限矩阵、安全扫描、全量并发/压力、MySQL 8.0.24 精准复现、旧 ERPNext 数据
迁入（没有把旧平台交易数据导入；如要迁，先重新确认数据范围和映射）。
- 扩展表加入后已复验：新备份 `20261225-round17` 恢复临时库 `RESTORE_OK tables=34`
  （上游32+扩展2），扩展价/账期表1/1、depot_item 10/10、account_head 3/3；
  并重新跑通 `SMOKE_OK login=jsh user=耗易达管理员 materials=9 units=4 health=UP`。
- 销售退货实测：`XSTH00000000690`（id287，退货1件14元，关联XSCK00000000684）审核后，
  商品619库存0→1、客户58应收500→486，`returnDebtMoney=14`。
  记录一个合成 payload 错误：首用 discountLastMoney=-14 导致应收反增到514（原生SQL
  是减 returnDebt，不是bug）；改成正数14后正常。详见
  [销售退货实测-20261225.md](销售退货实测-20261225.md)。
- 销售订单分批履约实测：`XSDD00000000696` 2件订单审核后状态1；
  `XSCK00000000697` 出1件→状态3，`XSCK00000000699` 出剩余1件→状态2，两批库存0→-1→-2。
  错误 pre/finish（pre=1,finish=1）被85000014拒。两次出库仍是status0时订单已变完成；
  随后删除草稿：删第二张→订单2→3、应收620→610、库存-2→-1；再删第一张→订单3→1、
  应收610→600、库存-1→0。即草稿删除会回退，但审核后的反审核/删除未测；
  不能把该流程当完整库存预留。详见
  [分批履约测试-20261225.md](分批履约测试-20261225.md)。
- 订单贡献利润 v0.1（只读）：`POST /haoyida/order-profit/calculate` 按需求
  500-400-30直接费10得商品毛利100、毛利率20%、贡献利润60、finalNetProfit=false；
  `GET .../sales-out?number=` 从原生销售出库算净收入/成本（278：14/12/毛利2；
  284：360/240/毛利120）。不写账，未验证税金口径/退货/费用分摊/企业净利润。
  详见[订单贡献利润-v0.1.md](订单贡献利润-v0.1.md)。
- 订单直接费用持久化 v0.1：迁移003新增 `jsh_haoyida_order_cost`（5类费用唯一键）；
  `/haoyida/order-cost/list|save`，利润接口把启用费用与手工传入的费用相加。
  XSCK00000000687存delivery30/packaging5/commission2后贡献利润120→83；disable配送后113；
  非法类型/负金额400。final6备份恢复35表，order_cost3/3、jsh_log101/101；活站冒烟通过。
  详见[订单直接费用-v0.1.md](订单直接费用-v0.1.md)。
- 单元测试：`mvn test` 共6项通过（健康探针1、到期日2、订单贡献利润纯逻辑3）。
- 未登录防护：活站冒烟对11个扩展GET（客户价/账期/信用、利润算例/客户/汇总/商品/仓库、
  订单费用、经营费用列表与汇总）及POST利润算例验证都返回HTTP500正文loginOut；
  静态管理页可打开但无token取不到数据。
- 非管理员写拒绝后补：临时解封test123做普通用户会话（已恢复封禁/原哈希），
  可读订单直接费用3条与期间费用3条，但两处POST写均403（管理员专属）；
  拒绝后期间费用合计1700/3条未变；临时会话key删除后旧token被拒。
- 公开预发布更新：已发布 `haoyida-v0.1-dev-preview.4`（Pre-release），tag指向
  `a35d0ce244f1417053d63918ed9407a7ed60f780`，README已指向；仍非生产版。
- 开发工作站保留一份已校验final8备份归档（不在公开仓库）：外层SHA256 f2572fd1...a013，
  内包sql.gz/runtime哈希均与manifest一致；未加密、非生产级异地灾备。
- 多公司现状评估：36表31有tenant_id、0有company_id，jsh_tenant是许可记录；
  A同tenant加company_id/B每家一个tenant再建集团层/C独立实例三案对比，
  推荐先业务确认再选择；**未实现、未改数据模型**。
- 无价送货单 v0.1：原生 `bill_print_flag=0`、`bill_print_url`空、无pro_url，未启用原生三联。
  新增只读 `/haoyida/delivery-note/data` 与独立 `haoyida-delivery-note.html`，
  SQL不查价格/金额/优惠/欠款/税等列；Playwright验证3联、无敏感词、A4 PDF3页、无console error；
  未做针式实机、带价联、Logo、明细分页或打印审计。详见[无价送货单-v0.1.md](无价送货单-v0.1.md)。
- 最新回归 final9：备份恢复 `RESTORE_OK tables=36`；材料9/9、扩展14/14、出库头/明细24/24、
  订单直接费用3/3、期间费用3/3、jsh_log120/120；仍是同机恢复。
- 敏感读权限收紧：订单利润全部GET+POST算例、订单直接费用list、期间费用list/summary改为
  仅租户管理员；普通test123重测均403，客户价/信用/无价送货单200；管理员冒烟仍通过，
  test123已恢复封禁原哈希并清会话。仍缺细粒度角色与原生报表审计。
- 上线评审（HEAD bddef709，77 commits）：**NO-GO**，已列P0/P1阻断和待业务决策；
  当前仅可开发验证，不得真实账套或生产切换。
- 汇总口径补充：利润4个汇总接口支持`onlyAudited=true`（默认false）；
  当前实测仅已审核2张→净514/成本36/毛利478/贡献478；默认全量仍7张/1648/1119。
- 高危越权修复：普通test123可调原生resetPwd重设同租户管理员jsh密码（已实测确认，
  随后恢复）；已加租户管理员/同租户/超管校验及updatePwd仅本人限制。
  修复后普通请求被拒且jsh哈希不变，管理员重置仍可用；test123从final10恢复原MD5/封禁。
- 继续加固7个原生用户管理写接口（add/update/delete/deleteBatch/addUser/updateUser/
  batchSetStatus）：统一要求租户管理员/超管；test123调batchSetStatus返回403。
  未做全量原生授权审计，仍缺RBAC；详见[原生用户管理接口授权加固-20261225.md](原生用户管理接口授权加固-20261225.md)。
- 预发布preview.5已发布（Pre-release）：tag指向`72b7699b`，包含送货单/权限/PBKDF2/
  resetPwd修复；NO-GO不变。记录在[开源发布准备](开源发布准备-20261225.md)。
- 角色管理写接口加固：role add/update/delete/deleteBatch/batchSetStatus加管理员守卫；
  test123调用batchSetStatus返回403，jsh哈希/test123状态已恢复、管理员冒烟通过。
  其余原生权限/配置接口仍未全量审计。
- 功能菜单写接口加固：function add/update/delete/deleteBatch加管理员守卫；
  test123调function/add返回403“仅租户管理员可管理功能菜单”，账号状态恢复；仍未全量审计。
- 系统参数写接口加固：systemConfig add/update/delete/deleteBatch加管理员守卫；
  test123调systemConfig/add返回403“仅租户管理员可管理系统参数”，jsh PBKDF2/test123封禁状态保持。
- 平台参数写接口加固：platformConfig add/update/delete/deleteBatch/updatePlatformConfigByKey
  加管理员守卫；test123调add返回403，管理员冒烟通过；其它管理接口仍未审计。
- 租户管理写接口加固：tenant add/update/delete/deleteBatch/batchSetStatus仅平台超管允许；
  test123返回403“仅平台超级管理员可管理租户”，jsh普通业务冒烟仍通过；未用超管实测。
- 管理页新增贡献利润汇总面板：默认2026-12客户2行、合计净1648/成本492/毛利1156/
  贡献1119；切仅已审核→514/36/478/478。Playwright无console error，无写操作。
- 多公司需求更新（2026-12-26）：用户确认“共享库存池”，即各公司共享仓库库存、
  数量不按公司拆分、单据按公司核算收入/应收/利润；方向为同tenant加company_id。
  成本/库存资产归属未确认。先落公司主档：迁移006建`jsh_haoyida_company`并种入DEFAULT，
  `company/list|save`实测可用（新建TEST-B/重复code400/切换默认/清理，最终1条）；
  **未改共享库存和业务单据**。详见[多公司共享库存池-方案-v0.2.md](多公司共享库存池-方案-v0.2.md)、
  [公司主档-v0.1.md](公司主档-v0.1.md)。
- 密码升级已接入普通登录：迁移005扩password列至255；jsh首次MD5登录升级为PBKDF2（87字符），
  二次PBKDF2登录通过、错密码拒绝；test123改密旧密码失败/新密码成功且已恢复原hash/status。
  微信绑定保留MD5、仍无HTTPS/限速；详见[密码存储升级-方案-v0.1.md](密码存储升级-方案-v0.1.md)。
- final10恢复：`RESTORE_OK tables=36`；密码升级后材料9/9、扩展14/14、头/明细24/24、
  订单直接费用3/3、期间费用3/3、jsh_log133/133，Maven 9项通过。
- 公司主档final11恢复：`RESTORE_OK tables=37`，`jsh_haoyida_company1/1`、
  头/明细24/24、订单费用3/3、期间费用3/3、jsh_log160/160；`20261226-company-final`。
- 2026-12-26补充确认：多公司共享库存采用**集团统一成本池（管理口径）**：
  同仓同商品共享移动平均成本，采购成本入池、销售按共享池成本计所属公司销售成本；
  库存资产只做集团层面管理口径，不宣称正式公司资产负债核算。单据归属/共享成本计算尚未实施。
- 多公司二期部分实现：迁移007给`jsh_depot_head.company_id`回填全部24行到默认1；
  `addDepotHeadAndDetail`/`batchAddDepotHeadAndDetail`按请求头`X-Haoyida-Company-Id`
  或默认公司归属；实测临时订单302(company3)创建归属成功后清理。
  新增`order-profit/by-company`管理员只读汇总；临时公司5下doc284得出公司1贡献1036/
  公司5贡献83、合计1119；已恢复doc284=1、唯一公司DEFAULT。共享库存未拆、收付款/
  客户价/账期/成本池代码未改，仅部分实现。详见[公司单据归属-v0.1.md](公司单据归属-v0.1.md)。
- 单据归属后备份`20261226-doc-company-final`恢复`tables=37`、公司1/1、
  头/明细24/24、订单直接费用3/3、期间费用3/3、jsh_log166/166。
- `/order-profit/summary`扩展`groupBy=company`并委托by-company；管理页分组下拉新增公司。
  实测单DEFAULT公司一行7张/净1648/成本492/毛利1156/贡献1119；Playwright UI通过。
- 收付款单据归属：迁移008给`jsh_account_head.company_id`回填3条到默认1；
  `addAccountHeadAndDetail`按请求头`X-Haoyida-Company-Id`归属。临时公司7下创建
  `SK00000000718`id131得到company7、delete返回200后物理清理回3条/1公司；
  未实现公司收付款报表/account账户隔离。备份`20261226-acct-company-final`
  恢复`tables=37`、account_head3/3、jsh_log171/171。
- 共享成本口径核查（2026-12-26）：用户确认粒度**按商品跨仓共享移动平均**。
  查原生`move_avg_price_flag=0`当前用最近采购价；`updateUnitPriceByMId`按material_id
  全仓更新、`getCurrentUnitPriceByMId` limit1，天然跨仓共享。要落地需切换flag并重算/
  复核current_unit_price；**尚未切换、未重算**。详见[共享成本池核查-20261226.md](共享成本池核查-20261226.md)。
- 共享成本受控重算：新增管理员`/haoyida/cost-pool/status|recalculate`。9个商品重算成功，
  但有库存的568/570/588无期初成本/历史→算出0；恢复重算前current_unit_price、flag仍0，
  **未切换**。缺期初成本是新的数据阻断；重启health曾用171.8s未定位。
- **共享移动平均已启用（2026-12-26晚）**：用户确认568=11/570=8/588=11按采购价暂定期初；
  迁移009补initial_cost_price和4条initial_stock，重算后568/570/588=11/8/11、619=12；
  `systemConfig/update`（id11）切moveAvgPriceFlag=1并验证status=true；迁移010记录。
  受控测试：临时把568采购价改99，创建草稿销售出库719(id303)库存成本仍=11；
  删除后库存/outstanding复原，物理清理303，purchase_decimal恢复11。
  备份`20261226-moveavg-final`：`RESTORE_OK tables=37`，initial_stock4/4、
  head24/24、account_head3/3、company1/1、jsh_log178/178；冒烟通过。
  历史成本未重算；仅测568出库，退货/负库存/多单位/含税成本未验。
- 用户反馈自研页面UI撕裂；接入原生菜单：`jsh_function`新增`0900耗易达扩展`/`090001耗易达工作台`
  （id262/263，IframePageView，admin角色RoleFunctions追加）；菜单路由
  `/haoyida/workbench/embed`配前端static redirect，刷新仍保留原生壳。
  页面隐藏嵌入时重复header、改Ant主色、加sticky快捷导航；Playwright验证菜单/iframe/刷新。
  备份`20261226-ui-final`恢复tables=37、jsh_function67条、jsh_log179/179；仍非真正Vue页面。
- 工作台进一步改为标签页（默认价格，切换订单费用/期间费用/汇总/公司/信用与到期），
  新增“公司主档”UI可加载/编辑/新建公司；Playwright菜单内创建UI-TEST id8成功并清理，
  恢复仅DEFAULT、头company_id全1；截图12/13。仍是iframe静态页。
- 工作台再加“共享成本池”标签：显示flag=1/粒度/缺成本商品/跨仓当前成本表，
  Playwright点重算成功9/9、值不变（568=11/570=8/588=11/619=12）；截图14。
- 信用占用明细：credit-status新增`openOrders`与`openOrderCount`；实测客户59一笔
  XSDD...696，订单20/已履约0/剩余20，与openOrderAmount20一致；客户58空。只读说明，不改计算。
- 按客户贡献利润汇总 v0.1：只读 `GET /haoyida/order-profit/by-customer?beginDate=&endDate=`。
  2026-12区间实测：客户58净销售额1048/成本132/毛利916，客户59净600/成本360/直接费37/
  贡献203，全客户合计净1648/成本492/毛利1156/贡献1119；加日期过滤无数据返回空。
  含草稿、不冲退货、未验含税/成本法/其它维度。详见[客户贡献利润汇总-v0.1.md](客户贡献利润汇总-v0.1.md)。
  后补通用 `/order-profit/summary?groupBy=customer|salesman|month&beginDate=&endDate=`：
  12月month→2026-12一行合计贡献1119，salesman→未指定一行相同合计（合成数据未填业务员），
  customer两行同原接口；非法groupBy返回400。其它维度未做。
- 商品毛利汇总 v0.1：只读 `/order-profit/by-product?beginDate=&endDate=`，按material_id汇总。
  12月候选3产品：619净1048/成本132/毛利916，579净360/成本240/毛利120，
  577净240/成本120/毛利120；去重7单合计净1648/成本492/毛利1156/70.15%。
  headerNet=1648无未分摊表头优惠；直接费用未分摊、未验整单优惠；首次totals count null已修复。
- 企业经营费用 v0.1：迁移004新增 `jsh_haoyida_operating_expense`；`/haoyida/operating-expense/list|summary|save`
  手工登记企业期间费用；实测salary1000+rent500+advertising200，2026-12合计1700/3行；
  不与订单贡献利润相减、finalNetProfit=false；非法类别/负金额400。
  无审批/凭证/分摊；独立最小管理页后有期间费用区，Playwright验证1700/3条汇总、
  0元拒绝、临时1元登记后清理。详见[企业经营费用-v0.1.md](企业经营费用-v0.1.md)。
- 仓库毛利汇总 v0.1：只读 `/order-profit/by-warehouse?beginDate=&endDate=`，按明细仓库汇总
  all_price/基本数量/成本/毛利；12月实测仓库14（仓库1）7单、基本数量35、净1648、成本492、
  毛利1156/70.15%，headerNet1648无差异；未分摊直接费用，仅1仓未验多仓。详见[仓库毛利汇总-v0.1.md](仓库毛利汇总-v0.1.md)。
- 会话级当前公司：`company/active|select`+工作台顶部下拉；Redis token hash
  `haoyidaCompanyId`，归属优先请求头>当前公司>默认。实测临时公司9设为当前后
  无请求头创建订单720(id304)公司=9；删除恢复1/清理公司9，头24全1、c59占用20/应收600复原。
  仅管理员可切换；会话级不持久。备份`20261226-active-company-final` tables=37、
  jsh_log189/189。详见[当前公司上下文-v0.1.md](当前公司上下文-v0.1.md)。
- 客户专属价公司维度：迁移012给`customer_price`加company_id、回填2条为默认1、
  唯一键含company。列表/保存/effective按当前公司；原生getMaterialByBarCode取价跟随。
  实测临时公司12下保存99→effective/原生billPrice均99，切回1恢复13.5、价2条；
  测试中发现联表未加别名导致list500，修复后复测通过。
  备份`20261226-price-company-final` tables=37、价2/2、公司1/1、jsh_log198/198；
  Maven9+smoke通过。详见[客户价公司维度-v0.1.md](客户价公司维度-v0.1.md)。
- 期间费用公司维度：迁移013给`operating_expense`加company_id，原3条/1700回填公司1；
  list/summary/save按当前公司。实测公司13登记12后只见12，切回1恢复3条/1700，清理后仅DEFAULT。
  备份`20261226-opex-company-final`；Maven9+smoke通过。详见[期间费用公司维度-v0.1.md](期间费用公司维度-v0.1.md)。
- 信用账期公司维度：迁移014给`customer_term`加company_id/回填1条；
  get/list/save、欠款（公司过滤出库/退货/收付款）、未结订单占用、信用检查均按公司。
  公司14 c58限1000下订单721(id305)成功 open10/available990；公司1 c58限500/应收500
  同额订单50991拒绝，未建单。清理临时订单/term/公司14后仅DEFAULT、头24全1；
  备份`20261226-term-company-final` tables=37、term1/1、log211/211；Maven9+smoke通过。
  期初余额仍租户级仅默认公司计入；audit日志未记公司。详见[信用账期公司维度-v0.1.md](信用账期公司维度-v0.1.md)。
- 公司经营结果 v0.1：`by-company`/`summary?groupBy=company`汇总增`operatingExpense`和
  `managementResultAfterOperatingExpense`（贡献-公司期间费用），包含无销售的费用公司。
  实测默认全部1119-1700=-581；onlyAudited478-1700=-1222；客户分组不变。
  Playwright界面显示；截图16；Maven9+smoke通过。详见[公司经营结果-v0.1.md](公司经营结果-v0.1.md)。
- 公司覆盖权限收紧：非管理员显式`X-Haoyida-Company-Id`→403“仅租户管理员可显式指定公司”；
  Redis公司选择仅管理员生效。test123无头price list200/带头403/company select403；
  jsh哈希未变，test123恢复status2/原MD5，smoke通过。仍无公司成员授权。
  详见[公司覆盖权限-20261226.md](公司覆盖权限-20261226.md)。
- 成员公司授权：迁移015新表`jsh_haoyida_user_company`；available/members/save API，
  管理员给test123授权临时公司15后，test123可用15/select15，16返回403，select16 403；
  清空授权并删15/16后仅DEFAULT、授权表0行。备份`membership-final` tables=38、
  jsh_log223/223；UI成员授权标签及保存/清空链路Playwright通过（临时公司17已清）；
  Maven9+smoke通过。详见[成员公司授权-v0.1.md](成员公司授权-v0.1.md)。
- 跨公司关联校验：linkNumber必须与当前单据同公司；编辑单据信用校验改为原单据公司。
  临时公司18下试图关联公司1订单696→400“关联单据不属于当前公司，不能跨公司关联”，
  未创建XSCK723；清理18后公司只DEFAULT、头24条全1；Maven9+smoke通过。
  后续补测同公司正向：XSCK724(id306)关联696成功（订单1→3、c59 open10/out610），
  删除后订单1、open20/out600，物理清理后头/明细24、仅公司1。
  详见[跨公司关联校验-20261226.md](跨公司关联校验-20261226.md)。
