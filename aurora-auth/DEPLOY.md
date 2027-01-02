# 用 GitHub Actions 发布 Aurora Auth 到腾讯云

[工作流](../.github/workflows/auth.yml) 单独构建 JDK 17 服务。[部署脚本](tools/tencent-auth.sh) 在腾讯云宿主机运行，使用 Docker 和预先生成的签名文件。部署期间 Auth 会短暂停机。部署脚本不执行数据库迁移，也不切换博客登录方式。

## 1. 先运行 CI

将这些文件和 Auth 代码一起推到 `work`。在 GitHub → Actions → Aurora Auth Tencent 查看构建结果，下载 `auth-运行编号` 制品。内含 auth.jar、tencent-auth.sh 和 SHA256SUMS。保留 3 天。

| 事件 | 行为 |
| --- | --- |
| PR 或推到 work，涉及 aurora-auth/ 或 auth.yml | Maven clean verify 和打包 |
| 推到 master，涉及上述路径 | 构建，通过生产开关和环境审批后部署 |
| Actions → Run workflow | 选择 master 可补发，其他分支只构建。工作流进入默认分支后使用 |

仅修改 Auth 路径会跳过旧博客发布。首次合并整个 work 同时涉及博客代码，会触发原有博客流水线，合并前请检查两边配置。开关只控制 Auth。

## 2. 首次准备服务器

目标沿用博客配置 `root@43.139.138.244`，主机公钥已固定。以下命令在服务器以 root 运行。先通过受信任渠道把本目录的 auth.env.example、tools/tencent-auth-env.sh 和 tools/generate-key.py 复制到 /opt/aurora-auth/（先创建目录）。不要上传现有私钥到 GitHub。

```bash
install -d -m 700 /opt/aurora-auth
cd /opt/aurora-auth
docker pull eclipse-temurin:17-jre
docker network inspect aurora-auth-net >/dev/null 2>&1 || docker network create aurora-auth-net
for c in mysql redis; do
  docker inspect -f '{{json .NetworkSettings.Networks}}' "$c" | grep -q '"aurora-auth-net"' ||
    docker network connect aurora-auth-net "$c" || exit 1
done
```

原有容器使用默认 bridge，保留原网络。重建任一依赖容器后重新检查网络连接。若生产机无法拉取镜像，先在同架构机器拉取并用 docker save / docker load 导入同名镜像。

服务器 Python 目前缺少 cryptography。使用系统包管理器安装 python3-cryptography，或在独立虚拟环境安装后用该环境的 Python 执行生成工具。首次运行以下命令，已有签名文件时沿用并备份。

```bash
cd /opt/aurora-auth
umask 077
test -e signing.jwk || python3 generate-key.py signing.jwk
chown 10001:10001 signing.jwk
chmod 400 signing.jwk
test -e auth.env || bash tencent-auth-env.sh
chmod 600 auth.env
vi auth.env
```

[环境模板](auth.env.example) 默认走 SSH 隧道。[初始化脚本](tools/tencent-auth-env.sh) 读取宿主机 /etc/aurora/application-prod.yml 的 MySQL 账号密码、Redis 端口、密码与库号，地址使用 Docker 服务名 mysql 和 redis。仅支持当前简单标量格式，不覆盖已有文件。配置变更后手动同步 auth.env。博客当前使用 MySQL root，仅建议临时复用。正式上线前换受限账号，只授予本服务数据库权限。每行 KEY=value，使用 LF，无 export 或引号。不要提交凭据。

**启用部署前完成 [账号迁移](MIGRATION.md)。** 腾讯云 aurora_auth 旧版视图库需要升级，不能直接运行全新安装脚本。新版本需要独立的 auth_account 表和博客侧 t_oidc_identity 映射。旧库升级、备份、停写、检查和回退步骤见迁移指南。

## 3. 暂时不用证书

跳过下面的 HTTPS 配置，直接按第 4 节发布。在本机 PowerShell 建立隧道并保持窗口打开。

```powershell
ssh -N -o ExitOnForwardFailure=yes -L 127.0.0.1:19000:127.0.0.1:19000 root@43.139.138.244
```

