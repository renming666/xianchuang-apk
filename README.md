# 舷窗 (XianChuang)

Android 轻量悬浮面板应用 —— 「助手应用 / 快捷设置磁贴 / 桌面图标 / 文本选择菜单」
<img width="1080" height="909" alt="60581" src="https://github.com/user-attachments/assets/cd05da61-09c5-4565-a3b0-687992b02e66" />
<img width="806" height="1104" alt="60582" src="https://github.com/user-attachments/assets/8d619e9e-d341-474b-98b1-a66bb556ef95" />
<img width="989" height="1146" alt="60583" src="https://github.com/user-attachments/assets/b8099164-fed9-4e34-9575-c90a97874ed5" />
# 舷窗 (XianChuang)

**一块悬浮面板。全自绘。零第三方依赖。**

舷窗是一个 Android 悬浮面板应用：从桌面图标、助手应用、快捷设置磁贴或文本选择菜单拉起一块自绘面板，在面板里完成应用分页排版、图标风格、轮盘引擎、网页快捷方式与主题定制。

- 包名：`com.xianchuang`
- 当前版本：**v95**（versionCode 95，versionName "v95"）
- 形态：Java + Kotlin 混编单包，零 androidx / 零 Gradle 插件 / 零第三方库（kotlin-stdlib 为唯一随包运行库）
- 体积：APK 约 1.7 MB（含 kotlin-stdlib、9 枚音效 FLAC、24 枚节气底图 webp）
- 最低系统：Android 11（API 30）／目标 API 37（Android 17）
- 签名：v85 起新证书（SHA-256 `0b56b4af…`），v85 及以后同签可覆盖安装；v84 及更早为原证书（`b6b5f071…`，已停用），跨证书升级需「导出备份 → 卸载 → 安装 → 导入」

![Android 11+](https://img.shields.io/badge/Android-11%2B-3DDC84?logo=android&logoColor=white)
![APK size](https://img.shields.io/badge/APK-~1.7%20MB-blue)
![No dependencies](https://img.shields.io/badge/dependencies-0-brightgreen)
![License](https://img.shields.io/badge/license-private-lightgrey)

---

## ✨ 功能

### 🪟 悬浮面板

- 四种入口：桌面图标 / 助手应用 / 快捷设置磁贴 / 文本选择菜单
- 面板可停靠在屏幕**底部、左侧或右侧**，位置随设置实时切换
- 应用列表按「行 × 列 × 页」排版，视口恒定，超出部分在列表内滚动
- 长按应用进入编辑：改名、换图标、调前景、加描述、跨页拖动排序
- 悬浮态：点面板外收成贴边悬浮窄条，点窄条重新展开

### 🧭 分页与方位

- 最多 9 页，每页独立页名与页色，页签可拖动换序
- 名称位置三档：居下 / 居左 / 居右（竖排名牌）
- 横屏自动转置排版：竖屏底部 4×2 → 横屏侧看 2×4，图标与名称保持水平正立
- 横屏底部模式加号位于**分页栏上部**；横屏侧栏模式加号位于**面板外右侧**（居左镜像）

### 🎨 自绘外观

- 18 式图标形状（圆盘、圭锥、星辰、香菱、珑方、蜂巢、千瓣、桃符、浮梦、纸鸢、折扇、灯笼、瓦当、拼图、席、垂鳞、蟠虺、凤鸟、夔龙、曲水、雾凇、凝霜、琉璃等）
- 图标库：Material Symbols 14 类 + Lucide 2271 枚，全部离线内置
- 风格栏：色域、底色、底图、分野、明度独立调节
- 点缀栏：二十八星宿星罗棋布
- 字体：系统 / 黑体 / 宋体 / 等宽 / 自设字体（自设字体随备份导出）

### ☸️ 轮盘引擎

- 应用沿「己」字盘缠带排布，拖动盘面旋转换页，松手按刻吸附
- 24 节气盘底：每刻对应一个节气，底图随刻切换
- 四季气流：跨过四立（立春 / 立夏 / 立秋 / 立冬）时浮现对应季节的气流动画，统一淡白色
- 刻名可自定义，与面板分页名同步

### 🔖 快捷方式与网页

- 应用、静态快捷方式、动态快捷方式统一建模
- 网页项：粘贴网址即建，自动抓取标题与描述，启动时剥离追踪参数
- 书签与快捷方式底板同拼图形态

### 🧰 备份与迁移

- 备份 = JSON + 字体渲染后的字形前景（不嵌整款字体）
- 跨证书升级：旧版导出备份 → 卸载 → 安装新版 → 导入备份
- 自设字体、页名、页色、形状、风格全部随备份迁移

### 🔒 隐私

- 无网络上传、无统计、无遥测
- 仅在用户主动「获取前景 / 抓取网页描述」时发起网络请求
- 所有数据保存在本机 SharedPreferences 与应用私有目录

---

## ⚙️ 设置

| 分页 | 选项 |
|---|---|
| 🧭 布局 | 图标大小 / 前景大小 / 名称大小 / 分页比例；主页方位（居下 / 居左 / 居右）、名称方位（居下 / 居左 / 居右）；行 / 列 / 页 |
| 🎨 美化 | 形状/ 风格 / 纹路 / 前景 / 字体 / 明度 / 色域 / 底色 / 分野 |
| 🧩 繁项 | 引擎（面板 / 轮盘）/ 音效 / 节气 / 语言（漢文 / 日文 / 英文）/ 备份与还原 |

---

## 🔐 权限

| 权限 | 用途 |
|---|---|
| `QUERY_ALL_PACKAGES` | 列出全部已安装应用（桌面应用列表） |
| `SYSTEM_ALERT_WINDOW` | 悬浮胶囊 / 悬浮窄条（可选，未授权时面板自身贴边悬浮） |
| `EXPAND_STATUS_BAR` | 快捷设置磁贴拉起系统快捷设置 |
| `VIBRATE` | 拖动换序、刻度吸附的触感反馈 |
| `INTERNET` | 用户主动抓取网页标题 / 描述 / 图标前景 |

---

## 🛠️ 构建

本项目不使用 Gradle，直接以 Android build-tools 工具链构建：

```bash
# 依赖：aapt2 / kotlinc / ecj / d8 / zipalign / apksigner
bash build_xianchuang_v95.sh
```

流程：`aapt2 compile → aapt2 link → kotlinc → ecj → d8 → 打包 → zipalign → apksigner`

---

## 📦 安装

- 从 v85 及以后（新证书链）→ 直接覆盖安装，数据全保留
- 从 v84 及更早（原证书链）→ 旧版内「导出备份」→ 卸载 → 安装本包 → 导入备份
- 本包版本号 95 > 94 > … > 68

---

## 📄 许可
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
