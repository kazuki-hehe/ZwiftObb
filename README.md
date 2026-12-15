<p align="center">
  <img src="docs/icon.png" width="180" alt="ZwiftObb">
</p>

<h1 align="center">ZwiftObb</h1>

---

<p align="center"><b>把 Zwift 离线 OBB 的修补流程，装进手机里</b></p>

<p align="center">一键注入 zoffline 证书 · 不需要电脑 · 不需要 root</p>

<p align="center">
  <img src="https://img.shields.io/badge/RELEASE-V3.8-2E9BE8?style=flat-square&labelColor=555555" alt="release">
  <img src="https://img.shields.io/badge/ANDROID-9.0%2B-3DDC84?style=flat-square&labelColor=555555" alt="android">
  <img src="https://img.shields.io/badge/APK-9.9%20MB-2E9BE8?style=flat-square&labelColor=555555" alt="apk">
  <img src="https://img.shields.io/badge/LICENSE-GPL--3.0-9BADB9?style=flat-square&labelColor=555555" alt="license">
</p>

<p align="center">
  <a href="https://github.com/kazuki-hehe/ZwiftObb/releases/latest">下载 APK</a> ·
  <a href="#使用步骤">使用步骤</a> ·
  <a href="#华为--荣耀harmonyos">华为说明</a> ·
  <a href="#常见问题">常见问题</a> ·
  <a href="CHANGELOG.md">版本记录</a> ·
  <a href="#编译">编译</a>
</p>

---

## 界面

<p align="center">
  <img src="docs/preview.png" width="330" alt="主界面（设计渲染图）">
</p>

> 上图是按 412×915dp 渲染的界面设计图，非真机截图。

## 这是什么

给单机 / 离线环境用的 Zwift OBB 修补器：把 Zwift 的 `.obb` 解包，在其中的 `dataES/cacert.pem` 里追加 zoffline 的自签证书，再按**原文件大小**重新打包并覆盖回去，让 Zwift 信任本地 zoffline 服务器。

