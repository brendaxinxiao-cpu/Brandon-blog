# Aurora 统一认证中心

[快速使用指南](QUICKSTART.md) · 页面入口、账号绑定、启用步骤与常见问题

独立运行的 Spring Boot 3.5 服务，使用 JDK 17+、Spring Authorization Server、Spring Session Redis 和 MySQL 8。旧业务后端保持 JDK 8。默认关闭业务端接入，原有登录不受影响。认证中心使用独立的 [GitHub Actions 和腾讯云发布流程](DEPLOY.md)。

## 登录流程

1. 博客和管理后台分别注册为 `blog`、`admin` 两个公开客户端。用户点击「统一登录」，浏览器按标签页生成随机 state 和 PKCE 验证值，发起带 S256 挑战的 OIDC 授权码请求。
2. 认证中心用现有邮箱账号（`login_type=1`）和 BCrypt 密码登录，或经 GitHub / Gitee 授权。中心会话存于 Redis，浏览器只持有 HttpOnly 会话 Cookie。已有会话可跳过再次输入密码。
3. 前端校验 state，移除地址栏授权参数，向 `POST /api/users/sso` 提交授权码和验证值。业务后端使用固定回调地址在中心兑换令牌，携带访问令牌从中心的 `/userinfo` 获取 `sub`（中心 `auth_account.id`，通过博客 `t_oidc_identity` 映射）。第三方令牌和中心访问令牌不会返回前端。
4. 业务端查库检查禁用状态，后台还要有 `admin` 角色。认证通过后签发原系统的业务 JWT。每个受保护的接口仍需独立执行原有权限检查。
5. 从统一登录的应用退出时，先调用原有退出接口，再跳转到中心的 `/signout` 确认页。确认退出会销毁当前中心会话并使该统一账号的业务令牌失效。其他页面不会自动清空本地界面，其他浏览器的中心会话不受影响。

## 部署准备

先在独立测试库验证，切勿用仓库的整库初始化 SQL 覆盖已有数据库。两个后端各自拥有数据库，统一退出使用同一个 Redis 逻辑库。旧环境按 [独立账号迁移指南](MIGRATION.md) 执行，跳过下方新建步骤。中心的会话使用单独的键名前缀。生产环境限制数据库、Redis 和密钥文件的访问权限。

在本目录使用 JDK 17 或 21 和 Maven 3.9 构建。首次安装时从实际使用的 Spring Authorization Server 依赖中提取官方表结构。以下命令假设已有空库 aurora_auth 和博客库 aurora，并通过本机 MySQL 客户端配置认证。

```bash
mvn clean package
workdir=$(mktemp -d)
unzip -p target/aurora-auth-1.0.0.jar 'BOOT-INF/lib/spring-security-oauth2-authorization-server-*.jar' > "$workdir/server.jar"
unzip -p "$workdir/server.jar" '*oauth2-authorization-schema.sql' > "$workdir/authorization.sql"
mysql aurora_auth < "$workdir/authorization.sql"
mysql aurora_auth < tools/schema.sql
mysql aurora < tools/blog-schema.sql
```

仅在不存在相应表时执行一次。如有历史用户，先按迁移指南导入账号再开放服务。上线前应安排过期授权数据清理，并限制对授权记录的读取。

安装 Python 的 `cryptography` 后，在仓库之外生成持久化签名密钥。脚本只会创建新文件。多实例应安全共享同一个密钥，重启时不要重新生成。

```bash
mkdir -p "$HOME/.aurora"
python3 tools/generate-key.py "$HOME/.aurora/signing.jwk"
export AUTH_JWK_FILE="$HOME/.aurora/signing.jwk"
```

## 本地配置

下列示例使用回环地址和 HTTP，仅供本机联调。先为两个后端设置相同的三个变量，确保协议、主机名、端口、路径和尾部斜杠完全一致。

```bash
export AUTH_ISSUER=http://127.0.0.1:19000
export BLOG_REDIRECT_URI=http://127.0.0.1:8081/
export ADMIN_REDIRECT_URI=http://127.0.0.1:8082/login
```

