# 更新日志

## 1.4.1（2026-11-30）

批次 A 加固：堵住三处安全边界缺口，收紧 CSP。无接口变更、无数据结构变更。

### 修复

- **CSV 公式注入**：此前只有报表导出（`ReportService`）对以 `= + - @` 开头的单元格
  加单引号防护，明细导出（`DataTransferService`）漏了同一处——科目名可自建，
  导出后若用 Excel 打开会执行公式。现抽出 `common/Csv.java` 统一转义，两处共用。
- **备份文件未校验**：`BackupBundle` 的 `format` / `version` 原先只在导出时写入、
  导入时从不读取。现在 `format` 非本系统标识则 400；`version` 高于当前支持值则 400
  并提示升级；缺少这两个字段的老 `seed.json` 仍按原逻辑兼容。
- **防护前缀回环**：CSV 导出的 `'=科目名` 再次导入时会连同单引号一起入库，
  凭空多出一个科目。现表格导入路径先 `Csv.unguard()` 还原，JSON 备份不经过 CSV
  转义、不做还原。

### 安全

- **CSP 收紧为 `script-src 'self'`**：移除 `'unsafe-inline'`。前置改造是 3 处内联
  `onclick="location.href=..."`（`index.html` / `months.html` / `report.html`）改为
  `id` + `addEventListener`；全项目无内联 `<script>` 块、无 `eval` / `new Function`。
  `style-src` 因存在动态内联样式，暂保留 `'unsafe-inline'`。

### 新增

- `src/main/resources/static/favicon.ico`：32×32 主题色圆角图标，消除每次访问的 404；
  7 个页面显式声明 `<link rel="icon">`。

### 验收

- `format` 篡改 / `version=9` / 内容为 `null` → 均 400 且中文提示；无 `format` 字段的
  老结构 → 200 正常导入。
- 科目 `=1+1` 导出 CSV 后为 `'=1+1`（明细 CSV 与报表 CSV 均如此）；该 CSV 原样导回
  → `accountCreated=0`、`recordUnchanged=274`、科目总数不变，无带引号的脏科目。
- 响应头 `Content-Security-Policy: ... script-src 'self' ...`，`/favicon.ico` 返回 200。
- 全部验证在 `target/verify` 库副本 + 端口 18098 执行，真实 `data/asset.db`
  MD5 前后一致（`39cfa680...`）。

## 1.4.0（2026-11-30）

新增数据导入导出：JSON 完整备份、Excel 三表、CSV 明细矩阵。
原有报表 CSV 导出口径不变（仍走 `/api/report/export/*`），本版是新增能力。

### 新增

- **`/api/data/export?format=json|xlsx|csv`**：
  - JSON 为完整备份，含科目属性（分类 / 性质 / 排序 / 启停）与全部月份余额；
  - XLSX 三张表：`科目`、`月度汇总`、`明细`（明细表可直接回导）；
  - CSV 为明细矩阵，带 UTF-8 BOM。
- **`/api/data/template`**：Excel 导入模板，含「说明」页与现有科目预填值，改完直接回导。
- **`POST /api/data/import/preview`**：预检。返回科目 / 月份 / 记录的「新增·更新·无变化」
  统计与告警清单，**不写任何数据**。
- **`POST /api/data/import?mode=MERGE|REPLACE`**：执行导入，单事务。`REPLACE` 仅支持 JSON，
  清空后重建，用于迁移与回滚。
- **新页面 `data.html`**：拖拽上传、预检结果面板、覆盖恢复二次警示、格式说明。

### 实现要点

- 表格读写走 Apache POI 5.2.2（离线仓库已具备）；CSV 用内置 RFC4180 解析器，
  支持引号转义、字段内换行，以及 Excel 另存的 GBK 编码（先严格解 UTF-8，失败回退 GBK）。
- 并发与兼容：`upsertRecord` 用「查存量 → INSERT / UPDATE」而非
  `ON CONFLICT` / `ON DUPLICATE KEY`，SQLite 与 MySQL 通用。