> 本项目基于 [fatsbrown/ZofflineObbAndroid](https://github.com/fatsbrown/ZofflineObbAndroid) 二次开发：重做了界面、完整汉化，并针对华为 / 荣耀（HarmonyOS）机型的 OBB 读取限制调整了工作流程。

---

## 特性

- **一键修补**：定位 OBB → 解压 → 注入证书 → 重新打包 → 等大小填充 → 校验 → 回写
- **失败不改原文件**：修补前后都校验 `cacert.pem`，任何一步出错都不会动原始 OBB
- **多存储卷查找**：内置存储、`/sdcard`、SD 卡、多用户 / 应用分身路径都会扫描，多个 OBB 时自动取体积最大的
- **华为 / 荣耀兼容模式**：系统禁止第三方应用读 `Android/obb` 时，可从「下载」等可见目录修补，再手工拷回
- **查找失败有诊断**：输出所有文件访问权限状态，以及每个候选目录是「不存在 / 被系统阻止读取 / 空目录 / 前几个文件名」
- **全中文日志** + 状态胶囊（就绪 / 正在运行 / 已完成），成功后可重复执行
- **深色 Zwift 风格界面**：渐变背景、圆角卡片、等宽日志、斜向水印

## 下载与安装

1. 到 [Releases](https://github.com/kazuki-hehe/ZwiftObb/releases/latest) 下载 `ZwiftObb-x.x.apk`
2. 安装时允许「安装未知应用」
3. 打开本应用，授予「所有文件访问权限」（Android 11+）

> 签名与上游不同，若之前装过其他签名的版本，请先卸载再安装。包名固定为 `com.zoffline.zofflineobb`。

## 使用步骤

1. 从 Google Play 安装 Zwift，但**不要先打开**
2. 打开 ZwiftObb，点「开始修补 OBB」
3. 等待 5～10 分钟（OBB 通常 1～2 GB，解压与重打包较慢，**不要中途杀进程**）
4. 看到「完成！」后启动 Zwift，它会重新校验并正常运行

### 华为 / 荣耀（HarmonyOS）

HarmonyOS 在系统层面禁止第三方应用读取 `Android/obb`，即使「所有文件访问」已授予，应用也只能看到空目录。这类机型请按下面的流程操作（3.8 起支持）：

1. 打开系统自带「文件管理」→ 内部存储 → `Android/obb/com.zwift.zwiftgame`
2. 长按 `main.xxx.com.zwift.zwiftgame.obb` → 复制 → 粘贴到「下载 / Download」
3. 回到 ZwiftObb 点「开始修补 OBB」，它会自动找到下载目录里的文件并修补
4. 修补完成后，用「文件管理」把该文件复制回 `Android/obb/com.zwift.zwiftgame/`，**覆盖同名原文件（不要改名）**
5. 启动 Zwift

> 必须在第 1～2 步用系统「文件管理」——它是系统放行白名单内的应用，第三方文件管理器同样会被拦。

### 修改 Hosts（可选）

想让 Zwift 连到自己的服务器，需要把域名指向内网 IP。安装 [Virtual Hosts](https://github.com/x-falcon/Virtual-Hosts/releases/latest)，新建 `hosts.txt`：

```
192.168.1.10 us-or-rly101.zwift.com
192.168.1.10 secure.zwift.com
192.168.1.10 cdn.zwift.com
```

在 Virtual Hosts 里启用并选择该文件即可。

---

## 常见问题

| 现象 | 处理 |
| --- | --- |
| 提示「未在 Android/obb/... 中找到 OBB 文件」，但文件确实在 | 华为 / 荣耀见上方兼容流程；其他机型先确认「所有文件访问」已开，再把应用从最近任务划掉重开 |
| 提示「文件夹存在，但被系统阻止读取」 | 系统限制，无法在 obb 目录直接操作，走「复制到下载 → 修补 → 拷回」 |
| 提示「签名冲突 / 应用未安装」 | 旧版本签名不同，先卸载旧版再装 |
| 修补中途失败 | 原 OBB 未被修改，可重试；确认剩余空间 ≥ OBB 体积的 2 倍 |
| 修补成功但 Zwift 仍连不上 | 检查 hosts 是否生效、zoffline 服务是否在同一网段 |

---

## 编译

| 项目 | 版本 |
| --- | --- |
| JDK | 17 |
| Android SDK Platform | 36 |
| Build-Tools | 36.0.0 |
| Gradle | 8.13（仓库自带 wrapper） |

```bash
# Debug
./gradlew assembleDebug

# Release（未配置签名时产物为未签名包）
./gradlew assembleRelease
```

产物位于 `app/build/outputs/apk/`。

### 配置签名

Release 签名通过环境变量注入，未设置时自动跳过，不影响本地调试：

```bash
KEYSTORE_FILE=/path/to/release.keystore
KEYSTORE_PASSWORD=你的密码
KEY_ALIAS=zwifttobb
KEY_PASSWORD=你的密码
```

没有 keystore 可以自己生成（**不要提交到仓库**）：

```bash
keytool -genkeypair -v -keystore zwifttobb.keystore -alias zwifttobb \
  -keyalg RSA -keysize 2048 -validity 10950 \
  -storepass 你的密码 -keypass 你的密码 \
  -dname "CN=ZwiftObb, O=Qianmo, C=CN"
```

### GitHub Actions

`.github/workflows/build-apk.yml`：

- push / PR / 手动触发 → 构建 Debug APK 并上传为 artifact
- 打 `v*` 标签 → 额外构建**签名** Release 并发布到 Releases
- 未配置签名 Secret 时自动跳过签名发布，只出 Debug，不会让标签构建失败

如需 CI 自动出签名包，在仓库 Secrets 配置：

- `KEYSTORE_BASE64`：`base64 -w0 release.keystore` 的输出
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

---

## 项目结构

```
app/src/main/java/com/zoffline/zofflineobb/MainActivity.java   核心：查找 OBB、解包、注入证书、重打包、回写
app/src/main/assets/cert-zwift-com.pem                         追加进 cacert.pem 的自签证书
app/src/main/res/layout/activity_main.xml                      主界面布局
app/src/main/res/values/strings.xml                            全部中文文案
app/src/main/res/drawable/                                     背景渐变、卡片、胶囊、标签底框
```

## 自定义

| 想改的东西 | 位置 |
| --- | --- |
| 版本号 | `app/build.gradle` 的 `versionCode` / `versionName` |
| 应用名称 | `strings.xml` 的 `app_name` |
| 图标 | 替换 `app/src/main/res/mipmap-*/ic_launcher.png` 与 `ic_launcher_round.png` |
| 背景水印文字 | `strings.xml` 的 `watermark` |
| 标题旁小标签 | `strings.xml` 的 `author_badge`，底框样式在 `res/drawable/bg_badge.xml` |
| 主题配色 | `res/values/colors.xml` |

---

## 注意事项

- 包名保持 `com.zoffline.zofflineobb`，与上游一致；改包名会导致无法覆盖安装
- OBB 通常是 1～2 GB，解压和重打包较慢，请保证剩余空间充足且不要中途杀进程
- 本项目**只操作本地文件，不联网、不上传任何数据**，也没有任何统计 / 广告 SDK
- 仅供个人在自建离线环境中使用，请自备合法的 Zwift 安装包与账号

## 致谢

- 上游项目：[fatsbrown/ZofflineObbAndroid](https://github.com/fatsbrown/ZofflineObbAndroid)
- [zoffline](https://github.com/zoffline/zwift-offline) 项目及其证书方案

## 水印说明

界面内含作者水印「闲鱼：浅墨殇影」（背景斜向水印 + 标题旁实心小标签），属于作者标识。二次分发请保留，或参考上方「自定义」表格修改对应字符串与布局。

## 版本记录

见 [CHANGELOG.md](CHANGELOG.md)。

## 许可证

[GPL-3.0](LICENSE)