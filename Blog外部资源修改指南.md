# Blog 前台外部资源修改指南

适用于 Brandon-blog 的博客前台。以下是操作说明，尚未修改应用或线上配置。除特别说明外，文件路径和命令均以 `aurora-vue/aurora-blog/` 为起点。

## 先判断需要改什么

云环境加载首页时有 5 个外部请求失败。另有 1 个备用头像请求在作者头像配置缺失时失败。云代理拒绝了这些连接，线上是否也失败，需要在实际站点复查。

| 资源 | 云环境观察 | 修改位置 |
| --- | --- | --- |
| 网站 Logo、作者头像 | `static.linhaojun.top` 的两张图片连接失败 | 第 1 节，后台配置或本地图片 |
| 侧栏备用头像 | `43.139.138.244:9000` 返回 403 | 第 2 节，侧栏组件 |
| 数学公式样式和脚本 | `cdnjs.cloudflare.com` 的两个 KaTeX 文件连接失败 | 第 3 节，HTML 和 Markdown 渲染器 |
| QQ 登录脚本 | `http://connect.qq.com/qc_jssdk.js` 返回 403 | 第 4 节，按是否保留 QQ 登录选择 |

建议先在浏览器按 F12 打开「网络 / Network」，勾选「禁用缓存」，刷新首页并记录失败网址。修改前保存原图片地址，方便恢复。

## 1. 替换网站 Logo 和作者头像

### 方案 A · 已配置自己的图片存储

1. 登录管理后台，进入「网站管理 → 网站信息」。
2. 分别点击「作者头像」和「网站logo」，上传自己的图片。
3. 确认两张预览图正确，点击「修改」，等到成功提示。
4. 用无痕窗口打开博客首页。检查页头 Logo、侧栏头像和手机菜单头像，确认图片网址来自自己的存储且无需登录即可打开。

上传请求为 `POST /api/admin/config/images`，保存请求为 `PUT /api/admin/website/config`。如果上传失败，先检查后端配置的 MinIO 或 OSS。图片上传成功后仍需保存表单。只通过后台更新图片时无需重新构建前台。

### 方案 B · 没有图片存储，随前台一起发布

在 `public/images/` 放入 `logo.png` 和 `avatar.jpg`。如果目录不存在，先创建它。示例假设博客部署在网站根路径。

在 `src/App.vue` 搜索下面这行（约第 101 行）：

```ts
appStore.websiteConfig = data.data.websiteConfigDTO
```

替换为：

```ts
appStore.websiteConfig = {
  ...data.data.websiteConfigDTO,
  logo: '/images/logo.png',
  authorAvatar: '/images/avatar.jpg'
}
```

这样页头、侧栏和手机菜单共用本地图片。**这会覆盖后台返回的两个图片地址**。以后想恢复后台管理，改回原赋值语句并重新构建。若网站部署在子目录，请按实际公共路径调整图片地址。

## 2. 替换侧栏备用头像

无论第 1 节采用哪种方案，都建议处理这一处。准备 `public/images/avatar.jpg`，可以复用方案 B 的文件。

打开 `src/components/Sidebar/src/Profile.vue`，在 `setup()` 的返回对象中找到约第 66 行，按下面的差异修改。行首的减号表示删除，加号表示新增，复制代码时去掉标记。

```diff
- default: 'http://43.139.138.244:9000/blog/blog/config/IMG_0931.jpeg',
+ default: '/images/avatar.jpg',
```

当前模板通过 `v-if="websiteConfig.authorAvatar"` 判断是否有头像地址。只有地址为空时才会使用备用图。已有地址返回 403 或 404 时，仍需按第 1 节修正地址。

## 3. 让 KaTeX 随前台打包

当前项目同时注册了两个公式插件。其中 `markdown-it-katex-external` 依赖浏览器全局变量 `window.katex`，另一个插件可以直接在本地渲染。请一起完成以下修改，避免只删 CDN 后公式失效。

1. 进入前台目录，使用项目对应的 Node.js 16 和 npm 8。从仓库根目录执行：

   ```bash
   cd aurora-vue/aurora-blog
   npm uninstall markdown-it-katex-external
   npm install --save-exact katex@0.12.0
   ```

   这里沿用当前锁文件中本地插件使用的 KaTeX 版本，便于保持样式和渲染结果一致。该版本较旧，后续升级应同时验证插件兼容性。保留 `package.json` 和 `package-lock.json` 的对应改动。

