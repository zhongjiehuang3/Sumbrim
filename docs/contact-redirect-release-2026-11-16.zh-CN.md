# 联系页面跳转更新记录 — 2026 年 11 月 16 日

<a name="联系页面重定向发布--16-十一月-2026"></a>

[English](contact-redirect-release-2026-11-16.md) · [简体中文](contact-redirect-release-2026-11-16.zh-CN.md)

两台应用主机在维护任务 `0a532cea-162e-4677-bd98-120a80177c6a` 中完成更新。Sumbrim 的登录提示和 Murmwick 的登录对话框均链接到个人网站的联系页面，目标页面的语言随界面切换为英文或中文。

## 发布包

这次更新在此前部署的 WAR 包上制作。Sumbrim 仅改动了 `index.html`、`assets/js/app.js`、`sw.js` 和旧版注册页。Murmwick 仅改动了 `index.html`、`i18n.js` 及对应的浏览器调用源码副本。两个包中的服务器端类和其他文件均保持原样。

| 应用 | 上一版 WAR 的 SHA-256 | 新版 WAR 的 SHA-256 |
| --- | --- | --- |
| Sumbrim | `e900830af0050a533ef161e0abfa332dd6777a4b00831f275f8118ebbbbdafa8` | `27a33bc0aff1d08db40638c735c5dfc40f318e721f2734a40b7fd921a70aedac` |
| Murmwick | `626aaf38c6ba806d7ca2b1afef449140fd705eaaa13442ebd42bff06275973df` | `f21caef8b0f888358d2da00d90602945205d484ff9a5c6253d11dab00c506132` |

Portfolio、UCost 和 VELLRILL 的 WAR 包保持原样。两台主机均保留了以下文件。

- 上一版 Sumbrim 和 Murmwick 的 WAR 包及发布回执保存在 `/var/lib/codex-validation/contact-release-0a532cea-162e-4677-bd98-120a80177c6a/before`。
- 上一版解压目录保存在 `/var/lib/codex-validation/preexpanded-war-preimages/0a532cea-162e-4677-bd98-120a80177c6a`。

服务器 2 还在此次发布的 `before` 目录中保留了上一版监控程序和容量验证文件。两者已重新绑定到新的 Murmwick WAR 包。容量阈值和其他验证字段未变，本次记录不包含新的容量测试结果。

## 备份与隔离恢复

安装前，两台主机都停止了应用服务，并创建备份 `3aa2642c-8ef1-4cf3-975d-371b8c40a831`。清单的 SHA-256 为 `ed1c6bb64dfb511256fb6257f95bed52f1d23c8e99402100efd77b1888e3c570`。四个加密组件均已对照清单核验，并用两把恢复密钥完成认证。

隔离恢复任务 `da126bac-2550-44b7-81b9-2eba873fb002` 通过了同一份清单和内容摘要的核验。任务的 MySQL 进程已退出，临时资源已清理，生产数据目录标识保持不变。验证范围不包括空白主机重建，也未全面测试授权、存储例程、事件和触发器。

## 重启后核验

两台主机的四项本地准入检查和 VELLRILL 路由检查均通过。两个公开 HTTPS 入口提供的 Sumbrim 和 Murmwick 资源与更新后的文件一致。Portfolio 的中英文联系页面均可访问。浏览器逐一验证了中文链接的跳转，英文链接则通过渲染后的界面和公开端点核验。

服务器 2 的监控程序报告数据库、预留资源和容量模型均已就绪。服务器 1 的 MySQL 服务仍处于屏蔽状态。此次核验没有执行需要登录的业务交易或付费模型请求。重启后，已有会话可能需要重新登录。