- 导入边界：单文件 5MB（`spring.servlet.multipart`）、20000 条记录、500 个科目、
  金额 |x| ≤ 1 万亿、科目名 ≤ 40 字；超限给中文提示，不静默截断。
- 容错：`合计 / 小计 / 总计 / 净资产` 行自动跳过；金额支持 `￥2,697.78` 与 `(1234.56)`；
  整行无有效金额不建科目（避免空壳账户）；无法识别的列进警告而不是报错。
- 安全：导入导出均需登录，写接口受 CSRF 保护；上传按扩展名白名单校验，
  `REPLACE` 与其他模式的非法取值直接 400。

### 变更

- `common.js`：`App.api` 支持 `FormData`（不再误设 `Content-Type: application/json`）；
  侧边栏新增「数据导入导出」入口。
- `application.yml`：新增 `spring.servlet.multipart` 限制。

### 验收

- 四种格式（JSON / XLSX / 模板 / CSV）导出后立即回导：**全量记录全部「无变化」**，
  净资产与看板一致；
- 改动场景：改 1 个金额 + 新增 1 个科目 + 新增 1 个月份 → 预检 1 更新 / 2 写入，
  执行结果与预检完全一致；同一文件重复导入 → 0 写入 0 更新（幂等）；
- JSON 覆盖恢复：清空后重建全部科目 / 月份 / 记录，净资产回到原值，
  测试科目被正确清除；
- 异常用例：无 CSRF → 403、未登录 → 401、缺月份列 / 损坏 JSON / `.xls` / 表格用 REPLACE /
  非法 mode → 均 400 且为中文提示；预检前后库内行数不变。

## 1.3.0（2026-11-30）

纳入 git 版本管理，并打通 Gitee 自动同步。**业务代码零改动**，只增删配置与文档。

### 新增

- **git 仓库**：初始化 `master` 分支，关联 `origin` →
  `https://gitee.com/KingJin-web/asset-summary.git`（私有）；
- **提交即推送**：`scripts/hooks/post-commit` + `scripts/install-git-hooks.bat`。
  每次 `commit` 后自动 push，失败只记 `.git/auto-push.log`，不阻塞提交；
- **`.gitattributes`**：钩子脚本强制 LF、批处理强制 CRLF，避免跨平台换行问题；
- **`seed/seed.sample.json`**：脱敏示例数据（7 个示例科目 / 2 期），可复制为
  `seed.json` 直接体验，替代原先必须依赖真实 Excel 数据的试用流程。

### 变更

- **`seed/seed.json` 移出版本库**：该文件由个人 Excel 解析生成，含全部真实账户与
  各期真实余额，公开会泄露完整资产明细。现已加入 `.gitignore`，仅保留在本地。
  空库启动且无该文件时会打印 `未找到初始化数据，跳过` 并正常启动；
- `.workbuddy/`（本地工作区记忆）一并排除，保持仓库只含项目本身。

### 验收

- 首次推送完成：远端 `master` 共 74 个文件，已确认不含 `seed.json`、`data/`、
  `logs/`、`target/`、`.workbuddy/`；
- 钩子两条路径均实测：推送成功打印 Gitee 地址，指向不可达远端时只记
  `.git/auto-push.log` 且 `commit` 仍返回 0。

## 1.2.0（2026-11-30）

为公网部署补齐登录鉴权。改动集中在新增的 `security` 包与页面外壳，
**业务逻辑、统计口径、历史数据零改动**（全部科目 / 月份 / 记录，净资产未变）。

### 新增

- **登录鉴权（Spring Security 6.4）**：表单登录 + 服务端 Session。
  除登录页与静态资源外全部要求登录；未登录访问 API 返回 `401` JSON，
  访问页面 `302` 跳转登录页并带回跳地址。
