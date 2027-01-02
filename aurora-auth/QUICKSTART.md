# Brandon Blog 认证中心快速使用指南

认证中心自带中文网页。Spring Boot 使用 Thymeleaf 渲染页面，启动 `aurora-auth` 即可提供界面，无需为认证中心单独安装 Node.js。博客前台和管理后台仍是两个独立的 Vue 应用。

## 1. 从哪里进入

下表使用本地开发端口。部署后把认证中心地址换成你的 HTTPS 域名。

| 入口 | 功能 |
| --- | --- |
| `http://127.0.0.1:19000/login` | 通过已迁移的邮箱账号登录或注册新用户名。启用第三方平台后显示对应按钮 |
| `http://127.0.0.1:19000/` | 账号管理。未登录时先跳转到登录页 |
| `http://127.0.0.1:19000/signout` | 确认退出统一登录 |
| 博客首页 → 登录 | 登录成功后返回博客首页 |
| 管理后台登录页 → 统一登录 | 复用同一浏览器的认证会话，仍须拥有 admin 角色 |

想登录博客或后台，请点击博客的「登录」或后台的「统一登录」。直接访问认证中心适合管理绑定，不会自动让所有打开的页面进入登录状态。

## 2. 已有博客账号如何绑定

**先用原账号登录，再绑定第三方身份。** 未绑定时直接点 GitHub 或 Gitee 登录，会创建独立的统一账号，进入博客后才创建普通用户资料。即使邮箱相同，也不会自动合并历史评论、资料或权限。

1. 打开认证中心根路径，使用原邮箱账号和密码登录。
2. 在「账号管理」找到目标平台，输入原账号密码，点击「授权绑定」。
3. 在 5 分钟内完成平台授权，返回后确认显示「已绑定」。
4. 退出后，从博客的「统一登录」进入，选择刚绑定的平台，确认仍是原账号。
5. 解除绑定时，在同一页面输入密码并点击「解除绑定」。解绑不会删除账号，也不会自动撤销第三方平台的授权。

仅有第三方身份、没有可验证邮箱密码的用户，暂时无法自助合并账号。退出统一登录会结束当前浏览器的认证会话，并使对应的业务令牌失效。其他浏览器的认证中心会话仍可能有效。

## 3. 如何启用

建议先用邮箱账号跑通单点登录，再接入社交平台。首次启用会使旧业务令牌失效，请提前通知用户重新登录。

1. **准备环境。** 认证中心使用 JDK 17+，原业务后端使用 JDK 8。两个后端使用独立的 MySQL 库和同一个 Redis 逻辑库。按 [迁移指南](MIGRATION.md) 建立账号和业务映射，生成并保存签名密钥。已有数据的库切勿重复导入整库 SQL。
2. **配置两个后端。** 在各自的启动环境设置以下三个变量。地址需要和浏览器访问地址完全一致，注意尾部斜杠。示例仅用于本机。

   ```bash
   export AUTH_ISSUER=http://127.0.0.1:19000
   export BLOG_REDIRECT_URI=http://127.0.0.1:8081/
   export ADMIN_REDIRECT_URI=http://127.0.0.1:8082/login
   ```

3. **启动认证中心。** 配置 `AUTH_DB_URL`、`AUTH_DB_USER`、`AUTH_DB_PASSWORD`、`AUTH_JWK_FILE` 和 Redis 连接参数。在 `aurora-auth/` 运行以下命令。仅在本地 HTTP 联调时关闭 Secure Cookie。

   ```bash
   mvn clean package
   AUTH_SECURE_COOKIE=false java -jar target/aurora-auth-1.0.0.jar
   ```

4. **启动业务后端。** 在 `aurora-springboot` 的启动环境设置 `AURORA_OIDC_ENABLED=true` 并重启。确保前端 `/api/users/sso` 代理到业务后端 `/users/sso`。
5. **启用两个 Vue 入口。** 分别在博客和后台启动或构建前设置 `VUE_APP_SSO_ISSUER=http://127.0.0.1:19000`。开发环境分别使用 8081 和 8082 端口。已发布的前端需要重新构建。[查看完整启动命令](README.md#本地配置)
6. **验证。** 在同一浏览器用管理员账号从博客登录，再到后台点「统一登录」，应无需重复输入密码。用普通账号在无痕窗口重复测试，后台应拒绝访问。

## 4. 如何开启社交登录

仅在认证中心服务端设置 `SPRING_PROFILES_ACTIVE` 为 `github`、`gitee` 或 `github,gitee`，配置相应密钥后重启。把下表的示例域名替换为认证中心实际域名。

| 平台 | 服务端环境变量 | 在平台登记的回调地址 |
| --- | --- | --- |
| [GitHub](https://github.com/settings/developers) | `GITHUB_CLIENT_ID`、`GITHUB_CLIENT_SECRET` | `https://auth.example.com/login/oauth2/code/github` |
| [Gitee](https://gitee.com/oauth/applications) | `GITEE_CLIENT_ID`、`GITEE_CLIENT_SECRET` | `https://auth.example.com/login/oauth2/code/gitee` |

第三方平台回调到认证中心，再由中心回到博客或后台。密钥不能放在 Vue 环境变量或 Git 仓库中。当前没有可视化的平台配置后台。

## 5. 常见问题

| 现象 | 先检查 |
| --- | --- |
| 博客或后台没有「统一登录」 | 检查对应 Vue 项目的编译变量，重启开发服务或重新构建 |
| 统一登录页只有密码输入框 | 检查认证中心启用的 Spring Profile 和平台凭据 |
| 授权后无法返回应用 | 检查协议、域名、端口和路径。后台部署在子目录时，回调通常为 `/admin/login` |
| 本地登录后反复回到登录页 | 全程使用同一个主机名，勿混用 localhost 和 127.0.0.1。检查本地 HTTP 的 Cookie 配置 |

页面源码位于 [登录模板](src/main/resources/templates/login.html)、[账号与退出模板](src/main/resources/templates/account.html) 和 [公共样式](src/main/resources/static/auth.css)。生产部署、回退和测试细节见 [完整文档](README.md)。

## 邮箱注册和找回密码

在认证中心登录页选择「邮箱注册」或「忘记密码」，输入邮箱并获取验证码。验证码 5 分钟有效，提交一次后失效，注册和重置使用不同的验证码。新密码至少 12 个字符，最多 72 个 UTF-8 字节。修改或重置密码后需要重新登录。仅使用用户名或第三方登录的账号不能通过邮箱找回。

在 Auth 服务端设置 `SPRING_MAIL_HOST`、`SPRING_MAIL_PORT`、`SPRING_MAIL_USERNAME`、`SPRING_MAIL_PASSWORD`、`AUTH_MAIL_FROM`，按服务商要求开启 SMTP TLS。启用前请核实所有迁移账号的登录邮箱归属，尤其是管理员及演示账号。未配置 SMTP 时可继续使用用户名注册和已有账号登录。Redis 需支持 GETDEL（6.2+）和 Spring Session 的索引会话，升级时建议重新登录。
