# 月度资产汇总系统（asset-summary）

参考一份自制的 Excel 余额记录表制作的个人月度资产台账：每月盘一次各科目余额，系统自动汇总
**实际财产、负债、净资产、虚拟资产**，并提供趋势、构成、环比与「科目 × 月份」明细矩阵。

## 功能一览

| 模块 | 说明 |
| --- | --- |
| 登录鉴权 | 账号密码登录（bcrypt 存储 + 服务端 Session），失败 5 次锁定 15 分钟；「账号安全」页可自助改密；默认 7 天闲置登出 |
| 总览看板 | 净资产 / 实际财产 / 负债 / 虚拟资产四卡片 + 环比；净资产走势折线（含断档月份提示）；资产构成环形图；较上次变动 TOP 8；负债逐项条形图 |
| 月度盘点 | 月份列表（环比、环比增幅、备注）；新增 / 编辑 / 删除某月盘点；录入弹窗按分类分组，**自动沿用最近一次余额**，行内显示上期余额，底部实时合计 |
| 明细报表 | 科目 × 月份全量矩阵，首列吸附、隐藏全 0 科目；**资产 / 负债 / 虚拟资产分组小计 + 「净资产（资产 − 负债）」合计行**；一键导出 CSV |
| 科目管理 | 科目增删改、分类 / 性质 / 排序 / 启停；被月度记录引用的科目禁止删除（可停用） |
| 数据导入导出 | **JSON 完整备份**（科目 + 全部历史，可原样恢复）、**Excel 三表**、**CSV 明细矩阵**；导入先预检再写入，支持合并 / 覆盖恢复 |

**统计口径与原表格一致（全站统一，看板 / 月度列表 / 明细报表一致）：**

```
净资产 = 实际财产合计 − 负债合计        （虚拟资产单独统计，不进净值）
负债按「欠款金额」正数录入，如信用卡欠 5000 就填 5000
```

涨跌配色采用国内习惯：资产增加为红色 ↑，减少为绿色 ↓。

## 技术栈

- Java 17 + Spring Boot 3.4.4（Web + Security + JDBC，无重框架）
- 数据库：**SQLite（默认，零安装）** / MySQL（可切换）
- 表格：Apache POI 5.2.2（.xlsx 读写，CSV 用内置解析，兼容 GBK）
- 前端：原生 HTML/CSS/JS + ECharts（本地 vendor 文件，离线可用）
- 构建：Maven（依赖已缓存在本地仓库，离线可打包）

## 快速开始

### 方式一：脚本（推荐）

```
1. 双击 build.bat   → 打包出 target\asset-summary.jar
2. 双击 run.bat     → 启动服务，浏览器打开 http://127.0.0.1:8090
```

**首次启动会自动创建登录账号并在控制台打印初始密码（只打印这一次，不写入日志）：**

```
  账号：admin
  密码：（16 位随机串，形如 A7bQx9LmP2nR5tYz）
```

登录后请在左下角「修改密码」把它换成自己的密码。
**要放到公网使用，请看 [`部署与安全指南.md`](部署与安全指南.md)**。

### 方式二：IDEA

1. 用 IDEA 打开本项目（Maven 项目会自动识别）；
2. 若本机仓库路径不是 `E:\local\repo`，修改 `settings-offline.xml` 里的 `localRepository`；
3. 运行 `AssetSummaryApplication` 主类；
4. 访问 http://127.0.0.1:8090 （端口在 `application.yml` 里可改）。

### 方式三：命令行

```bash
mvn -s settings-offline.xml -DskipTests package
java -Dfile.encoding=UTF-8 -jar target/asset-summary.jar
```

首次启动会自动建表，并把 Excel 里的历史数据导入 SQLite（`data/asset.db`）；
库里已有数据时**不会**重复导入。

## 切换到 MySQL

1. 建库：

```sql
CREATE DATABASE asset_summary DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
```

