<img width="1080" height="909" alt="60581" src="https://github.com/user-attachments/assets/cd05da61-09c5-4565-a3b0-687992b02e66" />
<img width="806" height="1104" alt="60582" src="https://github.com/user-attachments/assets/8d619e9e-d341-474b-98b1-a66bb556ef95" />
<img width="989" height="1146" alt="60583" src="https://github.com/user-attachments/assets/b8099164-fed9-4e34-9575-c90a97874ed5" />


# 舷窗 (XianChuang)

Android 轻量悬浮面板应用 —— 以「助手应用 / 快捷设置磁贴 / 桌面图标 / 文本选择菜单」
四种入口拉起一块自绘面板, 集应用分页排版、图标形状/风格/纹路自绘、轮盘引擎、
网页快捷方式、主题属 (色域/底色/底图/分野) 等能力。

- 包名: `com.xianchuang`
- 当前版本: **v66** (versionCode 66, versionName "v66")
- 技术形态: 纯 Java 单包, 零第三方依赖 (无 androidx / 无 Gradle 插件 /
  无第三方 HTTP 或 JSON 库), 直接以 Android build-tools 工具链构建,
  APK 约 1.0 MB (九枚 FLAC 音效 + 无图片资产 + 无内置字体)
- 最低系统: Android 7.0 (API 24), 目标 API 33

## 目录结构

```
源码_v66/
├── AndroidManifest.xml        清单 (LAUNCHER/ASSIST + QS 磁贴 + PROCESS_TEXT)
│                              └ .PanelActivity   主面板 (singleTask)
├── java/com/xianchuang/       全部源码 (29 个 .java)
│   ├── PanelActivity.java     主面板宿主 (悬浮窗/侧栏/分页/文本导入/横屏重排;
│   │                          旋转后回读新高度强制重排)
│   ├── AppGridView.java       应用列表网格 (恒定行高/拖拽让位/选项窗口;
│   │                          v66 删除动画 = 不规则凸多边形碎片 + 下坠消失;
│   │                          图标库点选登记图标名)
│   ├── AppRepo.java           应用仓库 (图标合成/快捷方式/备份/描述抓取;
│   │                          备份剔除自设字体; 常用栏优先图标库名)
│   ├── Prefs.java             设定存取 (分引擎槽; 页/刻节气覆写; 形状 18 式;
│   │                          v66 图标库名称表 dg_fav_lib_names)
│   ├── SettingsSheet.java     设定面板 (布局/美化/繁项; 引擎/字体/备份;
│   │                          底图行 节气/自设 等权两格同 色域)
│   ├── PageStrip.java         分页栏 (页签胶囊/拖动换序; 权重均分)
│   ├── PanelRoot.java         面板停靠 (底部/侧栏/轮盘; 行列转置; 横屏;
│   │                          rootAvail 取 min(根高, 屏高))
│   ├── EngineViews.java       轮盘引擎视图 (盘面/缠圈/图标; 逐刻节气;
│   │                          fgScaleFor 恒 1f, 调前景不连带整枚图标)
│   ├── SvgKit.java            SVG 解析/描摹/绘制 (k-means 三色描摹; drawMono)
│   ├── TermArt.java           节气盘底 (v66 程序化绘制 24 张 720x720:
│   │                          渐变 + 柔光 + 母题 + 颗粒 + 暗角; 后台异步)
│   ├── Palette.java           调色中枢 (颜色解析/壁纸取色/深浅调制)
│   ├── StyleKit.java          形状/风格/纹路绘制套件 (18 式形状; 瓦当纹线)
│   ├── CityKit.java           九州地形底图 (程序化绘制; 选项已于 v63 移除)
│   ├── FontKit.java           全局字体 (系统/黑体/宋体/等宽/自设; applyTree)
│   ├── MsLib.java             图标库目录 (Material Symbols 14 类, 离线缓存)
│   ├── LucideLib.java         卢西德全库分类表 (2271 枚 / 15 类)
│   ├── IconZh.java            图标名中文词典 (键归一化 + 词元拼接)
│   ├── Sfx.java               九枚 FLAC 音效 (MediaCodec 解 PCM + AudioTrack)
│   └── ...                    其余: AddPanel/DecorEngine/Freeform/Widgets 等
├── res/values/themes.xml      Theme.Xianchuang (透明全屏)
├── res/                       图标 (自适应五密度) / values (strings/colors)
├── assets/sfx/                古筝九音 t1..t9.flac
├── build_xianchuang_v66.sh    构建脚本 (aapt2→ecj→d8→打包→zipalign→apksigner + 终检)
├── 更新说明_v66.txt           本版更新明细
└── README_v66.md              本文件
```

## 构建步骤