打开 http://127.0.0.1:19000/login 。无需对外开放 19000。模板中的 AUTH_SECURE_COOKIE=false 仅用于此回环模式，脚本关闭转发头解析。先检查登录页和账号登录。完整 SSO 请在本机按 [快速指南](QUICKSTART.md) 启动前后台及业务后端，统一使用 127.0.0.1 和模板端口。腾讯云博客容器内的 127.0.0.1 指向其自身，不能直接用此地址兑换授权码。公网 HTTP 前端也可能无法调用 crypto.subtle。

### 后续切换公网 HTTPS

将 AUTH_ISSUER 改为独立 HTTPS 域名（无尾部斜杠），AUTH_SECURE_COOKIE 改为 true，两个回调改为实际 HTTPS 地址。执行 `docker network connect aurora-auth-net nginx`（仅首次），再重新部署。

现有 nginx 容器挂载 /usr/local/nginx/nginx.conf，仅映射 80 和 90。先为认证域名配置证书和 HTTPS 入口。以下示例假设腾讯云负载均衡终止 TLS，并且此虚拟主机只接受可信入口转发的 HTTPS 请求。限制来源并在入口关闭带查询参数的访问日志。若由 Nginx 终止 TLS，需另外映射 443 和挂载证书，改用对应的 TLS server。备份现有文件，在 http 内添加独立 server，保留博客配置。

```nginx
server {
    listen 80;
    server_name auth.example.com;
    access_log off;
    location / {
        resolver 127.0.0.11 valid=5s ipv6=off;
        set $auth_backend aurora-auth:19000;
        proxy_pass http://$auth_backend;
        proxy_set_header Host auth.example.com;
        proxy_set_header Forwarded "";
        proxy_set_header X-Forwarded-Host auth.example.com;
        proxy_set_header X-Forwarded-Proto https;
        proxy_set_header X-Forwarded-Port 443;
        proxy_set_header X-Forwarded-Prefix "";
        proxy_set_header X-Forwarded-For $remote_addr;
    }
}
```

替换全部示例域名。执行 `docker exec nginx nginx -t && docker exec nginx nginx -s reload`。容器内通过 Docker DNS 访问 Auth，宿主机检查使用 127.0.0.1:19000。

## 4. 启用部署和验收

1. 在 GitHub Settings → Environments → production 限制部署分支为 master，按需要启用审批。核对已有 TENCENT_SSH_KEY 可登录目标主机并执行 Docker 和 rsync。不要在日志输出密钥。
2. 在 Settings → Secrets and variables → Actions → Variables 建立**仓库变量** AUTH_DEPLOY_ENABLED，值为 true。未设置时仅构建。合并到 master 或手动运行 master。上传可重试 3 次。若上传期间 master 有新提交，旧任务跳过激活，请在最新 master 手动补发。
3. 脚本校验文件、依赖网络和文件权限，再替换容器。检查 OIDC issuer 和登录表单，失败自动尝试恢复旧容器。首次失败没有旧容器。Actions Summary 记录发布目录。隧道模式在本机执行下列命令，正式上线后把地址替换为真实 HTTPS 域名。

```bash
curl -fsS http://127.0.0.1:19000/.well-known/openid-configuration
curl -fsS http://127.0.0.1:19000/login | grep 'name="username"'
 # 在服务器执行以下检查
docker ps --filter name=aurora-auth
```

确认 issuer、授权地址、证书和回调，再使用测试账号验证邮箱登录、会话和退出。按 [快速指南](QUICKSTART.md#3-如何启用) 单独配置业务后端和两个前端。业务端启用 SSO 会使旧令牌失效，提前通知用户。

## 5. 回滚与排障

把仓库开关设为 false 并确认没有正在发布的任务。以下命令在服务器执行，将目录替换为上次成功的版本。

```bash
cd /opt/aurora-auth/releases/123456789-1
bash tencent-auth.sh check && bash tencent-auth.sh deploy
```

回滚复用当前 auth.env、JWK 和本地镜像。若同时变更配置，先从受保护的备份恢复对应版本。数据库需独立处理。检查失败时核对网络、签名文件权限、容器内存、SQL 和 Redis 连接。在服务器本地查看日志，分享前脱敏。新容器启动失败会被移除，可在部署期间跟踪 docker logs -f aurora-auth。

定期检查 `docker ps -a --filter name=aurora-auth` 和发布目录占用。保留当前及最近可回退版本，确认旧容器停止且不再需要后再清理对应容器与目录。运行中的 JAR 是挂载文件，不要覆盖。
