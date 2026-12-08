# 舷窗 (XianChuang)

Android 轻量悬浮面板应用 —— 以「助手应用 / 快捷设置磁贴 / 桌面图标 / 文本选择菜单」
四种入口拉起一块自绘面板, 集应用分页排版、图标形状/风格/纹路自绘、轮盘引擎、
网页快捷方式、主题属 (色域/底色/底图/分野) 等能力。
<img width="1080" height="909" alt="60581" src="https://github.com/user-attachments/assets/cd05da61-09c5-4565-a3b0-687992b02e66" />
<img width="806" height="1104" alt="60582" src="https://github.com/user-attachments/assets/8d619e9e-d341-474b-98b1-a66bb556ef95" />
<img width="989" height="1146" alt="60583" src="https://github.com/user-attachments/assets/b8099164-fed9-4e34-9575-c90a97874ed5" />
- 包名: `com.xianchuang`
- 当前版本: **v71** (versionCode 71, versionName "v71")
- 技术形态: Java + Kotlin 混编单包 (29 个 .java + 1 个 .kt, Kotlin 迁移
  第一批叶子类已落地), 零第三方依赖 (无 androidx / 无 Gradle 插件 /
  无第三方 HTTP 或 JSON 库; kotlin-stdlib 为唯一随包运行库), 直接以
  Android build-tools 工具链构建, APK 约 1.64 MB (stdlib 入包 +
  音效 FLAC 资产; 节气盘底仍程序化)
- 最低系统: Android 7.0 (API 24), 目标 API 33
- 签名: v3—v67/v69/v70 同一 xianchuang 原证书 (SHA-256 b6b5f071...);
  转Kotlin对话 的 v68 用了新证书 (caa7e049...), 与本包不同签

## 目录结构

```
源码_v71/
├── AndroidManifest.xml        清单 (LAUNCHER/ASSIST + QS 磁贴 + PROCESS_TEXT)
│                              └ .PanelActivity   主面板 (singleTask)
├── java/com/xianchuang/       全部源码 (29 个 .java + 1 个 .kt)
│   ├── PanelActivity.java     主面板宿主 (悬浮窗/侧栏/分页/文本导入/横屏重排)
│   ├── AppGridView.java       应用列表网格 (恒定行高/拖拽让位/选项窗口;
│   │                          v71 移除动画去米字裂纹 + viewIndexAt 格命中)
│   ├── VerticalLabel.kt       竖排文字名牌 (v68 由内部类迁为 Kotlin;
│   │                          v70 恢复整串垂直居中 —— v66 居中公式)
│   ├── EngineViews.java       轮盘引擎视图 (盘面/缠圈/图标; 逐刻节气;
│   │                          v71 旋转时方块图标暂隐, 停转复现)
│   ├── SettingsSheet.java     设定面板 (布局/美化/繁项; v71 切页签恒回顶)
│   ├── StyleKit.java          形状/风格/纹路绘制套件 (18 式形状;
│   │                          v71 瓦当去外圈纹线 + 拼图散块链式同款)
│   ├── AppRepo.java           应用仓库 (图标合成/快捷方式/备份/描述抓取;
│   │                          v67 日文/韩文描述翻译; 备份剔除自设字体)
│   ├── Prefs.java             设定存取 (分引擎槽; 页/刻节气覆写; 形状 18 式;
│   │                          图标库名称表)
│   ├── PageStrip.java         分页栏 (页签胶囊/拖动换序; 权重均分)
│   ├── PanelRoot.java         面板停靠 (底部/侧栏/轮盘; 行列转置; 横屏)
│   ├── SvgKit.java            SVG 解析/描摹/绘制
│   ├── TermArt.java           节气盘底 (v66 程序化绘制 24 张 720x720)
│   ├── Sfx.java               九枚音效 (assets FLAC 解码,
│   │                          MediaExtractor + MediaCodec → PCM 缓存)
│   ├── Palette.java           调色中枢
│   ├── CityKit.java           九州地形底图 (程序化; 选项已于 v63 移除)
│   ├── FontKit.java           全局字体 (系统/黑体/宋体/等宽/自设)
│   ├── MsLib.java             图标库目录 (Material Symbols 14 类)
│   ├── LucideLib.java         卢西德全库分类表 (2271 枚 / 15 类)
│   ├── IconZh.java            图标名中文词典
│   └── ...                    其余: AddPanel/DecorEngine/Freeform/Widgets 等
├── res/values/themes.xml      Theme.Xianchuang (透明全屏)
├── res/                       图标 (自适应五密度) / values (strings/colors)
├── assets/sfx/                古筝九音 t1..t9.flac (v69 回退恢复, v70/v71 沿用)
├── build_xianchuang_v71.sh    构建脚本 (aapt2→kotlinc→ecj→d8→打包→zipalign
│                              →apksigner + 终检)
├── 更新说明_v71.txt           本版更新明细
└── README_v71.md              本文件
```