- **账号落库**：新增 `app_user` 表（SQLite / MySQL 两套 schema 同步），
  密码以 bcrypt（cost=12）存储。首次启动自动创建管理员：
  - 未指定密码时生成 16 位随机密码，**只打印到控制台，不写日志文件**；
  - 指定 `ASSET_ADMIN_PASSWORD` 时用它初始化；
  - 找回入口：`--app.security.reset-password=新密码`。
- **登录失败限流**：同一 IP / 账号连续失败 5 次锁定 15 分钟，返回 `429` + `Retry-After`；
  成功登录即清零。
- **CSRF 防护**：`XSRF-TOKEN` Cookie + `X-XSRF-TOKEN` 请求头双提交，
  `common.js` 对所有非 GET 请求自动附加。
- **修改密码页**（`account.html`）：校验原密码 + 强度规则（≥10 位、字母/数字/符号至少两类、
  不含账号名、不复用旧密码），实时提示规则达成情况。
- **审计日志**：登录成功 / 失败记录账号、IP、User-Agent；不含密码与 Cookie。
- **安全响应头**：CSP、`X-Frame-Options: DENY`、`Referrer-Policy`、HSTS；
  Session Cookie 强制 `HttpOnly` + `SameSite=Lax`。
- **登录页**（`login.html`）与侧边栏用户区：显示当前账号、上次登录时间、
  「仍在使用初始密码」提醒、退出登录；窄屏下改用右下角悬浮胶囊保留改密 / 退出入口。
- **健康检查放行**：`GET /api/ping` 免登录，供反向代理与监控探活。
- **文档**：新增 `部署与安全指南.md`（Cloudflare Tunnel / Caddy / Nginx 三条部署路径、
  systemd 单元、备份脚本、上线检查清单）。

### 变更

- `server.address` 改为可配置（默认仍为 `127.0.0.1`），新增 `forward-headers-strategy`
  以在反向代理后获取真实客户端 IP。
- 会话有效期默认 7 天（闲置计时），可用 `SESSION_TIMEOUT` 覆盖。
- 403 响应改为统一 JSON 结构（原来走 Spring 默认错误页，格式与其他接口不一致）。
- 版本号 `1.0.0` → `1.2.0`。

### 部署注意

- **HTTPS 部署必须设置 `APP_COOKIE_SECURE=true`**，否则 Cookie 缺 `Secure` 标记。
- 登录接口依赖 Cookie 下发 CSRF 令牌，落地页必须是 `login.html`（不要直接 POST 到接口）。
- 登录成功后 Session ID 与 CSRF 令牌会同时换发，属预期行为。

## 1.1.0（2026-11-02）

依据《优化建议.md》代码审查结论完成的一轮修复与加固。改动前后核心口径不变：
**净资产 = 实际财产 − 负债（虚拟资产单独统计，不进净值）**。

### 修复（影响正确性）

- **明细报表合计行口径错误**：原合计把虚拟资产加进了净值（2026-11 期显示 111000.00，
  实际净资产 108000.00，差 3000.00）。现改为资产 / 负债 / 虚拟资产各自小计 +
  「净资产（资产 − 负债）」合计行，与看板、月度列表完全同口径。
  （`static/js/report.js`）
- **停用科目余额被静默删除**：录入 / 编辑表单原来只渲染启用科目，而后端保存是
  全删重插，停用科目的历史余额会一并消失。现在：
  - 前端把「已有余额的停用科目」渲染为可编辑行并打「停用」标记（`months.js`）；
  - 后端 `PUT /api/months/{key}` 改为**合并语义：请求里缺失的科目保留原值**，
    要清零某科目请显式填 0（`MonthService.update`）。
- **金额读取走 double 产生浮点尾差**：`rs.getDouble()` 全部改为 `rs.getBigDecimal()`
  （`MonthRepository` 5 处）。数据库聚合中曾出现 119998.98999999999 这类脏值。
- **看板变动榜漏科目**：原来只遍历当月记录，「上月有、本月无」的科目（被停用 / 漏录）
  不显示，恰好掩盖了净资产突降的原因。现在取两期并集，消失科目按「余额降为 0」
  纳入 TOP 8（`DashboardService.movers`）。
