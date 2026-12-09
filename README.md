# 舷窗 (XianChuang)

Android 轻量悬浮面板应用 —— 以「助手应用 / 快捷设置磁贴 / 桌面图标 / 文本选择菜单」
四种入口拉起一块自绘面板, 集应用分页排版、图标形状/风格/纹路自绘、轮盘引擎、
网页快捷方式、主题属 (色域/底色/底图/分野) 等能力。
<img width="1080" height="909" alt="60581" src="https://github.com/user-attachments/assets/cd05da61-09c5-4565-a3b0-687992b02e66" />
<img width="806" height="1104" alt="60582" src="https://github.com/user-attachments/assets/8d619e9e-d341-474b-98b1-a66bb556ef95" />
<img width="989" height="1146" alt="60583" src="https://github.com/user-attachments/assets/b8099164-fed9-4e34-9575-c90a97874ed5" />
- 包名: `com.xianchuang`
- 当前版本: **v74** (versionCode 74, versionName "v74")
- 技术形态: Java + Kotlin 混编单包 (30 个 .java + 1 个 .kt, Kotlin 迁移
  第一批叶子类已落地), 零第三方依赖 (无 androidx / 无 Gradle 插件 /
  无第三方 HTTP 或 JSON 库; kotlin-stdlib 为唯一随包运行库), 直接以
  Android build-tools 工具链构建, APK 约 1.75 MB (stdlib 入包 +
  音效 FLAC + 节气 assets 底图 24 枚)
- 最低系统: Android 7.0 (API 24), 目标 API 33
- 签名: v3—v67/v69/v70/v71/v72/v73 同一 xianchuang 原证书 (SHA-256
  b6b5f071...); 转Kotlin对话 的 v68 用了新证书 (caa7e049...), 与本包不同签

## 目录结构

```
源码_v74/
├── AndroidManifest.xml        清单 (LAUNCHER/ASSIST + QS 磁贴 + PROCESS_TEXT)
│                              └ .PanelActivity   主面板 (singleTask)
├── java/com/xianchuang/       全部源码 (30 个 .java + 1 个 .kt)
│   ├── LangKit.java           整包文本翻译 (v74; 中/日/英三语词典 + 模板;
│   │                          繁项·翻译属驱动, 未命词回落中文)
│   ├── PanelActivity.java     主面板宿主 (悬浮窗/侧栏/分页/文本导入/横屏重排;
│   │                          v72 横屏轮盘贴右 + 设定面板在左)
│   ├── AppGridView.java       应用列表网格 (恒定行高/拖拽让位/选项窗口;
│   │                          v72 各页滚动位置记忆; v74 视口整行取整)
│   ├── VerticalLabel.kt       竖排文字名牌 (v68 由内部类迁为 Kotlin;
│   │                          v70 恢复整串垂直居中 —— v66 居中公式)
│   ├── EngineViews.java       轮盘引擎视图 (盘面/缠圈/图标; 逐刻节气;
│   │                          v73 刻度触感反馈; v74 文字挂全局字体)
│   ├── SettingsSheet.java     设定面板 (布局/美化/繁项; v72 滑杆防抖 +
│   │                          翻译属; v74 翻译属驱动整包语言)
│   ├── StyleKit.java          形状/风格/纹路绘制套件 (18 式形状;
│   │                          v73 琉璃改液态玻璃穿透底图)
│   ├── AppRepo.java           应用仓库 (图标合成/快捷方式/备份/描述抓取;
│   │                          v72 翻译属接入; 备份剔除自设字体)
│   ├── Prefs.java             设定存取 (分引擎槽; 页/刻节气覆写; 形状 18 式;
│   │                          翻译属语言档 descLang)
│   ├── Palette.java           调色中枢 (v74 弹窗亮暗严格按系统)
│   ├── PageStrip.java         分页栏 (页签胶囊/拖动换序; 权重均分;
│   │                          v74 字号调大)
│   ├── PanelRoot.java         面板停靠 (底部/侧栏/轮盘; 行列转置; 横屏;
│   │                          v74 应用列表视口整行取整)
│   ├── AddPanel.java          添加窗口 (应用/快捷方式/网页; v72 多选;
│   │                          v74 亮暗恒跟随系统)
│   ├── SvgKit.java            SVG 解析/描摹/绘制
│   ├── TermArt.java           节气盘底 (assets/term 异步解码; v74 节气名
│   │                          经 LangKit 按语言出文)
│   ├── Sfx.java               九枚音效 (assets FLAC 解码 + 音名按语言出文)
│   ├── CityKit.java           九州地形底图 (程序化; 管道十式含自然风物四式)
│   ├── FontKit.java           全局字体 (系统/黑体/宋体/等宽/自设;
│   │                          v74 页签栏/轮盘/弹窗全量挂字体)
│   ├── MsLib.java             图标库目录 (Material Symbols 14 类)
│   ├── LucideLib.java         卢西德全库分类表 (2271 枚 / 15 类)
│   ├── IconZh.java            图标名中文词典
│   └── ...                    其余: DecorEngine/Freeform/Widgets 等
├── res/values/themes.xml      Theme.Xianchuang (透明全屏)
├── res/                       图标 (自适应五密度) / values (strings/colors)
├── assets/sfx/                古筝九音 t1..t9.flac (v69 回退恢复)
├── assets/term/               二十四节气盘底 01..24.webp (v73 恢复, v55 版图)
├── build_xianchuang_v74.sh    构建脚本 (aapt2→kotlinc→ecj→d8→打包→zipalign
│                              →apksigner + 终检)
├── 更新说明_v74.txt           本版更新明细
└── README_v74.md              本文件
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
bash build_xianchuang_v74.sh

# 产物: $DEST/舷窗_v74.apk (脚本自带 符号表/档名/清单/Kotlin混编 终检)
```

