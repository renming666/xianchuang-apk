# 舷窗 (XianChuang)

Android 轻量悬浮面板应用 —— 以「助手应用 / 快捷设置磁贴 / 桌面图标」三种入口
拉起一块自绘面板, 集应用分页排版、图标形状/风格/纹路自绘、轮盘引擎、网页
快捷方式、OpenAI 兼容 AI 接口 (网址描述生成 / 文本选择 AI 打开)、主题属
(色域/底色/底图/分野) 等能力。

- 包名: `com.xianchuang`
- 当前版本: **v47** (versionCode 47, versionName "v47")
- 技术形态: 纯 Java 单包, 零第三方依赖 (无 androidx / 无 Gradle 插件 /
  无第三方 HTTP 或 JSON 库), 直接以 Android build-tools 工具链构建,
  APK 约 0.97 MB (九枚 FLAC 音效 + 无内置字体)
- 最低系统: Android 7.0 (API 24), 目标 API 33

## 目录结构

```
源码_v47/
├── AndroidManifest.xml        清单 (LAUNCHER/ASSIST + QS 磁贴 + 文本选择单入口)
│                              ├ .PanelActivity   主面板 (singleTask)
│                              └ .AiOpenActivity  透明浮层 → "舷窗—识别"
├── java/com/xianchuang/       全部源码 (29 个 .java)
│   ├── PanelActivity.java     主面板宿主 (悬浮窗/侧栏/分页/文本导入/横屏重排/首启迁移)
│   ├── AppGridView.java       应用列表网格 (恒定行高/拖拽让位/选项窗口 + 图标库)
│   ├── AppRepo.java           应用仓库 (图标合成/快捷方式/备份/描述抓取/常用栏过滤)
│   ├── AiKit.java             AI 接口: OpenAI 兼容 chat/completions + /models + 语义链多候选
│   ├── AiOpenActivity.java    文本选择 "舷窗—识别": 链接→导入 / 文字→语义展开→多候选弹窗
│   ├── Prefs.java             设定存取 (分引擎槽; libFavs 常用登记; migrateV45 字体迁移)
│   ├── SettingsSheet.java     设定面板 (布局/美化/繁项; 左侧竖排页签栏常驻; 引擎/字体/AI/备份)
│   ├── PageStrip.java         分页栏 (页签胶囊/拖动换序/笔符号; 页签挂全局字体)
│   ├── PanelRoot.java         面板停靠 (底部/侧栏/轮盘沉底满尺寸; 行列转置; 横屏 25%)
│   ├── EngineViews.java       轮盘引擎视图 (盘面/缠圈/图标与面板同口径/两段式图标档/沉底)
│   ├── Palette.java           调色中枢 (long 口径颜色解析/壁纸取色/深浅调制)
│   ├── StyleKit.java          形状/风格/纹路绘制套件
│   ├── CityKit.java           九州地形底图 (程序化山川湖泽 + 盘底绘制 + 路径 6 式本色)
│   ├── FontKit.java           全局字体 (系统/黑体/宋体/等宽/自设; applyTree)
│   ├── MsLib.java             图标库 (Material Symbols + mdi 品牌源, 离线缓存)
│   ├── IconZh.java            图标名中文词典 (键归一化 + 词元拼接)
│   ├── Sfx.java               九枚 FLAC 音效 (MediaCodec 解 PCM + AudioTrack 播放)
│   └── ...                    其余: AddPanel/DecorEngine/Freeform/SvgKit/Widgets 等
├── res/values/themes.xml      Theme.Xianchuang (透明全屏) + Theme.Xianchuang.Invisible (AI 浮层)
├── res/                       图标 (自适应五密度) / values (strings/colors)
├── assets/sfx/                古筝九音 t1..t9.flac
├── build_xianchuang_v47.sh    构建脚本 (aapt2→ecj→d8→打包→zipalign→apksigner + 终检)
├── 更新说明_v47.txt           本版更新明细
└── README.md                  本文件
```

## 构建步骤

不依赖 Gradle, 直接用 build-tools 工具链 (脚本自动完成
aapt2 → ecj → d8 → 打包 → zipalign → apksigner 全流程):