- **`template` 接口兜底错误**：新增比库里所有月份都早的月份时，会错误地沿用
  **最新一期**的余额。现在找不到更早的盘点就返回空模板（`MonthService.template`）。
- **科目管理页性质标签恒为绿色**：`natureTag` 拿中文标签与枚举代码比较恒为
  false。现改为传枚举代码 + 中文标签两个参数（`accounts.js`）。

### 接口行为变化

- `POST/PUT /api/months` 与 `/api/accounts` 请求体为空、缺字段、JSON 非法时
  返回 `400` 与明确中文提示（原来会 500 / NPE）。
- 科目 `category` / `nature` 拼写错误时返回 `400` 并列出合法值（原来静默按
  「其他资产 / 资产」入库，可能把负债算成资产）。
- 访问不存在的接口 / 静态资源返回 `404`（原来 500）。
- 500 响应不再回显内部异常信息，详细原因写入日志文件。

### 性能

- `MonthService.detail()` 由「全表聚合后内存过滤」改为单月 SQL 查询
  （启用此前从未被调用的 `MonthRepository.findSummary`）。一次
  `/api/dashboard` 的重复全表聚合从 3 次降为 1 次。
- 新增索引 `idx_record_account(asset_record.account_id)`：科目列表的
  `used_months` 相关子查询原来对每个科目做一次全表扫。**对已有数据库，
  下次启动时自动创建，无需手工迁移。**
- `ReportService.matrix()` 合并了两个重复的倒序查找循环。

### 安全与运维

- **服务默认只监听 `127.0.0.1`**（`application.yml` 新增 `server.address`）。
  本系统无鉴权，不应把个人财务数据暴露给局域网；确需其他设备访问时改回
  `0.0.0.0` 并自行加访问控制。
- SQLite 连接开启 `foreign_keys=on`；两套建表脚本补充外键约束与级联删除
  （仅对新建库生效，已有库由应用层保护 + 下次重建库时生效）。
- 日志落盘 `logs/asset-summary.log`，10MB 滚动、保留 14 天 / 总量 200MB 上限。
- CSV 导出防 Excel 公式注入：以 `= + - @` 开头的文本字段加前缀单引号。
- 静态资源缓存由 0 改为 3600 秒（`echarts.min.js` 约 1MB，不再每次刷新重下）。
- 新增 `.gitignore`：排除 `target/`、`data/`（真实财务数据）、`logs/`、
  `seed-blocks.json` 等。
- `run.bat` 移除硬编码 `--server.port=8090`，端口统一在 `application.yml` 管理。

### 前端体验

- 录入弹窗每个科目行显示「上期 ¥xx,xxx.xx」灰色提示，边填边对照。
- 看板负债卡片：实际财产为 0 时显示「无资产基数」而非误导性的「0.0%」。
- `DashboardVO` 增加 `empty()` 工厂方法，消除 15 个位置参数的手工排列。

### 暂缓项（受离线 Maven 仓库限制）

以下建议因本地离线仓库缺少对应版本的构件而**未实施**，联网环境可补齐：

| 项 | 原因 |
| --- | --- |
| `spring-boot-starter-validation`（`@Valid` 注解校验） | 仓库中 hibernate-validator 仅有 6.x（Boot 3.4 需 8.x），已用纯代码校验替代 |
| Flyway 数据库版本迁移 | 仓库中无 org.flywaydb 构件；当前用 `CREATE TABLE IF NOT EXISTS` 增量方式 |
| spring-boot-starter-actuator 健康检查 | 仓库中仅有 2.1.7 老版本 |

其余暂缓：金额改「分」存储（涉及全量数据迁移）、单元测试补齐、
Maven Wrapper（`mvnw`）。详见《优化实施报告.md》。

---

## 1.0.0（2026-11-01）

初版：月度资产台账，SQLite / MySQL 双库，看板、盘点、矩阵报表、科目管理四模块，
Excel 历史数据自动导入。