> 想用 Android Studio / Gradle: `AndroidManifest.xml` + `res/` +
> `assets/` + `java/` 就是标准结构 (含 .kt), 新建 Empty 项目后把四者
> 覆盖进去即可 (无需改包名; Gradle 会自动处理 Kotlin 源集)。

## v74 专属设定

- **整包文本翻译**: 繁项·翻译属 = 应用语言 (中文/日文/英文), 全部
  界面文本 (设定面板/弹窗/提示/轮盘刻名/节气名/图标库分类/添加
  窗口) 经 LangKit 词典出文, 切换即时生效; 拼接句按语言模板重排;
  日文节气用和名, 英文用英译名;
- **应用列表无遮挡**: 视口按 整行数 x 行高 取整, 停稳后顶/底缘恒
  整行 (半行裁切 = "顶栏/底栏" 观感的终解);
- **弹窗严格按手机亮/暗**: 底色/标题/正文/按钮/输入框全部按系统
  亮暗统一取色 (HyperOS 弹窗主题脱节的根治), 添加面板恒跟随系统;
- **字体全局生效**: 页签栏/轮盘文字/全部弹窗挂全局字体, 自设字体
  在设定三面板与所有弹层全部生效;
- **分页栏字号调大**: 页签 12→14sp (9 页 10.5→12sp)。

## v73 及更早的保持项

- 节气 assets 底图回归 / 轮盘刻度触感反馈 / 琉璃液态玻璃穿透底图 /
  节气滑块中文显示 (v73 四项);
- 管道旋转暂隐 / 切页滚动记忆 / 应用多选 / 面板滑杆防抖+SmearMask
  缓存 / 页签无外框 / 刻名恢复 / 横屏轮盘贴右 / 网页只留网址 /
  管道十式 (竹子复原 + 藤蔓溪流山石芦苇) / 中心 "+" 暂隐 /
  拼图行首平左行末平右 (v72 十三项);
- 轮盘旋转图标暂隐 / 移除动画无米字线 / 瓦当去外圈 (v71);
- 竖排名牌整串垂直居中 (v70) / 音效 FLAC 回退 (v69) / 拖拽格命中
  (v67) / 文本选择菜单「舷窗」/ 备份去自设字体;
- Kotlin 迁移保持第一批 (VerticalLabel.kt), v74 不新增批次。

## 关于整包翻译 (v74)

- 词典: LangKit 三个 static 块, 约 430 组 m(中文, 日文, 英文) 词条;
  查不到的词回落中文 (零风险);
- 接线口径: UI 字面量包 t() / 拼接句用 f() 模板 / 名称数组在读取点
  出文; 静态名称表 (形状/纹路/风格/管道/音效/宿名) 本体不译;
- 不译的数据: 色名解析表 / 图标库条目名 (数千条) / 应用名 / 网址名 /
  已存自定义页名 (新建分页默认页名随语言);
- 语言档: Prefs.descLang (0 中文 / 1 日文 / 2 英文), 繁项·翻译属
  三枚芯片切换, 即时重建生效。

## 关于资产与内存

- **节气盘底**: assets/term 24 枚 webp (v55 版图), TermArt 真 LRU
  6 张 720x720 驻留约 12MB (逐出靠 GC), 主线程零解码;