## 构建步骤

不依赖 Gradle, 直接用 build-tools 工具链 (脚本自动完成
aapt2 → kotlinc → ecj → d8 → 打包 → zipalign → apksigner 全流程):

```bash
# 1) 准备依赖
#    - Android build-tools 34 (aapt2/d8/zipalign/apksigner/dexdump)
#    - ecj.jar (Eclipse 编译器)
#    - kotlin-compiler 2.1.0 (解包为 tools/kotlinc, 用其 bin/kotlinc
#      与 lib/kotlin-stdlib.jar)
#    - android.jar (API 34)
#    - JDK 8+
# 2) 签名证书 (仓库不携带 keystore; 本环境沿用原证书):
keytool -genkeypair -v -keystore xianchuang.keystore \
    -alias xianchuang -keyalg RSA -keysize 2048 -validity 10000

# 3) 按需修改脚本头部路径变量 (T/AJ/SRC/DEST/NAME 与 apksigner 口令)
bash build_xianchuang_v71.sh

# 产物: $DEST/舷窗_v71.apk (脚本自带 符号表/档名/清单/Kotlin混编 终检)
```

> 想用 Android Studio / Gradle: `AndroidManifest.xml` + `res/` +
> `assets/` + `java/` 就是标准结构 (含 .kt), 新建 Empty 项目后把四者
> 覆盖进去即可 (无需改包名; Gradle 会自动处理 Kotlin 源集)。

## v71 专属设定

- **轮盘旋转图标暂隐**: 拖转与吸附动画期间盘上图标整体不画, 停转
  复现 (中心 + 恒在);
- **移除动画无米字线**: 不规则碎片 微颤 → 错位 → 下坠淡出, 无裂纹
  放射线;
- **设定面板切页回顶**: 布局/美化/繁项 三页签切换恒从顶部显示,
  不再恢复该页上次滚动位置;
- **瓦当去外圈**: 纹线不画圆一, 图标背景轮廓即外圈;
- **拼图链式相接**: 散块 (停靠栏/常用栏/芯片) 左凹右凸、上下平直,
  相邻散块凸凹相对; 网格内拼图咬合逻辑不变。

## 关于名牌对齐 (v70 结论, 未变)

- 居中版 (v23~v66 / v70): 名称整串在名牌高度内垂直居中, 两字名落
  名牌中部 —— 不同字数名称的首字不在同一水平线;
- 两版只差 VerticalLabel.kt 里一处首槽 y 公式, 切换成本极低; v70
  按反馈取居中, v71 未改动。

## 关于程序化与内存

- **节气盘底**: v66 起程序化绘制 720x720 位图 (渐变 + 柔光 + 母题 +
  颗粒 + 暗角), 不再有 WebP 资产;