不依赖 Gradle, 直接用 build-tools 工具链 (脚本自动完成
aapt2 → ecj → d8 → 打包 → zipalign → apksigner 全流程):

```bash
# 1) 准备依赖
#    - Android build-tools 34 (aapt2/d8/zipalign/apksigner/dexdump)
#    - ecj.jar (Eclipse 编译器)
#    - android.jar (API 34)
#    - JDK 8+
# 2) 自建签名证书 (仓库不携带 keystore):
keytool -genkeypair -v -keystore xianchuang.keystore \
    -alias xianchuang -keyalg RSA -keysize 2048 -validity 10000

# 3) 按需修改脚本头部路径变量 (T/AJ/SRC/DEST/NAME 与 apksigner 口令)
bash build_xianchuang_v66.sh

# 产物: $DEST/舷窗_v66.apk (脚本自带 符号表/档名/清单/音效 终检)
```

> 想用 Android Studio / Gradle: `AndroidManifest.xml` + `res/` + `assets/`
> + `java/` 就是标准结构, 新建 Empty 项目后把四者覆盖进去即可 (无需改包名)。

## v66 专属设定

- **删除动画**: 不规则凸多边形碎片 (9..12 片) → 裂开 → 微错位 →
  重力下坠 + 横漂/自旋 → 淡出消失 (不再三角离心飞散);
- **节气盘底程序化**: `TermArt` 运行时绘制 24 张 720x720, 不再有
  `assets/term` WebP; APK 减少约 177KB;
- **图标库常用栏**: 显示图标库前景名 (点选时登记), 不再显示来源应用名;
- **说明**: 程序化位图仍占内存 (720x720 ARGB 约 2MB/张), 省的是资产
  体积与解码, 不是运行时内存。

## 关于 assets 图片与内存

- **节气**: v66 起改为程序化绘制 (渐变 + 柔光 + 24 节气母题 + 颗粒 +
  暗角), 不再使用 `assets/term/*.webp`; 位图在运行时生成并缓存;
- **七曜**: `StyleKit` / `StarThumb` 程序化矢量绘制, 不需要位图;
- **九州**: `CityKit` 程序化地形绘制, 选项已于 v63 移除;
- **内存**: 程序化 ≠ 不占内存。720x720 ARGB 位图约 2MB, 6 张 LRU 约
  12MB; 与解码 WebP 后的位图同量级。优点是 APK 小、无资产依赖; 代价是
  首次绘制占 CPU (已放后台线程)。

## 上传到 GitHub

```bash
cd 源码_v66            # 可先重命名为任意仓库名, 如 xianchuang
git init
git add .
git commit -m "舷窗 v66 (versionCode 66): 不规则破碎下坠删除动画 + 节气盘底程序化绘制 + 图标库常用栏显示图标名"
git branch -M main
git remote add origin <你的仓库地址>
git push -u origin main
```

## 更新历史 (要点)

- **v66**: 删除动画改不规则凸多边形碎片 + 重力下坠消失; 节气盘底由
  assets WebP 改程序化绘制 (移除 assets/term, APK 约 -177KB); 图标库
  常用栏显示图标库前景名。
- **v65**: 备份剔除自设字体名/路径; 风格芯片名恒单行; 竖屏侧栏切横屏
  按新屏高重排; 底图行 节气/自设 等权两格同 色域; 轮盘调前景不连带
  整枚图标; 轮盘纯色默认节气; 文本选择菜单「舷窗」只识别网址。
- **v64**: 底图芯片舒展; 移除全部 AI 服务; 移除枕风 (形状 18 式);
  非圆盘形状 网址图标页色底板 + favicon 再裁形; 侧栏拖拽按数据序提交。
- **v63**: 七曜预览=七星图; 移除九州选项; 节气滑块 ANR 第三轮加固;
  绘制前景 应用/网址分开; 网址描述 英文→中文。
- **v62**: 删除四段碎裂动画; 轮盘转动过渡渐变; 挼一下比例重采样;
  精简网址; 获取前景矢量恒染墨; 小窗划动作用域恒定。
- **v61**: 前景回 v36 页色盘占比; 行列最大 4; 侧栏按列数拉伸;
  刻度栏芯片换节气名; 24 节气盘底重制。
- **v60**: 图标绘制回 v36; 前景占比只缩前景; 竖屏侧栏设定面板回归。
- **v59**: 小窗优先; 侧栏设定面板贴列表侧边; 添加窗竖长; 获取前景恢复。
- **v58**: 九州归一; 节气盘底刻名换节气名; 页签权重均分 + 加号入栏。
- **v57**: 转动轮盘逐刻更换节气; 轮盘主题属「刻度」栏; 横屏侧栏视口钳制。