```bash
# 1) 准备依赖
#    - Android build-tools 34 (aapt2/d8/zipalign/apksigner/dexdump)
#    - ecj.jar (Eclipse 编译器, 放任意目录)
#    - android.jar (API 34, 来自 platforms/android-34)
#    - JDK 8+
# 2) 自建签名证书 (仓库不携带 keystore):
keytool -genkeypair -v -keystore xianchuang.keystore \
    -alias xianchuang -keyalg RSA -keysize 2048 -validity 10000

# 3) 构建前按需修改脚本头部的路径变量:
#    T  = 工具目录 (含 bt34/android-14/ 与 ecj.jar、xianchuang.keystore)
#    AJ = android.jar 路径
#    SRC / DEST / NAME = 源码目录 / 产物目录 / 产物名
#    脚本内 apksigner 的 --ks-pass / --ks-key-alias 改成你自建证书的口令与别名
bash build_xianchuang_v47.sh

# 产物: $DEST/舷窗_v47.apk (脚本自带 符号表/档名/清单/音效 终检)
```

> 想用 Android Studio / Gradle: `AndroidManifest.xml` + `res/` + `assets/`
> + `java/` 就是标准结构, 新建 Empty 项目后把四者覆盖进去即可 (无需改包名)。

## v47 专属设定

- **全屏无黑边**: 窗口取消 backgroundDim 压暗与面板外黑色蒙版, 根布局
  不再按状态栏 inset 顶推 (内容铺到屏幕物理边缘); 状态栏/导航栏区域
  透出底层壁纸;
- **轮盘 · 设定面板**: 面板展开到上部 62%, 下部 38% 留给满尺寸沉底轮盘;
  轮盘视图恒满高, 沉底只移动盘心、半径不缩, 盘底贴屏幕下缘;
- **形状栏**: 网页/书签图标走 页色底板 + 前景 合成, 快捷方式底板按明暗
  对比调色, 应用图标垫页色底板 —— 方圆等形状对网页/快捷方式/基础应用
  均可见; 用户自备透明图片仍不垫底板;
- **拖拽**: 编辑态拖拽图标不放大; 拖到分页栏不再弹放大镜, 悬停页签
  1.22x 放大 (分页栏自身放大, 行容器不裁切);
- **前景调节**: 仅对已创造前景 (v/t/i) 的项生效; 无前景的基础应用/
  首字牌保持原尺寸;
- **应用菜单**: 名称行左内边距 16dp, 与下层选项对齐。

## AI 接口配置 (v41)

设定面板 → 繁项 → **AI 接口** (字体之下):

| 项 | 说明 |
| --- | --- |
| 接口地址 | OpenAI 兼容 `chat/completions` 的根地址, **填到 `/v1` 为止**, 如 `https://api.openai.com/v1`、`https://api.deepseek.com/v1`、本地中转 `http://10.0.0.2:8080/v1` |
| 密钥 | `Authorization: Bearer <密钥>`; 本地无鉴权中转可留空 |
| 模型 | 手填模型 id, 或点 **获取模型列表** 从 `GET /models` 拉取后点选 (兼作连通测试) |

- 输入即存 (无需保存钮); 密钥只存本机 `SharedPreferences`, **不进备份档**
  (地址与模型照常备份)。
- 用途:
  1. **网址详情 › 网址描述 › AI 分析并生成** —— 抓网页标题/meta/正文摘录,
     生成一句 ≤48 字中文描述, 可修改后确认;
  2. **文本选择菜单 › 舷窗—识别** —— 选中文字含链接先导入舷窗, 泛词按
     语义链展开 (图片→图源/相册/壁纸, 棋→围棋/象棋), AI 可回最多 3 项:
     唯一命中直接打开, 多候选弹窗 (图标+名称) 由用户点选; AI 无命中/失败/
     未配置走本地语义链兜底。
- 网络调用全部在后台线程; 接口报错以 Toast 显示 HTTP 码与响应片段。
- Android 9+ 默认禁止明文 HTTP: 本地中转请用 `https://`, 或自行在清单加
  `networkSecurityConfig` 放行内网地址。

