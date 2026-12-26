# 耗易达 × 华夏ERP（二次开发说明）

本仓库基于 [jishenghua/jshERP](https://github.com/jishenghua/jshERP)（原名华夏ERP）
的 `master` 提交 `53301dbbee29674f99e543041530d06dd9241f2a`，原项目按
**Apache License 2.0** 开源。原版 README 与许可证保留；这是耗易达需求的二次开发分支。
公开仓库：<https://github.com/2451067095/haoyida-erp>（默认分支 `feature/haoyida-migration`）。
开发预发布：[v0.1-dev-preview.9](https://github.com/2451067095/haoyida-erp/releases/tag/haoyida-v0.1-dev-preview.9)（不是生产版）。
上一版：[v0.1-dev-preview.8](https://github.com/2451067095/haoyida-erp/releases/tag/haoyida-v0.1-dev-preview.8)。
先读：[当前状态总览](docs/haoyida/当前状态总览-20261225.md)（范围、证据、测试数据与上线阻断）。
上线评审：[GO/NO-GO评审](docs/haoyida/上线评审-go-no-go-20261225.md) —— **当前 NO-GO，不是生产版**。

## 当前状态（2026-12-25）

**内网开发/验证阶段，尚未达到生产上线标准。** 已完成平台切换和第一批可验证功能；
更完整的需求差距、实测数据与限制见 [docs/haoyida/MIGRATION.md](docs/haoyida/MIGRATION.md)
和 [docs/haoyida/需求差距审计-v0.1.md](docs/haoyida/需求差距审计-v0.1.md)。

已完成并有本地验证记录的内容：

- 开发站：Ubuntu 26.04 + JDK8 + MySQL 8.4 + Redis 8 + Nginx 1.28.3；后端为原生
  jshERP 3.6-SNAPSHOT 构建，使用独立 DB 用户与强随机启动密码（不写进仓库）。
- 部署模板：`deploy/haoyida/`（systemd、Nginx、备份/恢复、手工 SQL 迁移）。
- 运维探针：`GET /jshERP-boot/haoyida/health`（只读 liveness；不是业务就绪/健康全检）。
- 可重复冒烟：`tests/haoyida/smoke_live.py`（正常验证码登录、会话、只读接口）。
- 备份恢复：同机 DB 临时库恢复验证，36 张表/关键行数一致；脚本 `backup.sh`、
  `verify_restore.sh`。
- 合成业务实测：原生销售订单→出库，原生采购入库、付款、收款；覆盖订单/库存/往来
  对账单和账户余额，但也发现了 seed 库存不一致及若干口径限制，文档未隐去。
- **客户专属价格 v0.1**：新表+租户隔离服务+API+原生销售取价优先接入；
  另有独立最小管理页 `jshERP-boot/haoyida-admin.html`（不在原生菜单）；详见
  [docs/haoyida/客户专属价格-v0.1.md](docs/haoyida/客户专属价格-v0.1.md)。
  后续补测多单位：客户59/商品577“箱”专属价300，条码1005带出300，基础条码1004仍带出20。
- **客户信用与账期**：额度/账期天数/到期日，出库和订单阶段信用占用/拦截，关联出库释放、
  拒绝日志、并发与换客户正反例；仍未有逾期清单/催收及全部并发/反审核覆盖；详见
  [docs/haoyida/客户信用与账期-v0.1.md](docs/haoyida/客户信用与账期-v0.1.md)。
- **订单利润/直接费用与企业期间费用**：订单贡献利润与按客户/业务员/月/商品/仓库只读汇总；
  5类订单直接费用可持久化并接入测算；11类企业期间费用可手工登记和汇总。这些是管理测算，
  不是最终净利润，存在含税/成本法/优惠分摊限制，详见下面各篇。
- **无价送货单 v0.1**：独立只读页面 `haoyida-delivery-note.html?number=<销售出库号>`，
  三份（存根/客户/回单）、数据接口不查询价格金额等字段、浏览器A4 PDF验证3页；
  管理页可新标签打开。**没有实机针式试打、带价联、Logo或审批**，详见
  [docs/haoyida/无价送货单-v0.1.md](docs/haoyida/无价送货单-v0.1.md)。

## 验证命令

```bash
# 单元测试（需要 JDK8 + Maven；上游模块级构建）
cd jshERP-boot && mvn -B test
# 前端（Node 20）
cd jshERP-web && npm install && NODE_OPTIONS=--openssl-legacy-provider npm run build
```

活站冒烟需要登录密码与 Redis 读取验证码的能力，见
[tests/haoyida/README.md](tests/haoyida/README.md)。这些测试不是完整业务验收。

## 目录索引

- [迁移记录](docs/haoyida/MIGRATION.md)：切换决策、部署事实、证据和未验证项
- [需求差距审计 v0.1](docs/haoyida/需求差距审计-v0.1.md)：原生候选 vs 缺口
- [多公司独立核算评估 v0.1（未实现，需业务确认）](docs/haoyida/多公司独立核算-评估-v0.1.md)
- [多公司共享库存池方案 v0.2（已确认方向；成本归属待定，未实现）](docs/haoyida/多公司共享库存池-方案-v0.2.md)
- [多公司一期：公司主档 v0.1（仅主档表/API，未接业务单据）](docs/haoyida/公司主档-v0.1.md)
- [公司单据归属 v0.1（表头company_id/创建归属/按公司管理汇总；部分实现）](docs/haoyida/公司单据归属-v0.1.md)
- [公司收付款归属 v0.1（account_head.company_id回填/新增归属；部分实现）](docs/haoyida/公司收付款归属-v0.1.md)
- [共享成本池核查 2026-12-26（确认按商品跨仓；原生flag=0尚未启用移动平均）](docs/haoyida/共享成本池核查-20261226.md)
- [界面整合 2026-12-26（原生左侧菜单/iframe/刷新保持原生壳/视觉统一）](docs/haoyida/界面整合-20261226.md)
- [当前公司上下文 v0.1（会话级切换、无需请求头的新单归属）](docs/haoyida/当前公司上下文-v0.1.md)
- [客户价公司维度 v0.1（customer_price.company_id；原生取价跟随当前公司）](docs/haoyida/客户价公司维度-v0.1.md)
- [期间费用公司维度 v0.1（operating_expense.company_id；列表/汇总跟随当前公司）](docs/haoyida/期间费用公司维度-v0.1.md)
- [信用账期公司维度 v0.1（company_id 授信/欠款/占用按公司；实测限额与50991）](docs/haoyida/信用账期公司维度-v0.1.md)
- [公司经营结果 v0.1（公司贡献利润-公司期间费用=管理结果，非最终净利润）](docs/haoyida/公司经营结果-v0.1.md)
- [公司覆盖权限 2026-12-26（仅租户管理员可显式指定/切换公司；普通用户403）](docs/haoyida/公司覆盖权限-20261226.md)
- [成员公司授权 v0.1（user_company 表、available/members API、工作台成员授权；已授权公司才可切换）](docs/haoyida/成员公司授权-v0.1.md)
- [跨公司关联校验 2026-12-26（linkNumber必须同公司；编辑旧单用原公司信用）](docs/haoyida/跨公司关联校验-20261226.md)
- [v0.1-dev-preview.7 发布说明（多公司基础/共享移动平均/界面整合，开发预览）](docs/haoyida/发布说明-v0.1-dev-preview.7.md)
- [v0.1-dev-preview.8 发布说明（多公司公司维度/当前公司/价格信用费用，开发预览）](docs/haoyida/发布说明-v0.1-dev-preview.8.md)
- [v0.1-dev-preview.9 发布说明（成员公司授权/跨公司关联校验，开发预览）](docs/haoyida/发布说明-v0.1-dev-preview.9.md)
- [客户专属价格 v0.1](docs/haoyida/客户专属价格-v0.1.md)：首个业务缺口扩展
- [客户信用与账期 v0.1](docs/haoyida/客户信用与账期-v0.1.md)：额度/天数配置与到期日计算
- [客户价/信用账期保存的原生操作日志](docs/haoyida/客户配置操作日志-20261225.md)
- [信用拦截拒绝日志](docs/haoyida/信用拦截拒绝日志-20261225.md)
- [客户信用v0.2：订单阶段占用与并发](docs/haoyida/订单信用占用-v0.2.md)
- [订单贡献利润 v0.1（只读，不是企业最终净利润）](docs/haoyida/订单贡献利润-v0.1.md)
- [订单直接费用持久化 v0.1](docs/haoyida/订单直接费用-v0.1.md)
- [客户/业务员/月份贡献利润汇总 v0.1（只读）](docs/haoyida/客户贡献利润汇总-v0.1.md)
- [按商品汇总销售毛利 v0.1（只读，不含订单直接费用）](docs/haoyida/商品毛利汇总-v0.1.md)
- [企业经营期间费用登记 v0.1（手工，不与利润相减）](docs/haoyida/企业经营费用-v0.1.md)
- [按仓库汇总销售毛利 v0.1（只读，不含直接费用）](docs/haoyida/仓库毛利汇总-v0.1.md)
- [销售送货单无价三联预览 v0.1（浏览器打印，未实机验收）](docs/haoyida/无价送货单-v0.1.md)
- [成本/利润/期间费用读权限收紧](docs/haoyida/成本利润数据权限收紧-20261225.md)
- [原生resetPwd越权重置密码：发现与修复](docs/haoyida/密码重置越权修复-20261225.md)
- [原生用户管理接口授权加固（7个状态改变接口）](docs/haoyida/原生用户管理接口授权加固-20261225.md)
- [密码存储升级 v0.1（普通登录已接入PBKDF2；仍缺HTTPS/微信边界）](docs/haoyida/密码存储升级-方案-v0.1.md)
- [已关联销售订单的草稿出库不能改/删关联（缺陷与护栏）](docs/haoyida/出库关联订单修改防护-20261225.md)
- [非管理员写入拒绝实测](docs/haoyida/非管理员权限实测-20261225.md)
- [多级审批插件依赖核查](docs/haoyida/审批插件核查-20261225.md)
- [备份恢复演练](docs/haoyida/备份恢复演练-20261225.md)
- [销售订单合成冒烟](docs/haoyida/合成业务冒烟-销售订单-20261225.md)
- [采购入库合成冒烟](docs/haoyida/合成业务冒烟-采购入库-20261225.md)
- [付款收款闭环](docs/haoyida/付款收款闭环-20261225.md)
- [多单位换算实测（修复单价被箱价覆盖的上游缺陷）](docs/haoyida/多单位换算实测-20261225.md)
- [销售退货实测（含退货字段符号约定）](docs/haoyida/销售退货实测-20261225.md)
- [销售订单分批履约实测](docs/haoyida/分批履约测试-20261225.md)
- [开源发布记录（已公开发布）](docs/haoyida/开源发布准备-20261225.md)
- [v0.1-dev-preview 发布说明（开发预览，不是生产版）](docs/haoyida/发布说明-v0.1-dev-preview.md)
- [v0.1-dev-preview.4 发布说明（开发预览，不是生产版）](docs/haoyida/发布说明-v0.1-dev-preview.4.md)
- [v0.1-dev-preview.5 发布说明（开发预览，不是生产版）](docs/haoyida/发布说明-v0.1-dev-preview.5.md)
- [v0.1-dev-preview.6 发布说明（权限加固，开发预览）](docs/haoyida/发布说明-v0.1-dev-preview.6.md)
- [华夏ERP开发站部署模板](deploy/haoyida/README.md)

## 已知限制（上线前必须处理）

- 原始上游依赖较旧（Spring Boot 2.0 / Fastjson 1.2.83 等）；普通非微信账号登录
  已接PBKDF2并历史MD5登录后升级，但微信绑定账号保留MD5、仍无HTTPS/安全审计/限速。
- 多公司独立核算/合并、正式财务/总账、审批细粒度权限、物流、生产级异地备份仍缺；
  客户信用、订单贡献利润与费用登记只有v0.1的开发验证，不是完整财务验收。
- 原生 seed 当前库存与期初库存表不一致；供应商静态 `allNeedPay` 字段与对账单并非同一
  口径。详见各实测文档。
- 多单位数量换算可工作；已修复用非默认单位采购/销售时把箱价覆盖默认“个”价的上游缺陷，
  并用另一个商品复测采购/销售价格不被覆盖、allPrice恢复一致。退货、其它单位组合等仍未验收。
- 销售退货已测1件退货：库存0→1、应收500→486，且确认退货折扣额必须为正（不是负）。
  现金退款/部分退/含税/成本毛利/跨月尚未验。
- 客户价/信用账期有独立最小管理页，但没有原生 Vue 菜单页、细粒度权限、审批或保存端价格校验。
- 信用现已覆盖新增/编辑销售出库及销售订单占用；订单占用按表头剩余金额汇总，非行级/含税精确分配，
  草稿订单也占用额度（需业务确认）。不要据此声称完整信用控制已上线。

## 开源发布

已于 2026-12-25 由用户授权的 GitHub 账号 `2451067095` 创建并推送公开仓库
<https://github.com/2451067095/haoyida-erp>，默认分支 `feature/haoyida-migration`。
本次是用 GitHub CLI device flow 经用户真实浏览器登录后建仓；没有伪造或匿名发布。
截至发布时仍是内网开发验证阶段，不是生产上线。`LICENSE`、原作者署名及本仓库的实测限制
均保留；没有提交实际密码、数据库导出、私有业务数据或 SSH 私钥。