| 进程 | 环境变量 | 用途 |
| --- | --- | --- |
| 认证中心 | AUTH_DB_URL、AUTH_DB_USER、AUTH_DB_PASSWORD | MySQL JDBC 地址、用户名、密码 |
| 认证中心 | SPRING_DATA_REDIS_HOST、SPRING_DATA_REDIS_PORT、SPRING_DATA_REDIS_DATABASE、SPRING_DATA_REDIS_PASSWORD | 默认使用本机 6379、库 0。按实际配置连接 |
| 认证中心 | AUTH_JWK_FILE | 私有 RSA JWK 绝对路径 |
| 认证中心 | AUTH_SECURE_COOKIE | 默认 true，仅本地 HTTP 联调时设为 false |
| 原业务后端 | AURORA_OIDC_ENABLED=true | 开启兑换接口并关闭本地密码、注册和 QQ 登录。旧配置文件中的 sso.enabled 不控制新接口 |
| 两个 Vue 项目 | VUE_APP_SSO_ISSUER | 编译时设置为 AUTH_ISSUER 的值。留空使用旧登录方式 |
| 两个 Vue 项目 | VUE_APP_API_PROXY_TARGET | 开发时指定原业务后端，默认 http://localhost:8080 |

分别在独立终端启动，各终端需继承对应环境变量。业务后端按原项目方式启动，确保 `/api/users/sso` 代理到业务后端的 `/users/sso`。

```bash
# aurora-auth/，JDK 17+
AUTH_SECURE_COOKIE=false java -jar target/aurora-auth-1.0.0.jar

# aurora-vue/aurora-blog/，Node 16
VUE_APP_SSO_ISSUER=http://127.0.0.1:19000 npm run serve -- --host 127.0.0.1 --port 8081

# aurora-vue/aurora-admin/，Node 16
VUE_APP_SSO_ISSUER=http://127.0.0.1:19000 npm run serve -- --host 127.0.0.1 --port 8082
```

生产环境为认证中心使用独立 HTTPS 域名，AUTH_ISSUER 不带尾部斜杠。后台部署在子目录时回调应为 `https://example.com/admin/login`，设置 `AURORA_ADMIN_AT_ROOT=1` 时用后台域名的 `/login`。配置 SPA 回退和反向代理，保留必要的 Host 和协议，仅信任受控代理设置的转发头。禁止记录授权码、验证值、密码和令牌。前端构建需要保留两个项目上一级的 `aurora-vue/sso.js`。

## 社交登录

按需设置认证中心的 `SPRING_PROFILES_ACTIVE` 为 `github`、`gitee` 或 `github,gitee`。未启用时不展示对应按钮。将下列示例域名替换为认证中心的域名。

