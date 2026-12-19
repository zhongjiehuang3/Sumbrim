# 月度通胀率核查与维护

[English](README.md) · [简体中文](README.zh-CN.md)

## 运行中的每日核查

Tomcat 在后台检查共享数据库中的到期时间。首次启动或错过一轮时立即核查全部历史，之后每 24 小时核查一次。两台都停机时任务暂停，恢复后一次补齐。服务器通过原有原子事务写入任务凭据，15 分钟后未完成可由另一台接管。过期的任务不能提交。移动计算节点不执行。下载在事务外，使用固定 HTTPS 地址、大小和时间限制，拒绝重定向。来源失败时保留上次有效值，遵守更长的 Retry-After 等待时间。

按参考月的 15 日存储总体同比。BLS 与加拿大统计局的未季调指数按上年同月计算，保留一位小数。其他当前数据来自英国 ONS、欧盟 Eurostat、日本统计局 e-Stat 文件、香港政府统计处、澳大利亚 ABS 和新加坡统计局。早期区段只核对对应口径的 BIS、e-Stat 和 ABS 序列。BIS 的中文说明并非官方翻译，不对其统计数据额外收费。人民币自 2008 年 1 月、瑞郎自 1983 年 12 月起的记录仅做本地检查。暂停使用授权未确认的自动渠道，不接入商业图表。来源和许可见应用的「数据来源与计算方法」。具体数据集、条款或用途改变时应先复核使用权限。

管理员增删改沿用原有鉴权，系统同时记录涉及的月份。初次比对发现的未知差异、一次超过 12 项的同系列修订、超过 2 个百分点的差异或绝对值达到 100% 的变动留待复核。缺月不插值，零与负数有效。校验失败则事务整体回滚。只有通胀业务数据实际变化才推进业务版本。

生产环境使用现有 CLUSTER_OPERATIONS 和 CLUSTER_RESULTS 记录任务，所有者为 `system:inflation:v1`。日志保留来源、文件摘要、可用的发布日期、核查时间、变更前后值及人工保护范围。请将这部分记录与通胀历史一同保留。独立验证库用 CreateAllTables 创建 INFLATION_SYNC_LOG。查看 Tomcat 的 `Sumbrim inflation` 日志和页面核查状态可定位未完成的来源。下方工具只用于离线维护，执行前需与管理员操作记录核对。

## 离线维护

该工具将统计机构的每月观测数据与有记录的历史数据系列相结合。请参阅 [来源覆盖范围和警告](data/SOURCE_NOTES.zh-CN.md). 数值为每月标题 **年增长率**, 参考月份正常化为其 15 日。欧元使用标题HICP。数值为小数点后两位数； 零和负通货膨胀是有效的。

进口商保留提供的源月份之外的现有观测。源观测替换了相同货币和月份的冲突现有值，并且模拟运行报表列出了这两个值。如果一个月内的旧行相互不一致，导入者只有在提供的经过验证的来源明确涵盖该月并分别报告每个旧值时才能解决这些问题。源覆盖范围之外的旧月份冲突会停止操作。缺少的月份不是发明的或是延续的。只有相邻的已知月份的相同值才合并； `OBSERVED_THROUGH` 保留每个组合区间的最后一个月份。没有该字段的现有行仅计为其自身月份的观测值。

使用安装了PyMySQL的Python 3.10 +。供应 `SUMBRIM_DB_URL` (例如 `jdbc:mysql://localhost:3306/sumbrim`)和 `SUMBRIM_DB_USER` 通过维护环境，或指定 `--database`, `--db-user`, 并 `--socket` 明确地。当两者都没有时，会安全地要求输入密码 `SUMBRIM_MIGRATION_PASSWORD` 非 `SUMBRIM_DB_PASSWORD` 是的，是的。`--prompt-password` 总是交互式地请求它，并忽略两个密码环境变量。不要将凭据放入 URL、命令行、源代码或输出文件中。应用运行时身份可以保留仅限 DML 的特权; 迁移使用单独的维护身份。

从此项目目录分别运行每个命令。默认值为只读:

