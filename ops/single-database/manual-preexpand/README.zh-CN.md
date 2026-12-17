# 评估了 WAR 扩展前的 Tomcat 11

[English](README.md) · [简体中文](README.zh-CN.md)

该助手是当前版本的部署候选者 `tomcat.service` 以及 `/var/lib/tomcat/webapps`. 它不会启动或停止任何服务，修改 WAR,或触摸数据库。无 `--execute`, 它只打印一个平面图，并不会对文件或网络进行更改。

Tomcat 11.0.27's `ExpandWar` 如果跟踪器缺失或与 WAR 的修改时间相同，则返回一个现有目录。仅仅通过这种检查并不能证明目录的内容与 WAR 匹配。该助手将每个提取的文件与经过审查的 WAR 进行比较，拒绝额外的文件、符号链接、危险路径、重复和大小写冲突的名称、路径碰撞、ZIP 炸弹和意外的嵌入式上下文覆盖。设置一个空的 `META-INF/war-tracker` 返回 WAR 的修改时间并再次验证。资料来源： <https://raw.githubusercontent.com/apache/tomcat/11.0.27/java/org/apache/catalina/startup/ExpandWar.java>. 主机设置在以下文档中有所描述: <https://tomcat.apache.org/tomcat-11.0-doc/config/host.html>.

唯一的 server.xml 变化是 `Host` `unpackWARs="false"` 至 `"true"`, 保留文件的其余部分。原始文件可能包含秘密，存储在所有者私有根预映像目录中，绝不能打印或发布。如果目标展开目录已经匹配每个文件、其跟踪器、所有者和权限，则将重用该目录。未匹配的根所有的不可写树将完好无损地移动到私有预映像目录; 它从来不会递归删除。拒绝了意外的路径或不安全的所有者。失败或中断的运行是 **未完成**:保留其阶段目录和预映像，保持 Tomcat 停止，并在决定如何继续之前检查。不要盲目地重复。

## 所需的操作员保障措施

该助手不会建立独占锁或安全地调和中断运行。一个操作员必须拥有一个专用维护窗口，停止并在运行时掩码两台主机上的条目、检查器和 Tomcat，验证有效掩码和递归清空服务 cgroups,并防止自动化解掩码或启动服务。不要运行并发部署。特权管理员可以覆盖这些措施。在任何后续运行之前，检查每个现有 intent、阶段、预映像和原始 worker 或 systemd 作业; 调和未知的原始结果，然后再决定要做什么。永远不要在新的 UUID 下盲目重新运行。保留私有预映像，直到独立验证。

## 手动部署顺序

1. 备份当前系统并验证恢复证据。确认哪五个 WAR 是新审查的发行版，并验证每个 SHA- 256。通过经过审查的战略部署计划部署程序分阶段进行。这个帮助程序读取当前在 `webapps`; 从历史上推断出来的 `release-atomic` 目录。
2. 停止正常输入和 Tomcat 按照当前操作指南。验证 Tomcat 的单元是不活动的， `MainPID` 以及 `ControlPID` 这个函数的值为零，它的c组为空。确保在此过程运行期间，没有管理员或服务修改部署。助手也检查这些条件。
3. 在每台服务器上，将此脚本复制到 root 拥有的私有临时路径，并对照已审查的发行版验证其 SHA- 256。创建一个 **新增**, root 所有的 mode- 0600 清单文件仅包含:

   ```json
   {"wars":{"ROOT.war":"<64-lowercase-hex>","sumbrim.war":"<64-lowercase-hex>","murmwick.war":"<64-lowercase-hex>","ucost.war":"<64-lowercase-hex>","vellrill.war":"<64-lowercase-hex>"}}
 ```

 将每个占位符替换为实际独立审查的 SHA- 256。验证安装的五个 `webapps` WAR 匹配这些值。记录清单的 SHA- 256 以及一个新的 UUID; 永远不要重用不确定的运行 ID。只有在所审查的安装的 WAR 哈希值相同的情况下，才能在两台主机上使用相同的清单。
4. 审查无效应计划:

   ```sh
   sudo python3 -B /absolute/path/preexpand_wars.py
 ```

5. 运行一次显式操作，替换私有清单路径、其验证的哈希值和新运行 UUID:

   ```sh
   sudo python3 -B /absolute/path/preexpand_wars.py --execute --run <UUID> --manifest /absolute/path/private-manifest.json --manifest-sha256 <MANIFEST-SHA256>
 ```

6. 要求 `VERIFIED_TOMCAT_STOPPED`. 保留私有预映像，直到新部署经过独立验证，且不再需要安全回滚。不要发布 server.xml 预映像。开始之前，请再次验证所有五个 WAR 和展开的树，并确保不存在过时的临时目录或意外的上下文文件。永远不要仅仅依赖跟踪器时间戳。
7. 启动 Tomcat 并在当前文档中输入条目。检查四个经过入口检查的应用程序和 Vellrill 静态路径的实际流程和准备状态、确切加载的部署资源、经过身份验证的业务读取、应用程序按授权写入以及实际启动时间。该助手本身不会验证 Tomcat 启动、提供程序可用性、应用程序功能、数据一致性或性能。在两台服务器上重复所有检查; 然后才能打开正常服务。
8. 如果要还原，请停止输入并检查 Tomcat，检查私有预映像和当前安装的文件，保留任何新数据/配置，并恢复以前验证过的匹配的 WAR/tree/ server.xml 集。不要在不同的 WAR 旁边重新激活旧目录。重新启动前重新验证跟踪器、全部内容哈希和访问权限。清理私有预映像是单独的、经过审查的操作。

目录由 root 拥有，组 `tomcat`模式 0750； 文件是由 root 拥有， 组 `tomcat`, 模式 0640。该助手在计算了未压缩的 WAR 内容后，将物理磁盘的空闲量保持在 4,000,000,000 字节或更高，而不声称特权进程不能消耗保留空间。