2. 在 `src/main.ts` 顶部的导入区添加：

   ```ts
   import 'katex/dist/katex.min.css'
   ```

3. 在 `src/utils/markdown.ts` 删除 `.use(require('markdown-it-katex-external'))`，保留已有的 `.use(require('@iktakahiro/markdown-it-katex'))`，无需重复添加。

4. 从 `public/index.html` 删除以下两个标签。它们之间的 QQ 脚本按第 4 节处理。

   ```html
   <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/KaTeX/0.8.3/katex.min.css" />
   <script src="https://cdnjs.cloudflare.com/ajax/libs/KaTeX/0.8.3/katex.min.js"></script>
   ```

5. 在测试文章中检查行内和独立公式。确认上下标、分数正常，网络面板里本地字体文件没有 404。

   ```markdown
   行内公式 $x^2+y^2=z^2$

   $$
   \frac{a}{b}
   $$
   ```

## 4. 处理 QQ 登录（两种方案选一种）

### 不使用 QQ 登录

先确认需要登录的用户有其他可用的登录方式，特别是只绑定过 QQ 的账号。

1. 在 `public/index.html` 删除从 `<script` 开始、包含 `src="http://connect.qq.com/qc_jssdk.js"` 的完整标签，包括其中的应用 ID 和回调地址。
2. 在 `src/components/Header/src/Controls.vue` 删除包住「QQ登录」按钮的整个 `<el-form-item>`（约第 52–54 行）。保留上方普通登录按钮。
3. 同一文件里删除 `const qqLogin = () => { ... }` 整个函数，止于 `const updatePassword` 之前。再删除返回对象中的 `qqLogin,` 、仅供该函数使用的 `const route = useRoute()`、对应的 `useRoute` 导入项和不再使用的 `import config from '@/config/config'`。
4. 在 `src/router/index.ts` 将路径为 `/oauth/login/qq` 的整个路由对象替换为以下对象，保留相邻路由间的逗号。这样旧链接会回到首页，避免 `src/components/OauthLogin.vue` 调用未加载的 `QC.Login`。

   ```ts
   { path: '/oauth/login/qq', redirect: '/' }
   ```

5. 检查普通登录弹窗和旧回调链接，确认控制台没有 `QC is not defined`。以上操作仅关闭前台入口，后端 QQ 接口仍保留。

### 需要保留 QQ 登录

保留按钮和回调组件。向 QQ 互联申请自己的应用，核对以下设置：

- `src/config/config.ts` 中的 `QQ_APP_ID` 和 `QQ_REDIRECT_URI`。
- `public/index.html` 中的 `data-appid` 和 `data-redirecturi`。
- QQ 互联控制台登记的回调地址，以及后端环境中的 `qq.app-id`。

当前 HTML 和前端配置使用了不同的回调地址。统一为自己的 HTTPS 回调地址，例如 `https://blog.example.com/oauth/login/qq`，将示例域名替换为真实域名。应用密钥不要写进前端。

按 QQ 互联当前文档确认 SDK 的 HTTPS 地址。若希望首页不请求 SDK，可以按需加载，但移动端点击登录和回调页都要等 SDK 加载完成再调用 `QC.Login`。保留 QQ 登录时，第三方服务仍需可访问。

## 5. 构建与验收

如修改过代码，在 `aurora-vue/aurora-blog/` 执行：

```bash
npm run build
npm run serve -- --port 8081
```

联调时先启动后端。开发代理默认指向 `http://localhost:8080`。如后端端口不同，用实际地址设置 `VUE_APP_API_PROXY_TARGET`。本地验证通过后，再按项目原有部署流程发布。

- [ ] 打开博客首页，禁用缓存并刷新，检查桌面和手机布局的 Logo 与头像。
- [ ] 在网络面板逐个搜索 `static.linhaojun.top`、`43.139.138.244` 和 `cdnjs.cloudflare.com`，确认上述旧图片和 KaTeX 请求已经消失。
- [ ] 若已关闭 QQ 登录，确认没有 `qc_jssdk.js` 请求。若保留，分别测试桌面和手机登录及回调。
- [ ] 打开含公式的文章，确认公式渲染和字体加载正常。
- [ ] 查看控制台和站内 `/api/` 请求。此前空文章库还出现过读取空对象 `articleContent` 的错误，应单独排查，不能用它判断外部资源是否修复。

本清单覆盖首页实测失败的资源。其他页面使用的游客头像、用户头像、二维码及历史文章插图需要按各自页面另行检查。