- **音效**: v69 起回退 FLAC 资产 (约 0.45MB), 播放时解码为 PCM 缓存;
- **内存**: 程序化 ≠ 不占内存。720x720 ARGB 位图约 2MB/张 (6 张 LRU
  约 12MB); FLAC 解码后 PCM 每枚数百 KB~1MB (缓存 11 枚)。

## 关于 Kotlin 迁移

迁移已启动: 阶段一 (kotlinc 混编链路) 与第一批叶子类 (VerticalLabel)
已落地; v71 只改 Java 侧行为, 不新增迁移批次。存量仍约 2.4 万行 /
29 个 Java 文件, 后续按 批次① Kit 工具层 → ② AppRepo/Prefs 数据层 →
③ 自绘 View 层 → ④ 杂项 → ⑤ PanelActivity 推进; 每批次保持可构建、
可覆盖安装、可回归。

## 上传到 GitHub

```bash
cd 源码_v71            # 可先重命名为任意仓库名, 如 xianchuang
git init
git add .
git commit -m "舷窗 v71 (versionCode 71): 轮盘旋转图标暂隐 / 移除动画去米字线 / 设定面板切页回顶 / 瓦当去外圈 / 拼图链式相接"
git branch -M main
git remote add origin <你的仓库地址>
git push -u origin main
```

## 更新历史 (要点)

- **v71**: 轮盘旋转时图标暂隐 (停转复现); 移除动画不再画米字裂纹;
  设定面板三页签切换恒回顶 (不再回上一页滚动位); 瓦当纹线去最外圈
  (背景轮廓即外圈); 拼图散块改左凹右凸链式相接、上下平直。
- **v70**: 竖排名牌回退整串垂直居中 (v66 公式; v68 首字顶对齐按
  反馈回退); 音效 FLAC / Kotlin 混编 / 原证书原样保持。
- **v69**: 音效回退 assets FLAC (程序化音色与原录制音不一致);
  保留 v68 的 侧栏竖排回退 + 首字顶对齐 与 kotlinc 混编链路;
  签名沿用 v3—v67 原证书。
- **v68 (转Kotlin对话)**: 侧栏名称回退竖排 + 首字顶对齐 (v70 已回退
  对齐部分); VerticalLabel 迁为 Kotlin; 构建链 kotlinc 混编; 新签名
  证书。
- **v67**: 侧栏名称改横排单行 (v68 已回退); 网址描述日文/韩文翻译;
  拖拽让位按格命中 (viewIndexAt); 音效程序化合成 (v69 已回退);
  备份剔除自设字体; 文本选择菜单「舷窗」只识别网址。
- **v66**: 删除动画改不规则凸多边形碎片 + 重力下坠; 节气盘底程序化
  绘制, 移除 assets/term; 图标库常用栏显示图标名。
- **v65**: 备份剔除自设字体; 竖屏侧栏切横屏重排; 底图行同 色域;
  轮盘调前景不连带; 纯色默认节气。
- **v64**: 移除全部 AI 服务; 移除枕风; 拼图网址图标一致; 侧栏拖拽
  按数据序提交。
- **v63**: 七曜七星预览; 移除九州; 节气滑块 ANR 加固; 前景色应用/网址
  分开; 网址描述英译中。
- **v62**: 删除四段碎裂动画; 轮盘转动过渡渐变; 挼一下比例重采样;
  精简网址; 获取前景矢量恒染墨; 小窗划动作用域恒定。
- **v61**: 前景回 v36 页色盘占比; 行列最大 4; 侧栏按列数拉伸; 节气盘底重制。
- **v60**: 图标绘制回 v36; 前景占比只缩前景; 竖屏侧栏设定面板回归。
- **v59**: 小窗优先; 侧栏设定面板贴列表侧边; 添加窗竖长; 获取前景恢复。
- **v58**: 九州归一; 节气盘底刻名换节气名; 页签权重均分 + 加号入栏。
- **v57**: 转动轮盘逐刻更换节气; 轮盘主题属「刻度」栏; 横屏侧栏视口钳制。

