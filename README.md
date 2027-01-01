[![Powered by DartNode]( https://dartnode.com/branding/DN-Open-Source-sm.png)]( https://dartnode.com "Powered by DartNode - Free VPS for Open Source")
# Aurora---前后端分离博客

### 轻量版后端: https://github.com/zhouyqxy/aurora_Lite

## 前言

- 开源不易，希望大家star支持一下
- 由于本人还在上学，主语言并不是Java，所以项目更新频率较慢，但是本项目会长期维护，有问题可以提issue，
  同时也欢迎大家来共建此项目，包括但不限于：bug 修复、代码优化、功能开发等等

## 在线地址

- 前台链接：[www.linhaojun.top](https://www.linhaojun.top)
- 后台链接：[admin.linhaojun.top](https://admin.linhaojun.top)
- 演示账号：test@163.com，密码：123456

## 效果图

### 图片1：
![图片1](https://s3.bmp.ovh/imgs/2023/06/25/8a6ad38dfb27bb3a.png)

### 图片2：
![图片2](https://s3.bmp.ovh/imgs/2023/06/25/7036a13dc0a0488a.png)

## 相关技术

### 前端：

- 样式来自于：[hexo的aurora主题](https://github.com/auroral-ui/hexo-theme-aurora)
- 基础框架：vue3(前台) vue2(后台)
- 状态管理：pinia(前台) vuex(后台)
- 路由组件：vue-router
- 网络请求：axios
- 其他技术：详见前端项目的package.json

### 后端：

- 基础框架：springboot
- ORM框架：mybatisplus
- 权限框架：springsecurity
- 缓存中间件：redis
- 消息中间件：rabbitmq
- 搜索引擎：elasticsearch
- 对象存储：minio
- 定时任务：quartz
- 其他技术：详见后端项目的pom.xml

## 后续计划

- [ ] 前台代码优化
- [ ] 后台vue3重构
- [ ] 后端提供轻量化选择

## 推送 master 自动发布到腾讯云

`.github/workflows/aurora.yml` 在推送到 `master` 后运行。首次推送前完成以下设置。

1. 为 Actions 单独生成一对无口令的 SSH 部署密钥，例如在本地执行 `ssh-keygen -t ed25519 -f ~/.ssh/aurora_actions -C aurora-actions`。文件名已存在时请换一个新名称。
2. 通过已有的服务器管理连接，把 `aurora_actions.pub` 的完整公钥追加到腾讯云服务器的 `/root/.ssh/authorized_keys`，保留原有条目。该密钥拥有 root 权限，请限制能修改生产工作流及推送到 master 的人员。
3. 在 GitHub 仓库的 Settings → Environments 中创建或打开 `production`，将部署分支限制为 `master`。在 Environment secrets 中添加 `TENCENT_SSH_KEY`，值为本地 `aurora_actions` 私钥的完整内容（含首尾两行）。不要把私钥提交到仓库。若启用人工审批，发布会等待批准。
4. 确认提交包含两个 `tencent*.sh` 脚本、后端版本接口与 Maven 构建信息配置、管理端根路径配置及工作流。推送后到 Actions → Aurora Tencent deployment 查看发布编号。

GitHub 使用 Java 8 和 Node.js 16 运行 `bash tencent.sh --bundle`。构建成功后，独立的发布任务检查 master 最新提交，校验压缩包和 SSH 主机公钥，通过 22 端口上传并运行 `tencent-activate.sh`。服务器需允许 GitHub 托管运行器通过 SSH 连接。更换服务器或主机密钥时，请通过可信的服务器控制台核对并更新工作流中的主机公钥。

发布会短暂停止后端，保留服务器上的生产配置。切换后检查前后台静态资源、API 和版本号，失败时尝试回滚。旧容器和发布目录会保留，请定期检查磁盘空间。手动运行工作流时，仅选择 `master` 会发布，其他分支只构建。

## 腾讯云现有站点的发布验证

在仓库根目录用 Git Bash 执行。发布前可在服务器上运行 `curl -i http://127.0.0.1/api/deploy/version` 记录当前版本。首次部署此接口之前，旧版本返回 404。

- `bash tencent.sh --build` 仅本地构建，不更改服务器。
- `bash tencent.sh --bundle` 將發布包和啟動腳本保存在 `target/tencent/<發布編號>/`，供 MCP 等已認證的傳輸方式使用。這個選項本身不會上傳或切換服務。
- `bash tencent.sh --publish` 重新构建并上传，短暂停止旧后端，切换前后台，检查 8080、80、90 三个入口。检查失败会尝试回滚。
- 每次构建都会生成独立的 `Release ID`，即使源码未改也会产生新编号。以本次 **publish** 输出的编号为准。

发布后在服务器上执行以下命令，确认返回的 `data.releaseId` 与本次发布编号一致。`data.builtAt` 是 UTC 构建时间。该接口标识运行中的后端构建，不查询 Git 远程分支。

```bash
curl -i http://127.0.0.1:8080/deploy/version
curl -i http://127.0.0.1/api/deploy/version
curl -i http://127.0.0.1:90/api/deploy/version
```

## 统一登录（可选）

博客与管理后台可接入独立的 [aurora-auth 认证中心](aurora-auth/README.md)，支持已有邮箱账号、GitHub 和 Gitee。认证中心需要 JDK 17 或更高版本，原业务后端仍使用 JDK 8。新入口默认关闭。启用后已有用户需要重新登录，部署前请先阅读数据库、签名密钥和回调地址配置说明。

## 快速开始

一键安装

执行如下命令一键安装 Aurora 博客：

```shell
curl -sSL https://kangxianghui.top/api/Util/OnlineView/aurora_shell/aurora_install.sh -o aurora_install.sh && sh aurora_install.sh
```

此命令适用于：CentOS 操作系统

## 部署

- 详见项目部署文档

## 交流群

- QQ群：338371628

## 鸣谢

- 感谢[jetbrains](https://www.jetbrains.com/)提供的开源开发许可证
