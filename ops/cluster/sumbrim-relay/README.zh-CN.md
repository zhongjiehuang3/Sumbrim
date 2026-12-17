# Sumbrim API路由

[English](README.md) · [简体中文](README.zh-CN.md)

Frankfurt 条目通过一个相互身份验证的 HTTPS 连接将每个支持的动态请求发送到 London 应用程序。伦敦应用程序使用本地 MySQL。这样即使在请求执行许多同步数据库操作时，也能限制 API 交换的网络延迟。请求主体、会话 cookie、操作 ID 和逻辑入口保持完整。两个代理都不会重试请求。超时会使通常的操作状态查找保持有效。

这两个公共条目都保留了它们自己的静态路径和服务器身份。移动分行仍然具有优先权。两个本地接收检查必须在中继路径上成功。原始的 Frankfurt Tomcat 和数据库隧道仍然支持本地检查和维护。如果 London 应用程序或中继不可用，即使 Frankfurt Tomcat 正常运行，转发的请求也可能会失败。

## 部署布局

条目发布者拥有 `/etc/nginx/nginx.conf`. 两个生成的条目包括 `/etc/portfolio-apex/*.conf` 上下文中使用的字符串将渲染文件安装为 `/etc/portfolio-apex/sumbrim-relay.conf` 每个节点上。伴随目录 `/etc/portfolio-apex/sumbrim-relay/` 是由 root 拥有，模式为 0700。其文件是模式 0600。将密钥和备份副本保存在存储库之外。

从此目录运行，使用环境中的实际 IP 地址。部署不同的 WAR 时，请查看 servlet 列表。直接传输只接受在规范上下文下列出的路径。本地条目也接受上下文无关的公共别名。

```sh
python3 -B test_routes.py -v
python3 -B routes.py 1 "$LONDON_IPV4" > node1.candidate
python3 -B routes.py 2 "$FRANKFURT_IPV4" > node2.candidate
```

集成测试使用短暂的侦听器、测试身份和假应用程序。在 Linux 上运行它们，使用 Nginx 、其 HTTP SSL 和授权请求模块，以及可用的 OpenSSL。

1. 在新安装中，在每个主机上生成一个专用的本地 TLS 身份。使用具有匹配 DNS SAN、数字签名使用和 CA 禁用的自签名 P- 256 叶。使用 `sumbrim-edge.internal` 法兰克福的酒店 `sumbrim-origin.internal` 伦敦的酒店商店 `local.key` 以及 `local.crt` 发送主机上。仅传输公共证书，通过可信管理连接验证其 SHA- 256 并将其安装在相反的主机上，如下所示: `peer.crt`. 两个对等机构彼此固定对方的证书。初始对过期 **11 12月(半天) 2031 世界协调时**. 在到期之前更换引脚。对于轮换，请暂时信任每个主机上的旧和新对等证书，切换身份，验证两个方向，然后退出旧引脚。
2. 首先安装伦敦。其专用虚拟主机共享端口 443，需要法兰克福客户端证书和源地址，并检查端口 944 上的本地接入。保持正常公共虚拟主机不变。运行 `nginx -t` 在每次优雅的重装之前。使用客户端身份测试来自 Frankfurt 的私有源，并验证没有它的请求会失败。
3. 关于法兰克福，创建 `/var/lib/nginx/entry/sumbrim` 用户 root、组 www-data 和模式 0710 **开始应用准入或测试之前 Nginx**,包括重建。Nginx 创建运行时套接字。安装 `prepare_socket.py` 文件夹中找不到文件如果不干净的关机留下了一个陈旧的插槽，运行 `/usr/bin/python3 -I -B /etc/portfolio-apex/sumbrim-relay/prepare_socket.py` 冷启动前。保持 Nginx 服务单元不变。出版商检查 `systemctl show nginx -p DropInPaths --value` 发布更改后的配置时(包括运行状况过渡时)为空。核实 `Publisher(config).master()` 从安装的入口模块中检查所有应用程序的新增入口，并在发布后跨多个观测进行检查。
4. 安装 Frankfurt HTTP 包含。内 `/etc/node3-public-relay/edge-mobile-http.conf`,保留所有现有的移动 TLS 指令，并一次性添加下面的单行。钩子只设置 Sumbrim 变量。其默认值与原始单个数据库映射相匹配。移动源的选择仍然在入学后独立发生。检查生成的配置是否仍然使用原始默认值 `four_sumbrim_any` 两个动态代理位置都包含此文件。

```nginx
set $four_sumbrim_upstream $sumbrim_api_target;
```

5. 支票 `nginx -t` 并优雅地重新装载。使用固定到其地址的公共主机名独立验证每个条目。支票 `/api/server`, `/api/cluster-health`, `/getExchangeRates`, 静态资产， 匿名 POST 到 `/pageData` ( 401 )和外部 `/internal/recovery-ready` (404). 验证其他应用程序的入学情况。比较一系列热请求，不包括第一个 TLS 握手。

## 回滚

在 Frankfurt 上，只从共享 include 中移除添加的钩子。原始文件将保存为 `edge.original` 文件夹中找不到文件与 `edge.candidate` 在恢复任何完整文件之前，以便保留后续更改。将法兰克福继电器配置移出 `*.conf` 测试和重装 Nginx。验证当地身份、健康状况和汇率，然后允许飞行请求完成。最后退休伦敦的接力包括另一个验证优雅的重载。没有 Tomcat 部署或数据库还原。