| 平台 | 中心服务环境变量 | 在平台注册的回调地址 |
| --- | --- | --- |
| [GitHub OAuth Apps](https://github.com/settings/developers) | GITHUB_CLIENT_ID、GITHUB_CLIENT_SECRET | https://auth.example.com/login/oauth2/code/github |
| [Gitee 第三方应用](https://gitee.com/oauth/applications) | GITEE_CLIENT_ID、GITEE_CLIENT_SECRET | https://auth.example.com/login/oauth2/code/gitee |

应用密钥仅在中心服务端注入，不使用 VUE_APP_ 前缀。社交平台回调到认证中心，中心再回调博客或后台。首次登录只在认证库创建账号和绑定。首次进入博客时由博客创建普通用户资料，要求 `t_role` 中恰好存在一个已启用且名为 `user` 的角色。GitHub 登录类型为 4，Gitee 为 5，保留 3 给已有微博标识。重复登录通过平台名和平台用户 ID 查找映射。不会根据同名或相同邮箱合并旧账号。

## 给已有账号绑定 GitHub 或 Gitee

1. 先在认证中心根路径 `/` 使用已有邮箱账号和密码登录。已登录用户可直接进入「账号管理」。请在首次使用第三方登录前完成绑定，否则会创建独立账号。
2. 在目标平台下输入当前账号密码并点击「授权绑定」。在五分钟内完成平台授权。绑定意图保存在服务端，回调需要匹配原会话、OAuth state 和原账号。每次只进行一个授权流程。
3. 返回账号管理页检查「已绑定」。此后使用该第三方身份会得到原来的本地账号 ID，业务端继续查库校验角色。管理员绑定前应确保第三方账号已启用多因素认证。
4. 解除绑定时再次输入密码。未绑定的身份之后再次直接登录会新建独立用户。解绑不会撤销其他浏览器的现有会话，也不会删除第三方平台保存的授权。需要时请另行退出并在平台撤销授权。

仅支持有可验证密码的本地邮箱账号自助管理。一个账号在每个平台最多绑定一个身份，同一第三方身份也不能转移到其他账号。没有密码的第三方独立账号不提供自助合并。

## 扩展与测试

### 平台策略与资料适配器

`SocialStrategyRegistry` 根据 Spring Security 提供的客户端注册名选择策略。策略提供平台标识、显示名称和登录类型，并把 `OAuth2User` 交给对应的 `SocialProfileAdapter`。账号服务只接收统一的 `SocialUserInfo`，不解析平台字段。

| 适配器 | 身份标识 | 昵称来源 |
| --- | --- | --- |
| `GitHubProfileAdapter` | GitHub 的数字 id | login |
| `GiteeProfileAdapter` | Gitee 的数字 id | 优先 name，空白时使用 login |

两个适配器共用 `NumericIdProfileAdapter` 校验正整数 ID，清理可选字段。身份由平台和不可变 ID 共同确定。第三方头像和邮箱不会自动覆盖本地资料。

新增 OAuth 平台时，在 `social/adapter/` 实现 `SocialProfileAdapter`。在 `social/` 实现 `SocialLoginStrategy` 并标注 `@Component`，通过 `adapter()` 返回适配器。注册表在启动时拒绝重复标识和类型。配置对应 Spring OAuth 客户端后，登录页会自动展示入口，后台用户列表仍需同步新增类型标签。

### 登录成功事件与观察者

`LoginEvents` 接收 Spring Security 的交互式认证成功事件，发布不可变的 `LoginSucceeded`。事件只携带本地账号 ID、登录平台、时间和来源 IP。两位观察者使用 Spring 的 `@EventListener` 同步订阅，无顺序依赖。

- `LoginAuditObserver` 记录账号 ID 和平台，日志不包含密码、令牌、IP 或第三方原始资料。
- `LastLoginObserver` 更新数据库中的最后登录时间和 IP。捕获数据访问异常后记录告警，避免更新失败中断本次登录。代理环境下 IP 依赖可信转发配置。

增加登录统计等功能时，新建 `@Component`，用 `@EventListener` 标注接收 `LoginSucceeded` 的方法即可。同步监听器应避免耗时网络调用，并自行处理可恢复的故障。

### 配置与验证

- `AuthProperties` 集中读取原有环境变量。签发者为纯域名来源，不带尾斜杠或路径。回调地址必须不同，除本机回环地址外必须使用 HTTPS。测试环境与生产环境请分别配置。
- 在本目录运行 `mvn test` 可用 H2 测试策略、账号事务和绑定回调，无需真实平台密钥。在仓库根目录可用 JDK 21 运行 `mvn clean package` 聚合构建两个 Java 模块。原腾讯云脚本仍独立使用 JDK 8 构建业务后端。

## 验证和回退

1. 访问中心 `/.well-known/openid-configuration`，确认 issuer 正确。使用普通账号从博客统一登录，再打开后台登录页点「统一登录」，预期不再输入密码且提示无权限。用管理员在新的浏览器会话重复操作，应进入后台。
2. 在隔离测试环境安装 Python 包 playwright。设置上述三个公共变量、`TEST_API`（业务后端直连地址，如 http://127.0.0.1:8080）、`TEST_USER` 和 `TEST_PASSWORD`。运行 `python3 tools/check-sso.py` 测普通用户；换成管理员测试账号后运行 `TEST_ADMIN=1 python3 tools/check-sso.py`。脚本会签发和撤销测试用户会话，不应使用真实用户。
3. 真实平台联调需检查同一账号二次登录不新增用户、取消授权可返回登录页、禁用用户无法兑换令牌、跨平台相同邮箱不串号。
4. 按 [切换与回退](MIGRATION.md#切换与回退) 处理，先核对新旧库的账号差异。

本版沿用旧业务 JWT 和按账号共享的缓存。开启 AURORA_OIDC_ENABLED 后，所有新业务 JWT 均带有会话标识和 7 天绝对有效期，原先没有会话标识的 JWT 会失效，存量用户需重新登录。业务端或中心退出时删除该标识，同账号两个客户端的业务令牌都会失效。关闭开关回退可能重新接受未过期的旧格式 JWT，切换时应同步轮换旧业务签名密钥。正式上线前应完成登录限流和密钥轮换方案。当前不承诺跨设备全局退出。