2. 修改 `src/main/resources/application-mysql.yml` 里的账号密码（默认 root/root、
   库名 `asset_summary`）；
3. 启动时激活 mysql 配置：

```bash
java -jar target/asset-summary.jar --spring.profiles.active=mysql
# 或 IDEA 运行配置里加 Active profiles: mysql
```

两套建表脚本分别在 `db/schema-sqlite.sql` 与 `db/schema-mysql.sql`，启动时自动执行
（`CREATE TABLE IF NOT EXISTS`，可重复启动）。

## 历史数据导入口径（重要）

原 Excel 是“每月盘点竖排堆叠”的手工表，导入时做了如下规范化：

| 情况 | 处理方式 |
| --- | --- |
| 表格开头 A1:L21 的三个月横向并排区 | 拆为 2025-09、2025-10 两期；2025-10 那列日期原写作 2025-11-01，与下方 11 月明细重复，按连续性归入 2025-10（备注里有说明） |
| 同月两次盘点 | 2026-05 有两段日期都写 2026-05-01，2026-06 有 06-01 和 06-30 两次，**按月末口径取最后一次**，备注注明 |
| 某科目当月出现多行（如同一家银行的两张卡） | 合并为一条记录求和 |
| 「剩余」行下方独立记录的一笔金额 | 归一为科目「培训费补贴」，参与合计（与原表 SUM 口径一致） |
| 信用卡 / 消费信贷为负数 | 统一转为正数按负债存储 |
| 原表未出现的月份 | 2025-12、2026-04、2026-10 无记录，看板会提示缺失 |

导入后各期净资产与原表「剩余」逐月核对一致。
重新解析 Excel 可运行：`python tools/parse_excel.py <excel 路径> && python tools/build_seed.py`
（需重新初始化数据库：删除 `data/asset.db` 后重启）。

