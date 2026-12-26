# 耗易达 华夏ERP 活站冒烟

`smoke_live.py` 用标准库 Python 3、只读调用部署站点的公开接口，验证：

- 前端入口 HTML（Vue 挂载点）可返回；
- `/jshERP-boot/haoyida/health` 返回 UP；
- 正常验证码流程登录（不关闭 `checkcode_flag`）；
- 登录后 `X-Access-Token` 会话有效、身份正确；
- 读取商品/单位列表（不创建、不修改业务数据）。
- 扩展数据接口未登录必须被拒绝（`loginOut`）：覆盖客户价/信用、利润算例与全部汇总、
  订单费用列表、经营费用列表/汇总；静态管理页可打开但不含数据。
- 登录后可读取客户价列表、客户信用状态。
- 登录后校验信用状态包含 `openOrderAmount` 和 `openOrders` 明细列表，并调用订单贡献利润验收算例
  （500-400-30-10 应得贡献利润60，且 `finalNetProfit=false`）；不写业务数据。
- 登录后读取订单利润按月份汇总（`groupBy=month`）并断言 `code=200`、rows为列表、
  至少有一张销售出库。只读，不写业务数据。
- 登录后读取 `summary?groupBy=month&onlyAudited=true`，断言只统计已审核、
  数量不超过全量（含草稿）口径。
- 登录后读取按商品毛利汇总并断言 `code=200`、rows为列表、`finalNetProfit=false`。
- 登录后读取按仓库毛利汇总并断言 `code=200`、rows为列表、`finalNetProfit=false`。
- 登录后读取按公司管理口径汇总并断言 `code=200`、rows为列表、`finalNetProfit=false`。
- 登录后读取`company/list`、`company/active`并断言公司列表非空、active有companyId；
  同时读`cost-pool/status`（未登录也列入受保护GET）以覆盖新增多公司接口。
- 登录后断言信用状态/期间汇总的companyId等于当前company/active返回的公司。
- 登录后断言`by-company` totals含`operatingExpense`和
  `managementResultAfterOperatingExpense`字段（只检查键存在，不写死开发数据）。
- 登录后读取企业经营费用汇总并断言 `code=200`、有totalAmount、`finalNetProfit=false`。
- 登录后读取无价送货单数据，断言 `containsPrice=false`、3联、明细非空且响应不含
  价格/金额/折扣/欠款/税额字段；未登录访问该数据接口被拒绝。

该脚本用于开发/验证站，需要：

```bash
export HAOYIDA_ORIGIN=http://127.0.0.1     # 或局域网入口
export HAOYIDA_USER=jsh
export HAOYIDA_PASSWORD='<测试管理员密码>'    # 不入库、不写进脚本
export REDISCLI_AUTH='<Redis 密码>'          # 本机脚本读取新生成验证码
python3 tests/haoyida/smoke_live.py
```

脚本读取 Redis 只为拿到本次请求生成的验证码，等效于在登录页输入图中字符；不是绕过验证码。
如无本机 Redis 访问权限，可用浏览器手工登录，或通过受限运维通道代取后运行（不要在
公开日志打印密码/验证码）。成功输出 `SMOKE_OK ...`，失败以非零退出。

它不是业务流程验收：不会创建订单、库存、收付款或对账，也不验证权限/财务结果。