- **音效**: FLAC 资产 (约 0.45MB), 播放时解码为 PCM 缓存;
- **琉璃图标**: 62% 透明度恒定, 玻璃光效全部程序化绘制;
- **翻译词典**: 进程内常驻两张 HashMap (约几百 KB), 查表 O(1)。

## 关于 Kotlin 迁移

迁移已启动: 阶段一 (kotlinc 混编链路) 与第一批叶子类 (VerticalLabel)
已落地; v74 只改 Java 侧行为, 不新增迁移批次。存量约 2.4 万行 /
30 个 Java 文件, 后续按 批次① Kit 工具层 → ② AppRepo/Prefs 数据层 →
③ 自绘 View 层 → ④ 杂项 → ⑤ PanelActivity 推进; 每批次保持可构建、
可覆盖安装、可回归。

## 上传到 GitHub

```bash
cd 源码_v74            # 可先重命名为任意仓库名, 如 xianchuang
git init
git add .
git commit -m "舷窗 v74 (versionCode 74): 整包文本翻译 (中/日/英) / 应用列表视口整行取整无遮挡 / 弹窗严格按系统亮暗 / 字体全局生效 / 分页栏字号调大"
git branch -M main
git remote add origin <你的仓库地址>
git push -u origin main
```

## 更新历史 (要点)

- **v74**: 繁项·翻译属升级为整包文本翻译 (新增 LangKit 中/日/英词典
  约 430 组词条, 全部 UI 字面量 t() 出文 + 拼接句 f() 模板重排, 节气名
  日文和名/英文译名, 切换即时生效); 应用列表视口整行取整 (顶/底缘恒
  整行, 半行裁切 "顶栏/底栏" 观感终解); 全部弹窗严格按手机亮/暗
  (底色/标题/正文/按钮统一取色, 添加面板恒跟随系统); 字体全局生效
  (页签栏/轮盘/弹窗挂 FontKit); 分页栏字号调大 (12→14sp)。
- **v73**: 二十四节气取消程序化绘制, 恢复 assets/term 24 枚底图
  (TermArt 回归异步解码管线); 轮盘转到对应刻度添加触感反馈 (拖转
  过刻轻震 + 吸附落位轻震); 琉璃风格改液态玻璃 (本体 62% 透明,
  盘底/页底穿透可见, 叠玻璃雾/涡纹/高光/光斑/折射双环); 节气滑块
  回退「中文 · English」对照 (英文翻译指繁项·翻译属, v72 已交付)。
- **v72**: 轮盘旋转时管道随图标暂隐; 应用列表顶栏切页不回顶 (各页
  记忆滚动位); 添加窗口应用页多选一次加入; 设定面板滑杆重建防抖 +
  SmearMask 缓存提速; 取消页签栏四圆角外的边框线; 轮盘刻度栏恢复
  刻名/节气名并修复节气滑块; 横屏开设定面板轮盘贴右、面板在左;
  网页添加窗口只留网址; 管道新增藤蔓/溪流/山石/芦苇四式; 二十四
  节气英文名; 繁项·翻译属 (中文/日文/英文); 轮盘旋转中心 "+"
  暂隐; 拼图按行实有项数咬合。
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
  绘制, 移除 assets/term (v73 已恢复); 图标库常用栏显示图标名。
- **v65**: 备份剔除自设字体; 竖屏侧栏切横屏重排; 底图行同 色域;
  轮盘调前景不连带; 纯色默认节气。
- **v64**: 移除全部 AI 服务; 移除枕风; 拼图网址图标一致; 侧栏拖拽
  按数据序提交。
- **v63**: 七曜七星预览; 移除九州; 节气滑块 ANR 加固; 前景色应用/网址
  分开; 网址描述英译中。
- **v62**: 删除四段碎裂动画; 轮盘转动过渡渐变; 挌一下比例重采样;
  精简网址; 获取前景矢量恒染墨; 小窗划动作用域恒定。
- **v61**: 前景回 v36 页色盘占比; 行列最大 4; 侧栏按列数拉伸; 节气盘底重制。
- **v60**: 图标绘制回 v36; 前景占比只缩前景; 竖屏侧栏设定面板回归。
- **v59**: 小窗优先; 侧栏设定面板贴列表侧边; 添加窗竖长; 获取前景恢复。
- **v58**: 九州归一; 节气盘底刻名换节气名; 页签权重均分 + 加号入栏。
- **v57**: 转动轮盘逐刻更换节气; 轮盘主题属「刻度」栏; 横屏侧栏视口钳制。