## 接口一览

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/auth/login` | 表单登录（`username` / `password`，`application/x-www-form-urlencoded`） |
| GET | `/api/auth/session` | 当前登录态，未登录返回 `data=null` |
| PUT | `/api/auth/password` | 修改密码（`currentPassword` / `newPassword`） |
| POST | `/api/auth/logout` | 退出登录 |
| GET | `/api/dashboard` | 看板聚合数据（KPI、趋势、构成、变动榜、缺失月份） |
| GET | `/api/months` | 月度汇总列表（含环比） |
| GET | `/api/months/{yyyy-MM}` | 某月明细 |
| GET | `/api/months/template?before=yyyy-MM` | 沿用某月之前最近一次余额 |
| POST / PUT / DELETE | `/api/months[/{yyyy-MM}]` | 新增 / 修改 / 删除盘点 |
| GET | `/api/accounts` · POST/PUT/DELETE `/api/accounts/{id}` | 科目 CRUD |
| GET | `/api/report/matrix` | 科目 × 月份矩阵 |
| GET | `/api/report/export/summary` · `/matrix` | 导出 CSV（带 BOM，Excel 直开不乱码） |
| GET | `/api/data/export?format=json\|xlsx\|csv` | 导出数据：JSON 完整备份 / Excel 三表 / CSV 明细矩阵 |
| GET | `/api/data/template` | 下载 Excel 导入模板（含说明页） |
| POST | `/api/data/import/preview` | 上传文件预检（`multipart`，只统计不落库） |
| POST | `/api/data/import?mode=MERGE\|REPLACE` | 执行导入；`REPLACE` 仅支持 JSON |
| GET | `/api/meta` · `/api/ping` | 字典 / 健康检查（`/api/ping` 免登录，供探活） |

除 `/api/auth/login`、`/api/auth/session`、`/api/ping` 与静态资源外，所有接口都要求登录。
写操作（POST / PUT / DELETE）必须带 `X-XSRF-TOKEN` 请求头，值取自同名 Cookie。

统一响应：`{"code":0,"message":"ok","data":...}`，错误时 `data` 为 null：

| code | 含义 |
| --- | --- |
| 400 | 业务 / 参数错误（月份格式、科目重名、请求体缺失、枚举值拼写错误、密码不合规等），`message` 为中文提示 |
| 401 | 未登录或会话已失效（前端自动跳登录页） |
| 403 | CSRF 令牌缺失或过期 |
| 404 | 接口或静态资源不存在 |
| 429 | 登录尝试过于频繁，`Retry-After` 给出剩余秒数 |
| 500 | 服务器异常（`message` 不回显内部信息，详情查 `logs/asset-summary.log`） |

> 修改盘点（`PUT /api/months/{yyyy-MM}`）采用**合并语义**：请求里缺失的科目保留原值，
> 目的是防止停用科目被静默清零；**要清零某科目请显式填 0，而不是从请求里删掉它。**

## 数据导入导出

页面入口：侧边栏「数据导入导出」（`data.html`）。所有导入都走**预检 → 确认**两步，
预检不发任何写操作，确认后才在一个事务里落库。

| 格式 | 导出内容 | 导入行为 |
| --- | --- | --- |
| **JSON** | 科目（分类 / 性质 / 排序 / 启停）+ 全部月份与余额 | 唯一能还原科目属性的格式；合并模式补缺失，覆盖模式清空后重建 |
| **Excel (.xlsx)** | 三张表：`科目`、`月度汇总`、`明细` | 读 `明细` 表：`科目 | 分类 | 性质 | yyyy-MM …` |
| **CSV** | `明细` 矩阵（UTF-8 BOM） | 按同一表头解析；Excel 另存的 GBK 编码自动识别 |

**导入规则（重要）：**

- **合并**（默认）：按「科目 + 月份」写入，已存在则更新金额，**不删除任何现有数据**；
- **覆盖恢复**：仅 JSON 可用，先清空科目 / 月份 / 记录再重建，用于迁移或回滚；
- 单元格**留空表示不写入**，不会把已有余额清零；**要清零请显式填 0**；
- 新增科目按表内的「分类 / 性质」创建（中文标签或代码均可），整行没有有效金额则不建科目；
- `合计 / 小计 / 总计` 等汇总行自动跳过；金额容错支持 `￥2,697.78`、`(1234.56)` 负数写法；
- 上限：单文件 5MB、20000 条记录、500 个科目，超出会明确提示而不是静默截断。

> 建议每次大改（批量导入、覆盖恢复）前先导出一份 JSON —— 它是唯一包含科目属性的完整快照。

## 项目结构

```
asset-summary/
├── pom.xml / settings-offline.xml      Maven 配置（离线构建）
├── build.bat / run.bat                 一键打包 / 启动
├── .gitignore                          排除 target/、data/、logs/、真实 seed.json
├── .gitattributes                      统一换行（钩子脚本强制 LF）
├── scripts/hooks/post-commit           提交后自动推送 Gitee
├── scripts/install-git-hooks.bat       安装钩子（新克隆后执行一次）
├── CHANGELOG.md                        版本变更记录
├── 部署与安全指南.md                   公网部署（Caddy / Nginx / Cloudflare Tunnel）与加固清单
├── 优化建议.md / 优化实施报告.md       第一轮代码审查与实施记录
├── 优化方案-v2.md                      第二轮全量扫描：19 项待优化点与分批路线
├── tools/parse_excel.py                解析原 Excel → seed-blocks.json
├── tools/build_seed.py                 生成初始化数据 seed.json（本地使用，不入库）
└── src/main/
    ├── java/com/asset/summary/
    │   ├── AssetSummaryApplication.java
    │   ├── common/                     统一响应、异常处理
    │   ├── domain/                     领域模型、枚举、金额工具
    │   ├── dto/                        请求 / 视图对象
    │   ├── repository/                 JdbcTemplate 数据访问
    │   ├── security/                   Spring Security 配置、登录限流、审计
    │   ├── service/                    盘点、看板、报表、导入导出、初始化导入、账号
    │   └── web/                        REST 控制器
    └── resources/
        ├── application.yml             SQLite 配置（默认）
        ├── application-mysql.yml       MySQL 配置
        ├── db/schema-*.sql             两套建表脚本（含 app_user）
        ├── seed/seed.sample.json       脱敏示例数据（入库，可直接复制为 seed.json 试用）
        ├── seed/seed.json              真实初始化数据（被 .gitignore 排除，不入库）
        └── static/                     前端页面（login / index / months / report / accounts / account / data）
