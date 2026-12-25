# 耗易达 华夏ERP 开发站部署资产

这里只放不含密码/密钥的 systemd 与 Nginx 模板。真实 `application.yml` 由部署者在目标机
生成并设为 600：从上游 `jshERP-boot/src/main/resources/application.yml` 复制，替换为
专用 MySQL 用户/数据库与 Redis 密码，并给 JDBC URL 加 `allowPublicKeyRetrieval=true`
（本机 MySQL 8.4 的 `caching_sha2_password` 需要的适配；生产应改用受信任 CA/TLS）。

构建：

- 后端：JDK8 + Maven 3.8.6 `mvn -B -DskipTests package` → `target/jshERP.jar`。
- 前端：Node 20.17.0 `npm install` 后 `NODE_OPTIONS=--openssl-legacy-provider npm run build` → `dist/`。

部署到 `/opt/huaxia`：jar 在 `/opt/huaxia/jshERP.jar`，dist 在 `/opt/huaxia/frontend/`，
配置在 `/opt/huaxia/application.yml`（600，owner `erp`）。创建
`/opt/huaxia/{logs,plugins,pluginConfig}`、`/opt/jshERP/{upload,export}`、`/opt/tmp/tomcat`
并赋予运行用户写权限。数据库名 `jsh_erp`，先导入上游 `docs/jsh_erp.sql` 的32张表。

耗易达扩展迁移（目前手工执行、idempotent）：

```bash
mysql -u root jsh_erp < deploy/haoyida/migrations/001_haoyida_customer_price.sql
mysql -u root jsh_erp < deploy/haoyida/migrations/002_haoyida_customer_term.sql
```

新增客户专属价格 API 与优先级说明见
[`docs/haoyida/客户专属价格-v0.1.md`](../../docs/haoyida/客户专属价格-v0.1.md)；
另有独立最小管理页 `/jshERP-boot/haoyida-admin.html`（静态页面 + token API；
不在原生菜单，权限/审批仍未实现，见 `docs/haoyida/最小后台管理页.md`）。

客户信用/账期 v0.1 的配置/到期日 API 也为同一最小管理页提供入口；2026-12-25 增补了新增销售出库的额度拦截
及编辑出库的增量检查（订单、各类并发和压力等尚未覆盖）；
见 [`docs/haoyida/客户信用与账期-v0.1.md`](../../docs/haoyida/客户信用与账期-v0.1.md)。

安装模板：

```bash
install -m 600 -o root deploy/haoyida/huaxia-backend.service /etc/systemd/system/huaxia-backend.service
install -m 644 deploy/haoyida/nginx-huaxia.conf /etc/nginx/sites-available/huaxia.conf
ln -s /etc/nginx/sites-available/huaxia.conf /etc/nginx/sites-enabled/huaxia.conf
systemctl daemon-reload && systemctl enable --now huaxia-backend
nginx -t && systemctl reload nginx
```

部署后无登录 liveness 探针：

```bash
curl -fsS http://127.0.0.1/jshERP-boot/haoyida/health
# {"status":"UP","service":"haoyida-erp","platform":"jshERP","timestamp":"..."}
```

它只表示后端进程能响应，不检查 MySQL/Redis 或登录；完整就绪仍要登录走正常业务接口。
后端单元测试：`mvn -B -Dtest=HaoyidaHealthControllerTest test`。

这是开发站的最小验证配置：HTTP、无生产域名、无 TLS、无备份/恢复验收。详见
[`docs/haoyida/MIGRATION.md`](../../docs/haoyida/MIGRATION.md)。不要将实际 `application.yml`、
初始随机密码或业务数据库导出提交到仓库。
