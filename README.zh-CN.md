# Sumbrim

[English](README.md) · [简体中文](README.zh-CN.md)

Sumbrim 是基于 Java 21、Jakarta Servlet 6.1 和 Tomcat 11 的个人财务应用。`Controller`、`Model` 和 `DatabaseService` 各层以字符串传递金额。金额以最小货币单位精确计算，汇率单独按高精度处理。

## 构建和测试

在项目根目录运行以下命令。需要 Java 21、Maven、Node.js 和 Python 3。

```sh
mvn clean verify
node --test src/test/js/*.test.cjs
python3 -m unittest discover -s src/test/python
```

Maven 生成 `target/sumbrim.war`，测试报告写入 `target/surefire-reports/`。Java 测试默认使用隔离的 H2 数据库。

### 浏览器和脚本测试

- Node.js 测试覆盖前端脚本。Python 测试使用合成数据核对导入器，并检查随项目提供的通胀数据。
- 可选的浏览器测试使用 Playwright、Chromium、本地回环 HTTP 服务、模拟账户和模拟接口。使用已安装的 Chromium 时，通过 `CHROME_PATH` 指定可执行文件。

```sh
node src/test/js/finance-browser-smoke.cjs
```

### 可选的 MySQL 检查

验证 MySQL Connector/J 26.10.0 时，请使用仅监听本地回环地址的一次性实例。测试专用连接属性见 [`IdRecoveryTest`](src/test/java/DatabaseService/IdRecoveryTest.java)、[`CascadeDeletionTest`](src/test/java/DatabaseService/CascadeDeletionTest.java) 和 [`RequestIdentityIntegrationTest`](src/test/java/DatabaseService/RequestIdentityIntegrationTest.java)。[通胀导入测试](tools/inflation/README.zh-CN.md#离线维护)使用 `SUMBRIM_INFLATION_TEST_MYSQL_PORT` 和独立的临时库。逻辑库和身份约定见[数据模型说明](docs/sharding-contract.zh-CN.md)。

## 金额与风险档位

[`Computing`](src/main/JavaWeb/Java/Model/Tools/Computing.java) 将金额规范为两位小数，最小单位为 `0.01`。净资产先按原币种汇总，再换算为报告币种。各风险档内也按此规则处理。换汇和按比例计算时，金额舍入到最接近的最小单位，恰好一半时向远离零的方向舍入。`percentage` 在分母为零时返回零。

在 [`MoneyFinancialModelsTest`](src/test/java/MoneyFinancialModelsTest.java) 中，总额为 `1000.01`、参数为 `21.0` 时，低风险下限为 `100.00`，中风险上限为 `900.01`，高风险上限为 `300.00`。三个界限各自以同一总额计算，不能相加作为总资产。

## 运行配置

以下配置与源码、部署包分开保存。

- 使用 `SUMBRIM_DB_URL`、`SUMBRIM_DB_USER` 和 `SUMBRIM_DB_PASSWORD` 连接数据库。若已配置 DataSource，可使用 `SUMBRIM_DB_JNDI`。
- 生产环境设置 `SUMBRIM_SCHEMA_AUTO_INIT=false`，启动前由维护账号执行结构变更。运行账号仅需对本应用的数据库拥有 `SELECT`、`INSERT`、`UPDATE` 和 `DELETE` 权限。
- `SUMBRIM_ADMIN_USER_IDS` 使用逗号分隔的 `id:generation` 绑定。代次取自 `USERS.GENERATION` 中不可变的 UUID。
- 可选的只读 `SUMBRIM_API_KEYS` 使用分号分隔的 `id:generation:sha256hex` 绑定。使用 [`scripts/export_user_data.py`](scripts/export_user_data.py) 生成密钥，切勿公开明文。
- 汇率仅取自欧洲央行（ECB）。启动及每小时检查一次，保留带日期的 ECB 缓存，失败时继续显示上次有效值及参考日期。部署时保留 `SUMBRIM_EXCHANGE_RATE_CACHE` 所指文件，默认在 Tomcat 的 `work` 目录。仅供参考。
- [通胀率核查](tools/inflation/README.zh-CN.md)在启动时检查到期状态，此后每 24 小时核查全部月份。双机共享任务记录，人工修改与删除优先。

欧洲央行以欧元为基准。界面和导出文件的元数据应注明来源、币种换算方法及显示时的舍入规则。欧洲央行免费提供原始数据。根据[欧洲央行网站条款](https://www.ecb.europa.eu/services/using-our-site/disclaimer/html/index.en.html)，若出售含这些数据的文档，应在付款前以及每次访问时告知买家原始数据免费。

系统拒绝只包含数字 ID 的管理员和 API 绑定。迁移时先补齐历史记录的代次，再将各用户绑定到当前代次。回收的 ID 分配给其他人后不得自动继承原权限。

## 两台服务器与事务

两台主机运行相同的应用，共用服务器 2 上的单一生产 MySQL，私有端口为 332。服务器 1 使用受限 SSH 隧道，校验主机密钥和 JDBC TLS 服务端身份。静态资源和节点编号由本机提供。完成原有移动端来源判断后，[Sumbrim API 中继](ops/cluster/sumbrim-relay/README.zh-CN.md)将符合条件的动态请求通过双向认证的 HTTPS 发往服务器 2。服务器 2 在本地执行 SQL，并保留逻辑入口编号 1。两个入口都执行准入检查，Tomcat 继续复制会话。中继不自动重放请求。共享 MySQL 不可用时，两台主机的数据库操作都会停止，当前没有第二套实时数据库或自动故障切换。

`transaction.backend=atomic` 在一个 InnoDB 事务中处理两个逻辑财务库、共享事务锁、身份代次、操作 UUID 和操作结果。并发写入时检查修订号和代次。已确认回滚的操作可按重试规则处理。若结果未知，保留原操作 ID，先查询结果，再决定是否重试。超时本身不能证明事务已回滚。成功写入只由单个数据库确认。每个应用 JVM 最多使用四个连接，预编译语句缓存最多 64 条。高负载下的延迟仍需实测。

日常运维和重建步骤见机主本地 OneDrive 的 `Linux_Server_*/README.md`。`ops/single-database` 包含单库备份、隔离恢复和有限维护工具，使用前查看相应安全条件和运行记录。恢复副本由机主在本机保管，恢复能力需要通过实际还原来验证。

### 交互读取

网页端调用 `/pageData` 时，在资产或交易筛选参数内指定 `compact: true`，总览请求则在顶层指定。响应保留有序的 `items` 和分页信息。省略此选项的客户端还会收到旧版编号字段。读取较深的分页时，程序按最终合并的排序规则比较两个库的排序键，同值时按同一库顺序决定先后，从而确定各库需要跳过的行数。只有一个库有数据时直接使用偏移量。

每个标签页可在内存中保留最近八组资产和交易数据，最长 15 秒，便于来回切换。缓存保留原修订号，会话或财务数据失效时清空。收到新结果后删除其他修订号的条目。Service Worker 只缓存公开页面框架。修改框架文件时，同步更新 HTML 和 Service Worker 的资源版本并递增缓存键。

## 维护与迁移

迁移前停止所有不兼容的应用写入和导入进程。由机主在本机保管完整数据库、当前 WAR 和 Tomcat 私有配置的恢复副本。在独立数据库中还原，核对原始表行数、字段哈希、关联关系及分录平衡后再变更生产环境。

使用 Java 21、应用类及依赖、Servlet API 和维护账号配置运行 `DatabaseService.CreateAllTables`。已解压 WAR 并安装 Tomcat 时，可在应用目录使用以下命令。

```sh
java -cp 'WEB-INF/classes:WEB-INF/lib/*:/opt/tomcat/lib/servlet-api.jar' DatabaseService.CreateAllTables
```

将 Servlet API 路径替换为目标主机的实际位置。MySQL 的 DDL 会隐式提交。迁移失败时保持写入停止，检查现状后完成幂等迁移，或使用验证过的副本恢复。通过 `SUMBRIM_DB_URL` 指向隔离的演练库，演练成功后再操作生产库。

启动时检查共享实例内的两个逻辑库，拒绝不兼容的级联外键操作。账本使用非级联外键，显式先删除子记录。`CREATE TABLE IF NOT EXISTS` 不会修改现有约束，变更前需要演练并验证迁移。元数据检查仅验证结构。

迁移会增加不可变的记录代次、编号协调和历史高水位信息、大段缺号的区间记录，并在两张资产表加入允许为空的 `CLOSED_ON` 日期。支持归档的版本上线前，两个逻辑库都须完成关闭日期迁移。原有回收表继续保存明确回收的编号。每次启动时 `SetIds` 会核对所有可回收编号的表，无法确认一致时拒绝启动。分配、插入、删除和回收都在同一业务事务内完成。少量缺号写回回收表，大段缺号用区间表示，避免逐个加载和插入。

删除账户时清除相关交易和完整的成对转账，冲回仍存在的对方账户余额，显式删除子记录并回收整数编号。历史转账无法配对或归属引用损坏时，须根据原始凭据修复。`POST /deleteUser` 删除当前登录用户的数据并使会话失效。

## HTTP 身份约定

登录和读取成功时返回 `userGeneration`，写请求通过 `X-Sumbrim-User-Generation` 发送。列表每行返回 `generation`，编辑和删除时提交选中该行时取得的值。收支请求包含 `platformGeneration`，转账请求包含 `fromPlatformGeneration` 和 `toPlatformGeneration`。选择器提供账户代次。缺失或过期的身份会被拒绝，防止旧页面修改复用同一数字编号的新记录。界面和银行导入工具保留选中数据时的身份。

保留 HTTPS、同源检查、Secure/HttpOnly Cookie 和十分钟会话超时。反向代理必须覆盖 `Host` 和转发头，应用仅信任本机回环转发。公开注册仍由原 Servlet 策略控制。列表默认每页 100 行，服务端强制执行分页上限。

## 私有数据

Python 账单导入器按银行账户组织在 `src/main/Python` 下。凭据、银行账单、私有交易内容、检查点和数据库副本均不进入源码包。详见[导入工具和私有输入要求](src/main/Python/PRIVACY.zh-CN.md)及[通胀数据维护](tools/inflation/README.zh-CN.md)。[2026 年 7 月品牌审查](docs/legal-and-brand-review.zh-CN.md)记录了项目更名情况。

## 期间表现

登录后打开「财务报告」。购买力估算使用 Sumbrim 已记录的账户余额、交易和通胀数据。下方可查看已保存的期间报告。计算依据见[期间表现](docs/period-performance.zh-CN.md)。

## 标识符复用

[标识符复用规则](docs/identifier-reuse.zh-CN.md)列出可安全复用的数字 ID、事务和代次要求，以及禁止回收的标识符。

## 发布与恢复

保留 WAR 文件名 `sumbrim.war` 和 Maven 版本号 `current`。发布时记录 Git 提交、UTC 时间和包摘要。数据库和配置按时间保存到服务器外。在隔离环境试恢复，再替换先前的备份。
