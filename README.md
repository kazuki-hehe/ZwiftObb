# ZwiftObb

**Zwift-Offline OBB 修补工具（Android）**

![界面预览](docs/preview.png)

给单机/离线环境用的 Zwift OBB 修补器：把 Zwift 的 `.obb` 解压出来，在其中的 `dataES/cacert.pem` 里追加 zoffline 的自签证书，再按原文件大小重新打包覆盖回去，让 Zwift 能信任本地 zoffline 服务器。

> 本项目基于 [fatsbrown/ZofflineObbAndroid](https://github.com/fatsbrown/ZofflineObbAndroid) 二次开发，重做了界面并做了完整汉化。

## 功能

- 一键修补：定位 OBB → 解压 → 注入证书 → 重新打包 → 等大小填充 → 校验 → 回写
- 修补前后都会校验 `cacert.pem`，任何一步失败都**不会改动原始 OBB**
- 全中文日志，顶部状态胶囊实时显示「就绪 / 正在运行 / 已完成」
- 深色 Zwift 风格界面：渐变背景、圆角卡片、等宽日志、背景水印
- 修补完成后按钮自动恢复可用

## 使用方法

1. 从 Google Play 安装 Zwift，但**不要打开**
2. 安装本应用的 APK
3. 允许本应用「访问所有文件」（Android 11+ 为「所有文件访问权限」）以及「安装未知应用」
4. 点击「开始修补 OBB」，等待 5～10 分钟
5. 启动 Zwift，它会重新校验下载并正常运行

> 换了签名的新版本需要先卸载旧版，否则会提示签名冲突。

## 修改 Hosts（可选）

想让 Zwift 连到自己的服务器，需要把域名指向内网 IP。安装 [Virtual Hosts](https://github.com/x-falcon/Virtual-Hosts/releases/latest)，新建 `hosts.txt`：

```
192.168.1.10 us-or-rly101.zwift.com
192.168.1.10 secure.zwift.com
192.168.1.10 cdn.zwift.com
```

在 Virtual Hosts 里启用并选择该文件即可。

## 编译

环境要求：

| 项目 | 版本 |
| --- | --- |
| JDK | 17 |
| Android SDK Platform | 36 |
| Build-Tools | 36.0.0 |
| Gradle | 8.13（用仓库自带 wrapper 即可） |

```bash
# Debug
./gradlew assembleDebug

# Release（未配置签名时为未签名包）
./gradlew assembleRelease
```

产物位于 `app/build/outputs/apk/`。

### 配置签名

Release 签名通过环境变量注入，未设置时自动跳过（不影响本地调试）：

```bash
KEYSTORE_FILE=/path/to/release.keystore
KEYSTORE_PASSWORD=你的密码
KEY_ALIAS=zwifttobb
KEY_PASSWORD=你的密码
```

没有 keystore 时可以自己生成一个（**不要提交到仓库**）：

```bash
keytool -genkeypair -v -keystore zwifttobb.keystore -alias zwifttobb \
  -keyalg RSA -keysize 2048 -validity 10950 \
  -storepass 你的密码 -keypass 你的密码 \
  -dname "CN=ZwiftObb, O=Qianmo, C=CN"
```

### GitHub Actions

`.github/workflows/build-apk.yml` 会在 push / PR / 手动触发时构建 Debug APK；打 `v*` 标签时额外构建签名 Release 并自动发布到 Releases。

需要在仓库 Secrets 中配置：

- `KEYSTORE_BASE64`：keystore 文件的 base64（`base64 -w0 release.keystore`）
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

## 自定义

| 想改的东西 | 位置 |
| --- | --- |
| 版本号 | `app/build.gradle` 的 `versionCode` / `versionName` |
| 应用名称 | `app/src/main/res/values/strings.xml` 的 `app_name` |
| 图标 | 替换 `app/src/main/res/mipmap-*/ic_launcher.png` 与 `ic_launcher_round.png` |
| 背景水印文字 | `strings.xml` 的 `watermark` |
| 标题旁小标签 | `strings.xml` 的 `author_badge`，底框样式在 `res/drawable/bg_badge.xml` |
| 主题配色 | `res/values/colors.xml` |

## 注意事项

- 包名保持 `com.zoffline.zofflineobb`，与上游一致；改包名会导致无法覆盖安装
- OBB 通常是 1～2 GB，解压和重打包过程较慢，请保证手机剩余空间充足且不要中途杀进程
- 本项目只操作本地文件，不联网、不上传任何数据

## 致谢

- 上游项目：[fatsbrown/ZofflineObbAndroid](https://github.com/fatsbrown/ZofflineObbAndroid)
- zoffline 项目及其证书方案

## 水印说明

界面内含作者水印「闲鱼：浅墨殇影」，如需去除请参考上方「自定义」表格修改对应字符串与布局。

## 版本记录

见 [CHANGELOG.md](CHANGELOG.md)。