```sh
python3 tools/inflation/import_inflation.py
```

对于服务器维护身份及其单独安装的 PyMySQL 库，等效的交互式试运行为:

```sh
env PYTHONPATH=/root/sumbrim-maintenance-libs python3 tools/inflation/import_inflation.py --db-user root --database sumbrim --socket /var/run/mysqld/mysqld.sock --prompt-password
```

如果不同，请用现有配置的数据库名称替换数据库名称。密码提示不会回声，并且不包含 shell 参数 secret。

查看源覆盖范围、新月份、旧/源值冲突和最终行数。在部署维护窗口中，在停止旧应用程序后应用，这样旧代码就无法在没有新锁的情况下同时修改膨胀行:

```sh
python3 tools/inflation/import_inflation.py --apply --maintenance --backup-dir /root/sumbrim-inflation-backups
```

在应用之前，运行项目的 `DatabaseService.CreateAllTables` 维护入口点对备份的数据库，并允许其 `SetIds` 然后再进行一致性检查。进口商要求现有 `OBSERVED_THROUGH` 不可改变 `GENERATION` 独特的货币/日期索引， `INFLATION_SERIES_LOCK`, `ID_ALLOCATION_STATE`, 并 `ID_RECOVERY_RANGES`. 它不执行架构更改或迁移过时的负值计数器。`--maintenance` 确认停止不兼容的旧应用程序实例和导入程序。

`--apply` 当存在时锁定原子快照保护，然后按应用顺序锁定膨胀序列及其分配器。更改导入将护卫和业务修订一起推进。重复相同的导入将使两者保持不变。它在任何突变之前写入并验证锁定的膨胀行(包括代 ) 、 显式回收池、分配高水位状态和恢复范围的独占模式 0600 备份。导入器只更新更改的间隔，并明确删除/回收被替换的启动。现有的货币/启动身份保留其 ID 和生成。新启动接收新生成的 UUID 和显式池或恢复范围中最小的安全 ID; 只有一个空池允许电流 `MAX(ID)+1`. 新删除的 ID 可以在同一事务中重用。它永远不会替换整个表。重复相同的导入操作会保持观测和身份元数据不变。

数据更改、ID 声明、回收和高潮更新在每月进行准确的回读和活动/可重用 ID 检查后一起提交。备份、插入、删除或验证失败会回滚整个事务。声明的引用删除通胀间隔停止导入，而不是依赖外键级联删除。

将私有备份保存在 Web 应用程序和源存档之外。还原是一种单独的维护操作:停止所有写入，获取相同的锁，在一个事务中还原保存的行，并保留其原始 ID 和生成时间，以及该表的记录器、分配状态和恢复范围，并在恢复写入之前验证还原的月度数据和 ID 不变量。切勿仅还原观测行，同时保留后续循环状态。保留正常的数据库备份，用于模式和全数据库恢复; 不要提交私有备份文件。

新的管理员 CRUD 操作使用相同的序列锁并保留这些间隔规则。加入一个已覆盖的月份，以相同的利率是等效的。不同的速率返回 409，并且需要先编辑/删除现有区间。编辑多个月的时间间隔会改变其整个利率，同时保留其日期和货币; 移动这些字段返回 400。删除行将删除其整个显示区间。相邻的相同已知区间自动合并，而空格仍然是空格。

离线从提取的观测值重建源 CSV,并与存档图表进行比较:

```sh
python3 tools/inflation/data/build_dataset.py
```

运行导入器逻辑测试:

```sh
python3 -m unittest discover -s src/test/python -p test_inflation_import.py
```

可选的 real- MySQL 导入器测试仅使用一次性 `sumbrim_inflation_import_test` 使用无密码本地测试 root 帐户在 localhost 上创建模式。用以下方法准备该模式: `DatabaseService.CreateAllTables`,然后设置 `SUMBRIM_INFLATION_TEST_MYSQL_PORT` 当运行同一测试命令时，将其发送到隔离测试服务器的端口。没有这个显式变量， MySQL 情况将被跳过。不要将测试运行时指向生产 MySQL 实例。