## 文本选择菜单 (单入口: 识别)

长按任意输入框中的文字 → 系统选择弹窗 → **舷窗—识别**:

- **舷窗—识别**: 纯链接 → 导入到当前分页 (弹面板 + Toast, 后台补抓网站
  描述); 有文字语义 → 链接先导入, 泛词语义链展开后 AI 从舷窗各页项
  (名称 + 网站描述) 选出最多 3 项 —— 唯一命中直接打开, 多候选弹窗
  点选; 未配置 / 失败 / 无命中 → 本地语义链兜底 (仍无 → 提示)。
- v46: 「舷窗—搜索」文本选择入口与选项弹窗搜索方框按反馈移除。

## 上传到 GitHub

```bash
cd 源码_v47            # 可先重命名为任意仓库名, 如 xianchuang
git init
git add .
git commit -m "舷窗 v47 (versionCode 47): 轮盘满尺寸沉底 + 拖拽不放大/分页栏放大 + 方圆形状修复 + 前景调节仅前景项 + 菜单对齐"
git branch -M main
git remote add origin https://github.com/<你的用户名>/<仓库名>.git
git push -u origin main
```

## v47 更新要点 (5 项)

- 轮盘: 视图恒满高, 沉底只移盘心不缩半径, 盘底贴屏幕下缘; 设定面板
  展开到上部 62% (下部留满尺寸轮盘), 不再回缩 180dp;
- 拖拽: 幽灵不放大 (去 1.06x); 拖到分页栏不弹放大镜, 悬停页签 1.22x
  放大 (行容器不裁切);
- 形状: 网页/书签图标走 页色底板 + 前景 合成, 快捷方式底板对比调色,
  应用图标垫页色底板 —— 方圆等形状可见; 用户自备透明图片不垫底板;
- 前景调节: 仅对已有 v/t/i 前景的项生效, 无前景项保持原尺寸;
- 应用菜单名称行与下层选项左对齐 (16dp)。

## v46 更新要点 (9 项)

- 全屏显示: 取消窗口 backgroundDim 与面板外黑色蒙版, 根布局不再按
  状态栏 inset 顶推; 状态栏/导航栏不再有黑边覆盖层;
- 形状栏「方圆」等对快捷方式生效 (前景层按当前形状裁形);
- 导入旧备份后在页1添加应用: 不再把初始应用挤到后续页/自动新建页9;
- 毛绒风格渲染增强;
- 设定面板页签栏常驻: 滑动不再隐藏; 切换三页签取消选中指针;
- 取消「舷窗—搜索」文本选择入口与选项弹窗搜索功能;
- 轮盘引擎设定面板全幅展开, 轮盘沉底隐藏;
- 轮盘引擎明度调节修复 (盘底含九州地形随明度淡出);
- 比例属图标滑杆面板/轮盘整体再调大约 8..10%。

## v45 更新要点 (12 项)

- 删掉字体预设 奶酪 (内置字体文件移除; v43/v44 选 奶酪 的回落系统字体,
  自设字体索引一次性 -1);
- 音效资产 WAV → FLAC (九枚 t1..t9.flac, 体积减半); Sfx 改
  MediaExtractor+MediaCodec 解 16bit PCM + AudioTrack 静态缓冲播放;
- 轮盘引擎开设定面板: 轮盘纵向下移到屏幕最下层 (盘底贴下缘);
- 管道样式 关隘 改名 路径; 链环补上可见路径;
- 明度属·面板 滑到最左: 背景/盘底淡出, 应用图标与路径保持满不透明;
- 设定面板滑动停止: 三页签栏回到左侧栏竖排 + 圆角线框;
- 应用菜单「获取前景」= 整个应用图标原样作前景 (不再 SVG 描摹);
- 网址详情 修改名称 移到 网址描述 之上;
- 横屏: 侧栏 25% 屏宽; 底部面板厚度同为 25% 屏宽;
- 编辑态拖拽图标不再上下晃动 (只保留轻微放大);
- 详见 更新说明_v45.txt。

历史版本 (v26—v46) 的行为与说明见各轮发布附带的 更新说明_vXX.txt。