```

## 版本管理与自动同步（Gitee）

远端：`https://gitee.com/KingJin-web/asset-summary.git`（分支 `master`，**私有仓库**）

**每次 `git commit` 后自动推送到 Gitee**，由 `post-commit` 钩子完成：

```bash
git add -A
git commit -m "改动说明"    # 提交后自动 push，无需再执行 git push
```

| 操作 | 命令 |
| --- | --- |
| 新克隆后启用自动推送 | 双击 `scripts/install-git-hooks.bat`（或 `git pull` 后重装一次） |
| 查看推送记录 | `type .git\auto-push.log` |
| 临时停用 | 删除 `.git\hooks\post-commit` |
| 恢复 | 重新运行 `scripts/install-git-hooks.bat` |

推送失败（断网、凭据失效、远端拒绝）只写日志并在终端提示，**不会让提交失败**，
联网后执行一次 `git push` 即可补齐。

> **真实财务数据不入库**：`data/`、`logs/`、`src/main/resources/seed/seed.json`
> 均被 `.gitignore` 排除。仓库里只有代码、文档与脱敏模板 `seed.sample.json`。
> 克隆后如需恢复历史数据，把自己备份的 `seed.json` 放回
> `src/main/resources/seed/` 再初始化空库即可。

## 注意事项

- **默认只监听本机 `127.0.0.1`**，对外一律走 HTTPS 反向代理（Caddy / Nginx /
  Cloudflare Tunnel）。系统虽已内置登录鉴权，但**把 8090 直接暴露公网会让 Cookie
  走明文 HTTP**，等于把密码交给链路上任何人。具体做法见
  [`部署与安全指南.md`](部署与安全指南.md)；
- **HTTPS 部署必须设置 `APP_COOKIE_SECURE=true`**，否则会话 Cookie 不会加 `Secure` 标记；
- 登录失败 5 次锁定 15 分钟，计数在内存中（重启清零）。忘记密码用
  `--app.security.reset-password=新密码` 启动一次；
- 端口在 `application.yml` 的 `server.port` 管理（`run.bat` 不再硬编码端口），
  可用 `SERVER_PORT` 环境变量覆盖；
- 运行日志写入 `logs/asset-summary.log`（10MB 滚动，保留 14 天），含登录审计记录
  但**不含密码与 Cookie**；排查问题先看这里；
- SQLite 数据文件在 `data/asset.db`，备份该目录即可完成数据备份
  （WAL 模式下请用 `sqlite3 .backup`，不要直接 cp）；
- 切 MySQL 前请先用「导出 CSV」备份 SQLite 数据；
- 项目已纳入 git 管理，`target/`、`data/`（真实财务数据）、`logs/`、
  `src/main/resources/seed/seed.json` 均已排除，不会误提交。

## 相关文档

- `部署与安全指南.md` —— 公网部署三条路径、环境变量、备份与上线检查清单；
- `CHANGELOG.md` —— 版本变更记录（1.1.0 起）；
- `优化建议.md` —— 代码审查报告：30 条建议，按 P0～P4 分级，含问题定位与修复代码；
- `优化实施报告.md` —— 本轮优化的实施对照表、验证记录与遗留事项；
- `优化方案-v2.md` —— 第二轮全量扫描：19 项待优化点、逐项方案、分批实施路线与验收标准。
