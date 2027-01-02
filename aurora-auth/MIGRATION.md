# 将博客账号迁移到独立认证中心

## 数据归属

| 库 | 保存内容 |
| --- | --- |
| aurora_auth | auth_account 登录名、BCrypt 哈希、全局禁用状态和登录记录，t_user_social 第三方绑定，oauth2_authorization 授权记录 |
| aurora | 用户资料、文章、评论、角色、本地禁用状态、t_oidc_identity 身份映射 |

运行时没有跨库查询、跨库外键或数据库视图。博客保留 t_user_auth 兼容管理查询。新用户的本地记录只含随机标识和不可登录的占位密码。Auth 不读写博客角色。博客仅信任配置的认证中心返回的 subject，用 (issuer, subject_id) 匹配本地 ID。未知用户从前台首次授权才会创建普通用户资料。后台不自动建档。迁移后两个系统独立管理禁用状态。

统一退出仍要求同一 Redis 逻辑库。Auth 清除按统一账号 ID 保存的会话标识，博客另存本地会话标识。任一标识失效都会拒绝旧业务令牌。其他设备上的 Auth 登录会话不会自动注销。

## 上线前

1. 先在隔离的 MySQL 8+ 副本演练，核对账号数、角色、禁用状态及文章和评论归属。确认两个应用实际连接的库不同。Auth 运行账号只需访问 aurora_auth，博客运行账号只需访问 aurora。跨库权限只用于这次迁移。
2. 确定长期使用的 AUTH_ISSUER。回环 HTTP 适合测试库。正式切换时须让浏览器和业务后端都能访问同一地址。更换 issuer 必须在确认是同一个认证中心后停写并迁移映射，否则新地址会被视为其他身份来源。
3. 暂停注册、改密、绑定、账号管理和其他写入，停止相关后台写任务。用受限操作账户对 aurora 和 aurora_auth 做同一时间点完整备份，包含视图和表结构。在隔离实例验证能恢复。备份含敏感数据，限制访问，禁止进入仓库和 Actions 制品。
4. 用 MySQL 客户端在 aurora 库执行下列只读检查。邮箱账号以外的登录方式、缺失资料或异常密码格式都需要先人工核对归属。禁止按同名或同邮箱自动绑定。

```sql
SELECT login_type, COUNT(*) FROM t_user_auth GROUP BY login_type;
SELECT COUNT(*) AS invalid FROM t_user_auth a
LEFT JOIN t_user_info i ON a.user_info_id=i.id
WHERE i.id IS NULL OR a.login_type<>1 OR a.password NOT LIKE '$2%' OR a.id<=0;
SELECT COUNT(*) AS active_user_roles FROM t_role WHERE role_name='user' AND is_disable=0;
```

invalid 应为 0，active_user_roles 应为 1。不要把密码哈希粘贴到日志中。

## 建表与迁移

以下文件在 tools 目录。先选择一种 Auth 初始化方式，禁止两种都执行。SQL 使用批处理模式，遇错立即停止，不使用 --force。DDL 会隐式提交，发生错误先检查实际表结构，勿盲目重跑。

- 腾讯云旧视图库使用 [upgrade-views.sql](tools/upgrade-views.sql)。只适用于前一版创建的四个视图、空授权表和空社交表，执行前核对 SHOW CREATE TABLE 和外键名称。脚本新建 auth_account，将绑定外键改为库内引用，删除四个 Auth 视图。不会删除博客表。
- 全新环境使用 [tencent-auth-db.sh](tools/tencent-auth-db.sh) 和同目录的 schema.sql，参数为已验证的 Auth JAR。非 Docker 安装见 [README](README.md#部署准备)。

在博客库运行 [blog-schema.sql](tools/blog-schema.sql) 新建 t_oidc_identity。需要导入旧账号时，在同一个 MySQL 批处理会话先 USE aurora 并设置 @issuer 为实际 AUTH_ISSUER，再运行 [migrate-blog.sql](tools/migrate-blog.sql)。该脚本要求两个目标表为空，一次性复制原账号和 BCrypt 哈希并写入身份映射。原资料 ID、角色和内容保持不动。运行时不再同步密码。新系统尚未开放注册前完成核验。

```sql
SELECT COUNT(*) FROM aurora.t_user_auth;
SELECT COUNT(*) FROM aurora_auth.auth_account;
SELECT COUNT(*) FROM aurora.t_oidc_identity;
SELECT COUNT(*) AS verified FROM aurora.t_oidc_identity m
JOIN aurora.t_user_auth b ON b.id=m.local_id
JOIN aurora_auth.auth_account a ON a.id=m.subject_id
WHERE BINARY a.password=BINARY b.password AND BINARY a.username=BINARY b.username;
SHOW FULL TABLES FROM aurora_auth;
```

四个数量应一致，Auth 应有三张实体表、零视图。先发布 Auth，再同步切换博客前后端。旧密码哈希仅用于切换期间回退，验收并结束回退窗口后应单独审批清除，不要继续保留两个有效密码入口。

## 切换与回退

- 腾讯云博客发布脚本可读取宿主机 /etc/aurora/oidc.env（权限 600）。填入 AURORA_OIDC_ENABLED=true，以及与 Auth 完全一致的 AUTH_ISSUER、BLOG_REDIRECT_URI、ADMIN_REDIRECT_URI。GitHub 仓库变量 VUE_APP_SSO_ISSUER 也要设成同一 issuer，重新构建博客和后台。未设置时保留原登录方式。
- 启用后博客旧密码登录、QQ 登录、注册、发码和改密入口关闭。新用户在 Auth 注册用户名，已有邮箱账号仍可登录。改密需要原密码。邮箱账号可在 Auth 完成验证注册和找回密码。启用前请核实迁移账号的邮箱归属并按[快速指南](QUICKSTART.md#邮箱注册和找回密码)配置 SMTP。
- 用隔离测试账号验证原管理员、普通用户、禁用用户、首次第三方授权、重复登录、改密和退出。确认新账号不能进入后台，原文章评论归属不变，再恢复写入。
- 在开放写入前回退，可恢复上一个应用版本及配置，关闭开关并重建前端，轮换业务 JWT 密钥。必要时使用已验证备份恢复本次变更的库。开放写入后先停写并核对新增账号、密码变更和内容增量，不能直接用旧库覆盖。不要重新启用已经失效的旧密码。
