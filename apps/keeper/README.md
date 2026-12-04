# 忘密本

一个纯本地离线的 Android 密码本：无网络权限，不注册、不上传，所有条目用 AES-256-GCM 加密后保存在本机。

- 安装包 41 KB，零第三方依赖
- 深色竖屏界面，主密码 / 手势 / 密保三种解锁方式
- 空闲 5 分钟自动锁定，切到后台立即锁定
- 禁止截屏与录屏，最近任务列表不显示内容
- 不写入系统备份，不产生云端副本

> ⚠️ 本项目为个人练习作品，**未经专业安全审计**。学习、备份不重要的账号可以，请不要把网银、加密钱包等关键凭据的唯一副本放在这里。

## 功能

- 新增 / 编辑 / 删除条目（名称、账号、密码），长按删除
- 密码默认打码，点眼睛临时显示；一键复制到剪贴板
- 首次使用设置主密码（至少 6 位）
- 可选手势解锁；可选密保问题找回
- 密码错误次数阶梯式延时，连续失败后锁定等待

## 基础架构

整体分两层，职责清晰。

### 1. 原生壳（Java，单 Activity）

- 用 `WebView` 承载界面。页面从虚拟域名 `https://app.local` 加载，请求由 `shouldInterceptRequest` 映射到 `assets`，使页面处于 secure context，浏览器内置的 Web Crypto 才可用
- `FLAG_SECURE` 禁止截屏录屏，最近任务里不显示内容
- 监听键盘高度并回传页面，避免输入框被遮挡
- 返回键先交给页面处理（关弹层 / 关手势盘），页面不消费再退出
- `onPause` 触发自动锁定
- 唯一的 JS 桥只暴露一个 `copy()`，用于写剪贴板

### 2. 页面层（单个 HTML 文件，约 1150 行）

界面、加密、存储全部集中在一个文件里，没有框架、没有 CDN、没有第三方库。

## 加密与数据

密钥派生链路：

```
主密码 --PBKDF2-SHA256（150,000 次，16 字节随机盐）--> AES-GCM-256 密钥
                                                        |
                                        加密整个条目数组（每次保存换新 IV）
```

本地只存四项：

| 存储键 | 内容 |
| --- | --- |
| `wangmiben_vault_v1` | 保险库密文（含盐、IV、密文） |
| `wangmiben_guard_v1` | 失败计数与锁定截止时间 |
| `wangmiben_gesture_v1` | 手势图案派生密钥加密后的主密码 |
| `wangmiben_recovery_v1` | 密保答案派生密钥加密后的主密码 |

手势和密保都不直接保存主密码，而是用另一把由图案 / 答案派生出的密钥把主密码加密存下；新增或更换解锁方式不影响保险库本身。密保预设题只存编号，自定义题才存文字。

## 可靠性设计

- 保存串行化，避免并发写互相覆盖
- 新增 / 编辑 / 删除保存失败即回滚内存并提示，界面不显示未落盘的数据
- 固定竖屏，转屏不丢状态
- `allowBackup=false`，不写入系统备份

## 目录结构

```
AndroidManifest.xml      清单，单 Activity，竖屏，禁止备份
build.sh                 构建脚本：aapt2 → javac → d8 → 塞 dex → zipalign → apksigner
src/.../MainActivity.java WebView 壳
assets/index.html        全部界面与逻辑
res/                     图标与主题样式
dist/keeper-1.34.apk     已构建好的安装包
```

## 构建

依赖：JDK 8+、Android SDK（`build-tools` 里的 `aapt2` / `zipalign` / `apksigner`、`platforms` 里的 `android.jar`）、`d8`。

`build.sh` 默认读 `/usr/lib/android-sdk`，路径写在脚本顶部的 `SDK=` 一行，改一行即可。

```bash
bash build.sh
# 输出 build/keeper.apk
```

`d8` 优先取 PATH 里的命令；没有的话会回退到 `lib/d8.jar`。这个 jar 不提交进仓库，可自行获取：

```bash
# 任选其一
# 1) 装完整 Android SDK，把 build-tools 加进 PATH
# 2) 从 Maven 下载 r8（group: com.android.tools, artifact: r8），重命名为 lib/d8.jar
curl -L -o lib/d8.jar <r8-jar-下载地址>
```

### 签名

首次构建会自动生成 `debug.keystore`（已 gitignore）。**如果要把新版本覆盖安装到旧版本上，必须沿用同一份 keystore**，否则系统会拒绝覆盖（签名不一致）。发布自己的版本时建议换成 release keystore，并妥善保管。

## 已知限制

- 依赖 `localStorage`，清除应用数据 = 数据全部丢失，没有导出 / 导入
- 手势解锁的图案空间很小，只是便捷入口，安全强度取决于主密码
- 密保问题答案是找回主密码的唯一途径，遗忘即无法恢复
- 只测试过 Android 8–14 真机

## 许可

MIT，见 [LICENSE](LICENSE)。
