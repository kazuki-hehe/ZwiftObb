# 版本记录

## 3.8

- 针对 HarmonyOS（华为 / 荣耀）机型新增「外部目录」工作模式：系统禁止第三方应用读取 `Android/obb` 时，可把 OBB 复制到 `Download` 等可见目录，应用会自动在 `Download` / `Documents` / `ZwiftObb` 目录里查找 `*.obb` 并修补
- 命中非标准目录时，界面会明确提示「修补完成后需用文件管理拷回 Android/obb/com.zwift.zwiftgame/」
- 修补完成后的提示补充拷回步骤与文件名要求
- 未找到文件时的引导改为可直接照做的四步流程（文件管理复制 → 下载目录修补 → 拷回覆盖）
- 查找结果按规范路径去重，避免同一文件被多卷重复列出
- 版本号 3.8（versionCode 38）

## 3.7

- 修复部分机型（华为 / 荣耀等）提示「未找到 OBB 文件」但文件确实存在的问题
- OBB 查找不再只依赖 `Environment.getExternalStorageDirectory()`：会依次扫描内置存储、`/sdcard`、`/storage/self/primary`、各 `getExternalFilesDirs` 卷、`StorageManager` 报告的存储卷，以及多用户 / 应用分身路径
- 包名对不上时，会兜底扫描 `Android/obb` 下所有名字含 `zwift` 的文件夹
- 多个 OBB 时改为自动选择体积最大的，而不是随便取第一个
- 查找失败时输出诊断信息：所有文件访问权限状态、每个候选目录是否存在 / 是否被系统阻止读取 / 空目录 / 目录内容前几项
- 失败提示补充华为、荣耀机型的权限开启路径

## 3.6

- 全新界面：Zwift 风格深色主题（渐变背景 / 圆角卡片 / 等宽日志 / 状态胶囊）
- 完整汉化：按钮、日志、权限引导、异常提示全部中文
- 修复成功后按钮不再保持禁用，可重复执行
- 应用名称改为 ZwiftObb，图标换为蓝底 Z 标
- 版本号 3.6（versionCode 36）
- 新增背景水印「闲鱼：浅墨殇影」，标题旁加入同款实心小标签
- 状态栏 / 导航栏统一深色并强制浅色图标，兼容 Android 15 的 edge-to-edge

## 上游版本

上游项目历史见 [fatsbrown/ZofflineObbAndroid](https://github.com/fatsbrown/ZofflineObbAndroid)。