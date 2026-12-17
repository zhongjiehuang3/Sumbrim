# 联系页面重定向发布 — 16 十一月 2026

[English](contact-redirect-release-2026-11-16.md) · [简体中文](contact-redirect-release-2026-11-16.zh-CN.md)

两个应用程序主机在维护运行中更新 `0a532cea-162e-4677-bd98-120a80177c6a`. Sumbrim 的登录通知链接到个人网站上的联系页面。Murmwick 的登录对话框也做同样的事情。两个链接都选择了英文或中文联系页面的界面语言。

发布的版本是从以前部署的WARs中汇编而来的。仅财务变动 `index.html`, `assets/js/app.js`, `sw.js` 以及传统注册页面。只改变了Murmwick `index.html`, `i18n.js` 及其匹配的浏览器调用源副本。其他 WAR 条目，包括服务器类，保持不变。

| 应用程序 | 上个战争256 | 新战争SHA-256 |
| --- | --- | --- |
| Sumbrim | `e900830af0050a533ef161e0abfa332dd6777a4b00831f275f8118ebbbbdafa8` | `27a33bc0aff1d08db40638c735c5dfc40f318e721f2734a40b7fd921a70aedac` |
| Murmwick | `626aaf38c6ba806d7ca2b1afef449140fd705eaaa13442ebd42bff06275973df` | `f21caef8b0f888358d2da00d90602945205d484ff9a5c6253d11dab00c506132` |

组合、 UCost 和 VELLRILL WARs 被保留。每个主机保留以前的 Finance 和 Murmwick WAR 以及发布收据 `/var/lib/codex-validation/contact-release-0a532cea-162e-4677-bd98-120a80177c6a/before`; 前面的扩展树保留在下面 `/var/lib/codex-validation/preexpanded-war-preimages/0a532cea-162e-4677-bd98-120a80177c6a`. Server 2 还保留了该发行版中以前的监视器和容量验证文件 `before` 目录。监视器和证明被反弹到新的 Murmwick WAR; 没有容量阈值或其他证明字段发生变化，也没有声明新的容量测试。

安装前备份 `3aa2642c-8ef1-4cf3-975d-371b8c40a831` 创建时停止了两个应用程序堆栈。该表 SHA- 256 是 `ed1c6bb64dfb511256fb6257f95bed52f1d23c8e99402100efd77b1888e3c570`. 所有四个加密组件都与清单进行了对照，并使用两个恢复密钥进行了身份验证。孤立恢复 `da126bac-2550-44b7-81b9-2eba873fb002` 通过对照那个确切的清单和内容摘要; 其 MySQL 进程退出，所有权清理完成，生产数据目录身份保持不变。这不是空白主机重建，也不是对授权、例程、事件和触发器的全面测试。

重启后，所有四个本地接入检查和VELLRILL路径都通过了两个主机。两个公共 HTTPS 条目都提供了修订后的 Finance 和 Murmwick 资产的准确副本; 两个版本的组合联系人页面都可以访问。浏览器跟踪每个修改后的中文联系链接到预定页面，并在渲染的接口和公共端点检查中检查英文目标。Server 2 的监视器报告了数据库、储备和容量模型的准备状态，而 Server 1 的 MySQL 则保持蒙版。没有进行经认证的业务交易或付费模型请求。现有已登录会话可能需要在重新启动后重新登录。
