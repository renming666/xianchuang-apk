package com.xianchuang;

import java.util.HashMap;

/**
 * 整包文本翻译 (v74): 繁项·翻译属 (中文/日文/英文, Prefs.descLang) 现在驱动
 * 整个应用的界面文本 —— 所有 UI 字面量经 LangKit.t() 出文 (词典查不到时
 * 回落中文原文), 拼接句经 LangKit.f() 按语言模板重排。
 *
 * - 词典键 = 中文原文字面量; 值 = 日文/英文译文;
 * - 数据类文本不译: 色名解析表 (Palette.equals 键)、IconZh 图标名库、
 *   应用名/网页名/自定义页名等用户数据、快捷方式协议前缀;
 * - 语言选择芯片显示各语言自称 (中文/日本語/English), 不随语言切换;
 * - 切换语言后: 设定面板重建、主面板 refreshModel、弹窗即时按新语言出文;
 * - 节气名 (TermArt.NAMES) 同走 t() —— 日文用和名 (啓蟄/穀雨/処暑/小満),
 *   英文用 NAMES_EN 同款译名。
 */
public final class LangKit {

    private static final HashMap<String, String> JA = new HashMap<String, String>();
    private static final HashMap<String, String> EN = new HashMap<String, String>();

    private LangKit() {
    }

    private static void m(String zh, String ja, String en) {
        if (zh != null) {
            if (ja != null) {
                JA.put(zh, ja);
            }
            if (en != null) {
                EN.put(zh, en);
            }
        }
    }

    static {
        // ---------- 通用按钮/动词 ----------
        m("取消", "キャンセル", "Cancel");
        m("确定", "OK", "OK");
        m("确认", "確認", "Confirm");
        m("关闭", "閉じる", "Close");
        m("添加", "追加", "Add");
        m("删除", "削除", "Delete");
        m("清除", "クリア", "Clear");
        m("复制", "コピー", "Copy");
        m("复制失败", "コピー失敗", "Copy failed");
        m("搜索", "検索", "Search");
        m("重设", "リセット", "Reset");
        m("改名", "名前を変更", "Rename");
        m("修改名称", "名前を変更", "Rename");
        m("应用", "アプリ", "Apps");
        m("网页", "ウェブ", "Web");
        m("快捷方式", "ショートカット", "Shortcuts");
        m("设置", "設定", "Settings");
        m("设定", "設定", "Setup");
        m("系统", "システム", "System");
        m("网站", "サイト", "Site");
        m("浏览器", "ブラウザ", "Browser");
        m("打开失败", "開けませんでした", "Open failed");
        m("设置失败", "設定失敗", "Set failed");
        m("常用", "よく使う", "Frequent");
        m("全部", "すべて", "All");
        m("不显示", "表示しない", "Hidden");
        m("删除分页", "ページを削除", "Delete page");
        m("添加到本页", "このページに追加", "Add to this page");
        m("从列表移除", "リストから削除", "Remove from list");
        m("新建快捷方式", "ショートカットを新規作成", "New shortcut");
        m("创建快捷方式", "ショートカットを作成", "Create shortcut");
        m("系统选择器创建快捷方式", "システム選択肢でショートカット作成",
                "Create via system picker");
        m("无法打开创建快捷方式入口", "ショートカット作成入口を開けません",
                "Can't open shortcut creator");
        m("无法打开该快捷方式", "このショートカットを開けません",
                "Can't open shortcut");
        m("该快捷方式无法加入", "このショートカットは追加できません",
                "Can't add this shortcut");
        m("快捷方式数据为空", "ショートカットデータが空です",
                "Shortcut data empty");
        m("无法打开页编辑", "ページ編集を開けません", "Can't open page editor");

        // ---------- 三个系统应用类预设 (面板预设应用名) ----------
        m("电话", "電話", "Phone");
        m("拨号", "ダイヤル", "Dial");
        m("信息", "メッセージ", "Messages");
        m("短信", "SMS", "SMS");
        m("消息", "メッセージ", "Messaging");
        m("相机", "カメラ", "Camera");
        m("摄像", "録画", "Camcorder");
        m("时钟", "時計", "Clock");
        m("闹钟", "アラーム", "Alarm");
        m("日历", "カレンダー", "Calendar");
        m("相册", "アルバム", "Album");
        m("图库", "ギャラリー", "Gallery");
        m("照片", "写真", "Photos");

        // ---------- 侧栏/属名/段名 ----------
        m("布局", "レイアウト", "Layout");
        m("美化", "美化", "Beauty");
        m("繁项", "詳細", "Advanced");
        m("引擎", "エンジン", "Engine");
        m("面板", "パネル", "Panel");
        m("图标", "アイコン", "Icon");
        m("前景", "前景", "Foreground");
        m("名称", "名前", "Name");
        m("内圈", "内周", "Inner");
        m("外圈", "外周", "Outer");
        m("比例", "比率", "Ratio");
        m("居下", "下", "Bottom");
        m("居左", "左", "Left");
        m("居右", "右", "Right");
        m("主页", "ホーム", "Home");
        m("方位", "方位", "Position");
        m("刻数", "目盛数", "Ticks");
        m("行列", "行・列", "Rows·Cols");
        m("样式", "スタイル", "Style");
        m("明度", "明度", "Brightness");
        m("全局", "全体", "Global");
        m("刻度", "目盛", "Ticks");
        m("色域", "色域", "Color area");
        m("纯色", "単色", "Solid");
        m("底色", "ベース色", "Base");
        m("底图", "背景画像", "Backdrop");
        m("分野", "分野", "Gradient");
        m("主题", "テーマ", "Theme");
        m("节气", "節気", "Terms");
        m("点缀", "アクセント", "Accents");
        m("风格", "スタイル", "Style");
        m("形状", "形状", "Shape");
        m("管道", "配管", "Pipes");
        m("纹路", "文様", "Pattern");
        m("字体", "フォント", "Font");
        m("颜色", "色", "Color");
        m("分页", "ページ", "Pages");
        m("备份", "バックアップ", "Backup");
        m("恢复", "復元", "Restore");
        m("翻译", "翻訳", "Language");
        m("渐变色", "グラデーション", "Gradient");
        m("壁纸色", "壁紙色", "Wallpaper");
        m("自定义颜色", "カスタムカラー", "Custom color");
        m("自设", "カスタム", "Custom");
        m("自设…", "カスタム…", "Custom…");
        m("随机一色", "ランダム一色", "Random color");
        m("粘贴导入", "貼り付けで読込", "Paste import");
        m("导入新字体", "フォントを追加", "Import font");
        m("扁平—颗粒", "フラット〜グレイン", "Flat—Grain");

        // ---------- 字体档 ----------
        m("黑体", "ゴシック", "Sans");
        m("宋体", "明朝", "Serif");
        m("等宽", "等幅", "Mono");

        // ---------- 形状 18 式 ----------
        m("圆盘", "円盤", "Disc");
        m("月门", "月門", "Moon");
        m("圭锥", "圭錐", "Cone");
        m("卷轴", "巻物", "Scroll");
        m("星辰", "星辰", "Star");
        m("香菱", "菱", "Gourd");
        m("珑方", "珑方", "Lobed");
        m("蜂巢", "ハニカム", "Comb");
        m("四瓣", "四弁", "Quatre");
        m("千瓣", "千弁", "Petals");
        m("云朵", "雲", "Cloud");
        m("桃符", "桃符", "Charm");
        m("浮梦", "浮夢", "Dream");
        m("纸鸢", "凧", "Kite");
        m("折扇", "扇子", "Fan");
        m("灯笼", "提灯", "Lantern");
        m("拼图", "ジグソー", "Jigsaw");

        // ---------- 纹路 14 式 ----------
        m("无", "無", "None");
        m("云雷", "雲雷", "Thunder");
        m("祥云", "祥雲", "Cloud");
        m("蟠螭", "蟠螭", "Chi");
        m("环带", "環帯", "Band");
        m("蒲", "蒲", "Rush");
        m("象", "象", "Elephant");
        m("蟠虺", "蟠虺", "Hui");
        m("凤鸟", "鳳鳥", "Phoenix");
        m("饕殄", "饕餮", "Taotie");
        m("垂鳞", "垂鱗", "Scale");
        m("席", "席", "Mat");
        m("夔龙", "夔龍", "Kui");
        m("曲水", "曲水", "Ripple");

        // ---------- 风格 10 式 ----------
        m("扁平", "フラット", "Flat");
        m("描边", "アウトライン", "Outline");
        m("雕刻", "彫刻", "Carved");
        m("琉璃", "瑠璃", "Glazed");
        m("霓虹", "ネオン", "Neon");
        m("像素", "ピクセル", "Pixel");
        m("颗粒", "グレイン", "Grain");
        m("手绘", "手描き", "Sketch");
        m("凝霜", "凝霜", "Rime");
        m("雾凇", "霧氷", "Hoarfrost");

        // ---------- 管道 10 式 ----------
        m("路径", "経路", "Path");
        m("竹子", "竹", "Bamboo");
        m("铁轨", "レール", "Rails");
        m("链环", "鎖環", "Chain");
        m("珠链", "珠環", "Beads");
        m("虚线", "破線", "Dashed");
        m("藤蔓", "蔦", "Vine");
        m("溪流", "渓流", "Stream");
        m("山石", "山石", "Rocks");
        m("芦苇", "葦", "Reeds");

        // ---------- 音效 9 式 ----------
        m("翻阅书卷", "書巻をめくる", "Page");
        m("轱辘滚滚", "車輪ころころ", "Roll");
        m("竹林轻拂", "竹林そよ風", "Breeze");
        m("风落山谷", "谷渡る風", "Valley");
        m("鸟鸣啾啾", "鳥のさえずり", "Birdsong");
        m("水止波平", "水静かに波立たず", "Still");
        m("鲸落", "鯨落ち", "Whale");
        m("泉滴石上", "泉石を滴る", "Drip");
        m("水花", "水飛沫", "Splash");

        // ---------- 四象 (v77: 替代七曜) ----------
        m("朱雀", "朱雀", "Vermilion");
        m("玄武", "玄武", "Tortoise");
        m("青龙", "青龍", "Azure");
        m("白虎", "白虎", "Tiger");
        m("应用详情", "アプリ情報", "App details");
        m("无法打开应用详情", "アプリ情報を開けません", "Can't open details");

        // ---------- 方位 (地图底图锚点) ----------
        m("东", "東", "E");
        m("南", "南", "S");
        m("西", "西", "W");
        m("北", "北", "N");
        m("中", "中", "C");
        m("东南", "南東", "SE");
        m("东北", "北東", "NE");
        m("西南", "南西", "SW");
        m("西北", "北西", "NW");

        // ---------- 二十八宿 (点缀) ----------
        m("角", "角", "Jiao");
        m("亢", "亢", "Kang");
        m("氐", "氐", "Di");
        m("房", "房", "Fang");
        m("心", "心", "Xin");
        m("尾", "尾", "Wei");
        m("箕", "箕", "Ji");
        m("斗", "斗", "Dou");
        m("牛", "牛", "Niu");
        m("女", "女", "Nü");
        m("虚", "虚", "Xu");
        m("危", "危", "Wei");
        m("室", "室", "Shi");
        m("壁", "壁", "Bi");
        m("奎", "奎", "Kui");
        m("娄", "婁", "Lou");
        m("胃", "胃", "Wei");
        m("昴", "昴", "Mao");
        m("毕", "畢", "Bi");
        m("觜", "觜", "Zi");
        m("参", "参", "Shen");
        m("井", "井", "Jing");
        m("鬼", "鬼", "Gui");
        m("柳", "柳", "Liu");
        m("星", "星", "Xing");
        m("张", "張", "Zhang");
        m("翼", "翼", "Yi");
        m("轸", "軫", "Zhen");

        // ---------- 二十四节气 (TermArt.nameOf 经 t() 出文) ----------
        m("立春", "立春", "Beginning of Spring");
        m("雨水", "雨水", "Rain Water");
        m("惊蛰", "啓蟄", "Awakening of Insects");
        m("春分", "春分", "Spring Equinox");
        m("清明", "清明", "Pure Brightness");
        m("谷雨", "穀雨", "Grain Rain");
        m("立夏", "立夏", "Beginning of Summer");
        m("小满", "小満", "Grain Buds");
        m("芒种", "芒種", "Grain in Ear");
        m("夏至", "夏至", "Summer Solstice");
        m("小暑", "小暑", "Minor Heat");
        m("大暑", "大暑", "Major Heat");
        m("立秋", "立秋", "Beginning of Autumn");
        m("处暑", "処暑", "End of Heat");
        m("白露", "白露", "White Dew");
        m("秋分", "秋分", "Autumn Equinox");
        m("寒露", "寒露", "Cold Dew");
        m("霜降", "霜降", "Frost's Descent");
        m("立冬", "立冬", "Beginning of Winter");
        m("小雪", "小雪", "Minor Snow");
        m("大雪", "大雪", "Major Snow");
        m("冬至", "冬至", "Winter Solstice");
        m("小寒", "小寒", "Minor Cold");
        m("大寒", "大寒", "Major Cold");
    }

    static {
        // ---------- 应用网格 / 菜单 ----------
        m("列表为空", "リストが空です", "List is empty");
        m("未读取到应用", "アプリを取得できませんでした", "No apps loaded");
        m("未读取到应用 (点 + 添加)", "アプリ未取得（+ で追加）",
                "No apps (tap + to add)");
        m("页项 ", "ページ項目 ", "Items ");
        m(" 条 · 解析 ", " 件・解析 ", " parsed ");
        m(" 条 · 应用 ", " 件・アプリ ", " apps ");
        m(" 个 · ", " 個・", " · ");
        m(" / 共 ", " / 計 ", " / of ");
        m("已显示 ", "表示済み ", "Shown ");
        m("已显示全部 ", "すべて表示済み ", "Shown all ");
        m(" 枚", " 枚", " icons");
        m(" 枚 · 上滑或点此继续加载",
                " 枚・上へスワイプかタップで続きを読み込み",
                " · swipe up or tap to load more");
        m("整理中…", "整理中…", "Tidying…");
        m("搜索中…", "検索中…", "Searching…");
        m("没有匹配的图标", "一致するアイコンがありません", "No matching icons");
        m("全库加载中", "ライブラリ読込中", "Loading library…");
        m("图标库加载中", "アイコンライブラリ読込中", "Loading icons…");
        m("图标库加载失败 (", "アイコンライブラリ読込失敗（",
                "Icon library load failed (");
        m("搜索失败 (", "検索失敗（", "Search failed (");
        m("源站 ", "配信元 ", "Origin ");
        m("源站拒绝 (403)", "配信元に拒否されました (403)", "Origin denied (403)");
        m("源站故障 (", "配信元障害（", "Origin error (");
        m("连接超时", "接続タイムアウト", "Connection timed out");
        m("域名不可达", "ドメイン到達不可", "Domain unreachable");
        m("网络不可用", "ネットワーク利用不可", "Network unavailable");
        m("关键词 (如 主页 / 星标 / 猫)", "キーワード（例: ホーム／星印／猫）",
                "Keyword (e.g. home / star / cat)");
        m("输入关键词后点搜索 (或按回车)",
                "キーワードを入力して検索（Enter でも可）",
                "Type a keyword, then search (or press Enter)");
        m("卢西德 Lucide", "ルシード Lucide", "Lucide");
        m("谷歌 Material", "マテリアル Material", "Google Material");
        m("只显前 320 枚", "最初の 320 枚のみ表示", "First 320 only");
        m("还没有常用图标 —— 在应用列表项的 选择前景 里选过一次, 这里就会收集",
                "よく使うアイコンはまだありません ― アプリ項目の「前景を選択」で一度選ぶとここに集まります",
                "No frequent icons yet — pick one via Foreground and it lands here");
        m("留空 = 只显图标", "空欄＝アイコンのみ表示", "Empty = icon only");

        // ---------- 前景 / 图标库 ----------
        m("选择前景", "前景を選択", "Pick foreground");
        m("选择前景 · 图标库", "前景を選択・アイコンライブラリ",
                "Foreground · Icon library");
        m("清除前景", "前景をクリア", "Clear foreground");
        m("获取前景", "前景を取得", "Fetch foreground");
        m("已设为前景", "前景に設定しました", "Set as foreground");
        m("已设为自设底图", "カスタム背景に設定しました", "Set as custom backdrop");
        m("文本前景", "テキスト前景", "Text foreground");
        m("文本前景 · 输入文本", "テキスト前景・入力", "Text fg · Input");
        m("文本前景 · 选择字体", "テキスト前景・フォント選択", "Text fg · Font");
        m("获取失败: 地址不可用或格式不支持",
                "取得失敗: アドレスが無効か非対応形式です",
                "Fetch failed: bad address or format");
        m("本地图片 (相册/文件选图作前景)",
                "ローカル画像（アルバム/ファイルから前景に）",
                "Local image (album/files)");
        m("图片无法读取", "画像を読み取れません", "Can't read image");
        m("图片无法识别为前景", "画像を前景として認識できません",
                "Image not usable as foreground");
        m("图片读取失败: ", "画像読取失敗: ", "Image read failed: ");
        m("无法打开文件选择器", "ファイル選択ツールを開けません",
                "Can't open file picker");
        m("该图标无法解析", "このアイコンは解析できません", "Icon unresolvable");
        m("该图标无法转换为矢量", "このアイコンはベクター変換できません",
                "Icon can't be vectorized");
        m("正在转换为矢量前景…", "ベクター前景に変換中…", "Vectorizing…");
        m("正在转换为前景…", "前景に変換中…", "Converting to foreground…");
        m("正在获取云端图标…", "クラウドアイコン取得中…", "Fetching cloud icon…");
        m("已导入并设为文本前景", "読込してテキスト前景に設定しました",
                "Imported and set as text fg");
        m("已导入字体并切换", "フォントを読込して切り替えました",
                "Font imported and applied");
        m("字体文件无法读取", "フォントファイルを読み取れません",
                "Can't read font file");
        m("导入失败", "読込失敗", "Import failed");

        // ---------- 网址 / 描述 ----------
        m("网址详情", "URL 詳細", "URL details");
        m("网址描述", "サイト説明", "Site description");
        m("网址描述 · ", "サイト説明・", "Site description · ");
        m("替换网址", "URL 差し替え", "Replace URL");
        m("请输入网址", "URL を入力してください", "Enter a URL");
        m("网址无法解析", "URL を解析できません", "URL unparseable");
        m("该网址已在列表中", "この URL は既にリスト内です", "URL already listed");
        m("替换失败 (或该网址已在本页)",
                "差し替え失敗（または既にこのページ内）",
                "Replace failed (or already on page)");
        m("已替换网址, 正在识别网站描述",
                "URL を差し替え、サイト説明を認識中",
                "URL replaced, fetching description");
        m("已识别网站描述", "サイト説明を認識しました", "Description fetched");
        m("暂无描述 (可手动填写)", "説明はまだありません（手動入力可）",
                "No description yet (editable)");
        m("不是链接, 无法导入", "リンクではないため読み込めません",
                "Not a link; can't import");
        // v81: 文本选择菜单 应用名锁定 (全屏/小窗 打开方式)
        m("全屏打开", "全画面で開く", "Open fullscreen");
        m("小窗打开", "小窓で開く", "Open in a small window");
        m("选择打开方式", "開き方を選択", "Choose how to open");
        m("在舷窗中找到多个同名项", "舷窗に同名の項目が複数あります",
                "Multiple matches in XianChuang");
        m("手动填写一句不超过 120 字的网站描述",
                "120 字以内のサイト説明を手動入力",
                "Write a ≤120-char site description");
        m("一句不超过 120 字的网站描述", "120 字以内のサイト説明",
                "A ≤120-char site description");
        m("保留名称与图标, 自动重新识别网站描述",
                "名前とアイコンは保持し、サイト説明を再認識します",
                "Keep name & icon, re-fetch description");

        // ---------- 备份 / 导入 ----------
        m("备份失败: ", "バックアップ失敗: ", "Backup failed: ");
        m("备份失败: 无法写入", "バックアップ失敗: 書き込めません",
                "Backup failed: cannot write");
        m("恢复失败: ", "復元失敗: ", "Restore failed: ");
        m("恢复失败: 无法读取", "復元失敗: 読み取れません",
                "Restore failed: cannot read");
        m("已备份 (含图标)", "バックアップしました（アイコン含む）",
                "Backed up (with icons)");
        m("已恢复 ", "復元しました ", "Restored ");
        m("已导入 ", "読込しました ", "Imported ");
        m("已导入到舷窗: ", "舷窗に読込: ", "Imported into XianChuang: ");
        m("已授权, 请再次点击 备份", "許可済み ― もう一度「バックアップ」を押してください",
                "Granted — tap Backup again");
        m("未授权, 无法写入 Download", "未許可のため Download に書き込めません",
                "Not granted; can't write Download");
        m("旧档无法读取", "旧アーカイブを読み取れません", "Legacy unreadable");
        m("正在解析旧档…", "旧アーカイブ解析中…", "Parsing legacy archive…");
        m("不是可识别的旧启动器备份 (需 gzip 压缩 XML 档)",
                "認識できる旧ランチャーバックアップではありません（gzip 圧縮 XML 必須）",
                "Not a recognized legacy backup (gzip XML expected)");
        m("流不可读", "ストリーム読取不可", "Stream unreadable");
        m("添加失败", "追加失敗", "Add failed");
        m("导入失败: ", "読込失敗: ", "Import failed: ");
        m("列表刷新失败: ", "リスト更新失敗: ", "List refresh failed: ");
        m("备份到自定义文件 (含图标) · 恢复自选文件",
                "任意ファイルへバックアップ（アイコン含む）・復元はファイル選択",
                "Backup to file (with icons) · Restore from file");

        // ---------- 崩溃 / 最近异常 ----------
        m("最近异常", "最近の異常", "Recent issues");
        m("最近异常 (全文)", "最近の異常（全文）", "Recent issues (full)");
        m("最近异常: ", "最近の異常: ", "Recent issues: ");
        m("没有异常记录", "異常記録はありません", "No issues recorded");
        m("已复制异常全文", "異常レポートを全文コピーしました",
                "Full report copied");
        m("已拦截异常, 可在 繁项 > 最近异常 查看",
                "異常を捕捉しました ― 「詳細 > 最近の異常」で確認できます",
                "Issue caught — see Advanced > Recent issues");

        // ---------- 页编辑 / 页色 ----------
        m("页色", "ページ色", "Page color");
        // v76: 引擎属面板预览图 改名/页色 入口提示 (主题属 "笔" 移除)
        m("点页签胶囊可改名 / 页色",
                "ページカプセルをタップで 名前変更 / ページ色",
                "Tap a page chip to rename / recolor");
        m("首页不可删除", "最初のページは削除できません",
                "First page can't be removed");
        m("该分页无法删除", "このページは削除できません", "Page can't be removed");
        m("该分页无法删除 (首页不可删)",
                "このページは削除できません（最初のページは不可）",
                "Page can't be removed (first page)");
        m("已删除该分页, 后续各页已前移",
                "ページを削除しました。以降のページを前倒ししました",
                "Page deleted; later pages moved up");

        // ---------- 快捷方式 ----------
        m("应用程序快捷方式", "アプリのショートカット", "App shortcut");
        m("名称 (如: 设置)", "名前（例: 設定）", "Name (e.g. Settings)");
        m("请输入活动地址", "アクティビティ URI を入力してください",
                "Enter activity address");
        m("包名/类名 或 #Intent;...;end 或 https://…",
                "パッケージ/クラス名 か #Intent;...;end か https://…",
                "pkg/cls, #Intent;...;end, or https://…");
        m("示例: com.android.settings/.Settings\n",
                "例: com.android.settings/.Settings\n",
                "e.g. com.android.settings/.Settings\n");
        m("行", "行", "Row");
        m("列", "列", "Col");
        m("项", "件", "Item");
        // v104: 行列属「页」—— 中文恢复单名「页」(v103 曾为日语 ペ 另立
        // 专用键 页(行列), 连带中文显示变 "页(行列)", 反馈 "应该恢复
        // '页'单名称"); 现归并单条: 中文 页 / 日文 ペ / 英文 Page。
        // 旧存档默认名 ページN 的识别由 Prefs.isDefaultPageName 的旧
        // 前缀分支兜住 (v76 口径不回退)。
        m("页", "ペ", "Page");
        m("刻", "目盛", "Tick");
        m("深", "深", "deep");
        m("浅", "浅", "light");
        m("淡", "淡", "pale");
        m("亮", "亮", "bright");
        m("内圈 = 盘心圆 / 外圈 = 盘底",
                "内周＝盤心の円／外周＝盤面",
                "Inner = hub circle / Outer = disk");
        m("列表刷新失败: {0}", "リスト更新失敗: {0}", "List refresh failed: {0}");
        m("图片读取失败: {0}", "画像読取失敗: {0}", "Image read failed: {0}");
        m("备份失败: {0}", "バックアップ失敗: {0}", "Backup failed: {0}");
        m("导入失败: {0}", "読込失敗: {0}", "Import failed: {0}");
        m("恢复失败: {0}", "復元失敗: {0}", "Restore failed: {0}");
        m("已导入到舷窗: {0}", "舷窗に読込: {0}", "Imported into XianChuang: {0}");
        m("最近异常: {0}", "最近の異常: {0}", "Recent issues: {0}");
        m("已显示 {0} / 共 {1} 枚 · 上滑或点此继续加载",
                "表示済み {0} / 計 {1} 枚・上へスワイプかタップで続き",
                "Shown {0} of {1} · swipe up or tap for more");
        m("已显示全部 {0} 枚", "すべて表示済み {0} 枚", "Shown all {0}");
        m("未命名项", "無名項目", "Unnamed item");
        m("档内无页项组", "アーカイブにページ項目グループなし",
                "No item groups in archive");
        m("正在转换前景…", "前景に変換中…", "Converting foreground…");
        m("源站 {0}", "配信元 {0}", "Origin {0}");
        m("源站故障 ({0})", "配信元障害（{0}）", "Origin error ({0})");
        m("网址描述 · {0}", "サイト説明・{0}", "Site description · {0}");
    }

    static {
        // ---------- 图标库分类 (MsLib / LucideLib; 读取点经 t() 出文) ----------
        m("人物", "人物", "People");
        m("动植物", "動物・植物", "Animals");
        m("箭头方向", "矢印・方向", "Arrows");
        m("人物表情", "人物・表情", "Faces");
        m("自然天气", "自然・天気", "Weather");
        m("建筑场所", "建物・場所", "Places");
        m("交通出行", "交通・移動", "Transport");
        m("通讯社交", "連絡・ソーシャル", "Contact");
        m("影音媒体", "音楽・映像", "Media");
        m("影音娱乐", "音視聴・娯楽", "Entertainment");
        m("文件编辑", "ファイル・編集", "Files");
        m("界面操作", "UI 操作", "UI");
        m("开发设备", "開発・デバイス", "Dev");
        m("商务金融", "ビジネス・金融", "Business");
        m("生活餐饮", "生活・飲食", "Life");
        m("运动健康", "スポーツ・健康", "Health");
        m("安全警示", "安全・警告", "Safety");
        m("自然风景", "自然・風景", "Nature");
        m("办公学习", "オフィス・学習", "Office");
        m("设备硬件", "デバイス・ハード", "Hardware");
        m("生活家居", "生活・ホーム", "Home");
        m("购物餐饮", "買物・食事", "Shopping");
        m("符号形状", "記号・形状", "Symbols");
        m("符号其他", "記号・その他", "Symbols misc");

        // ---------- 添加窗口 ----------
        m("添加 (0)", "追加 (0)", "Add (0)");
        m("添加到 {0}", "{0} に追加", "Add to {0}");
        m("添加 ({0})", "追加 ({0})", "Add ({0})");
        m("已添加 {0} 个应用", "{0} 個のアプリを追加しました", "Added {0} apps");
        m(" ({0} 个已在列表)", "（{0} 個は既にリスト内）", " ({0} already listed)");
        m("所选应用均已在列表中", "選択したアプリはすべて既にリスト内です",
                "All selected apps already listed");
        m("已添加 {0}", "{0} を追加しました", "Added {0}");
        m("已在列表中: {0}", "既にリスト内: {0}", "Already listed: {0}");
        m("添加失败: {0}", "追加失敗: {0}", "Add failed: {0}");
        m("已移除 {0}", "{0} を削除しました", "Removed {0}");
        m("已移到 {0}", "{0} に移動しました", "Moved to {0}");
        m("已删除分页 {0}, 后续各页已前移",
                "ページ {0} を削除しました。以降のページを前倒ししました",
                "Deleted {0}; later pages moved up");
        m("搜索失败 ({0}); 首次联网后可离线搜索",
                "検索失敗（{0}）。初回接続後はオフライン検索可",
                "Search failed ({0}); offline search works after first connect");
        m("图标库加载失败 ({0})", "アイコンライブラリ読込失敗（{0}）",
                "Icon library load failed ({0})");
        m("网址 (如: https://www.bilibili.com)",
                "URL（例: https://www.bilibili.com）",
                "URL (e.g. https://www.bilibili.com)");
        m("输入网址, 加入当前页; 单击用浏览器打开, 长按小窗",
                "URL を入力してこのページに追加。タップ＝ブラウザで開く、長押し＝小窓",
                "Enter a URL to add here; tap to open, long-press for freeform");
        m("或 https://example.com", "または https://example.com",
                "or https://example.com");
        m("输入任意文本作前景 (留空 = 名称首字)",
                "任意のテキストを前景に（空欄＝名前の頭文字）",
                "Any text as foreground (empty = name initial)");

        // ---------- 色码弹窗 ----------
        m("当前：{0}", "現在：{0}", "Current: {0}");
        m("当前色码 (仅 hex)", "現在のカラーコード（hex のみ）",
                "Current color (hex only)");
        m("颜色: #3A5A66", "色: #3A5A66", "Color: #3A5A66");
        m("识别: {0} (点 应用 生效)", "認識: {0}（「適用」で確定）",
                "Parsed: {0} (tap Apply)");
        m("框内实时识别 (仅 hex); 粘贴导入 = 读剪贴板 (受限时框内长按粘贴)",
                "枠内でリアルタイム認識（hex のみ）。貼付読込＝クリップボードを読む（制限時は枠内長押しで貼付）",
                "Live hex parse in the box; Paste = clipboard (long-press in box if restricted)");
        m("剪贴板内容不是 hex 色码 (已填入输入框, 可修改后点 应用)",
                "クリップボードの内容は hex カラーコードではありません（入力欄へ入れたので修正して「適用」）",
                "Clipboard isn't a hex color (placed in the box — edit then Apply)");
        m("输入框内容不是 hex 色码 (#RRGGBB / RRGGBB)",
                "入力欄の内容が hex カラーコードではありません (#RRGGBB / RRGGBB)",
                "Box content isn't hex (#RRGGBB / RRGGBB)");
        m("未识别 (仅支持 hex: #RRGGBB / RRGGBB)",
                "未認識（対応は hex のみ: #RRGGBB / RRGGBB）",
                "Unrecognized (hex only: #RRGGBB / RRGGBB)");
        m("已随机一色 {0}", "ランダム一色 {0}", "Random color {0}");
        m("已应用 {0}", "適用 {0}", "Applied {0}");
        m("已导入 {0}", "読込 {0}", "Imported {0}");

        // ---------- 剪贴板受限提示 (两段拼接的碎片) ----------
        m("系统未放行剪贴板读取 (Android 10+ 仅聚焦",
                "システムがクリップボード読取を許可せず（Android 10+ はフォーカス中の",
                "Clipboard access blocked (Android 10+ grants it only to the focused");
        m("应用可读, A13+ 限时自动清除, 部分机型拦截弹窗)",
                "アプリのみ。A13+ は自動消去、機種により拒否あり）",
                "app; A13+ auto-clears; some ROMs block it)");

        // ---------- 页编辑 ----------
        m("删除 {0} ? 页内应用将一并移除, 其后各页依次前移。",
                "{0} を削除？ページ内のアプリも一緒に消え、以降のページは前倒しされます。",
                "Delete {0}? Apps on it go too; later pages move up.");
        m("改名 ({0})", "名前変更（{0}）", "Rename ({0})");
        m("页{0}", "ページ{0}", "Page {0}");
        m("刻{0}", "目盛{0}", "Tick {0}");
        m("自设{0}", "カスタム{0}", "Custom {0}");
        m("页项 {0} 条 · 解析 {1} 条 · 应用 {2} 个 · {3}x{4}",
                "ページ項目 {0} 件・解析 {1} 件・アプリ {2} 個・{3}x{4}",
                "Items {0} · parsed {1} · apps {2} · {3}x{4}");
        m("舷窗 {0}", "舷窗 {0}", "XianChuang {0}");
        m("已恢复 {0} 项 (含图标与设定)",
                "{0} 件を復元（アイコンと設定を含む）",
                "Restored {0} items (icons & settings)");
        m("已导入 {0} 项 (应用 {1} / 快捷方式 {2}), 图标 {3} 枚, 页色 {4} 页",
                "{0} 件を読込（アプリ {1} / ショートカット {2}）、アイコン {3} 枚、ページ色 {4} ページ",
                "Imported {0} items (apps {1} / shortcuts {2}), {3} icons, {4} page colors");
        m(", 跳过 {0} 项", "、{0} 件スキップ", ", skipped {0}");

        // ---------- 权限 / 其他 ----------
        m("显示在其他应用顶层", "他のアプリの上に表示", "Display over other apps");
        m("授予悬浮窗权限后, 面板可收成胶囊并让出屏幕",
                "浮きウィンドウ権限を許可すると、パネルはカプセルに収まり画面を譲れます",
                "Grant overlay permission so the panel can dock and free the screen");
        m("导入到舷窗", "舷窗へ読み込む", "Import into XianChuang");

        // ---------- 翻译属 (v74 改版说明文案) ----------
        m("应用与网址描述的语言 · 切换即时生效",
                "アプリとサイト説明の言語・即時切替",
                "App & description language · instant");
        m("应用文本与网址描述语言 · 界面/描述随所选语言",
                "アプリ本文とサイト説明の言語・選択に追従",
                "App & description language · UI and descriptions follow");

        // ---------- v112 说明属 (手势文档) + 分屏提示 ----------
        m("说明", "説明", "Help");
        m("操作说明", "操作説明", "How to use");
        m("完整说明", "詳細説明", "Full guide");
        m("点按任一行查看详细说明", "行をタップすると詳細説明を表示します",
                "Tap a row for details");
        m("点击", "タップ", "Tap");
        m("长按", "長押し", "Long press");
        m("划动", "スワイプ", "Swipe");
        m("打开应用；编辑态下弹出选项", "アプリを開く／編集モードではオプションを表示",
                "Open app; options in edit mode");
        // 长按速览行文案 (v115 拖拽并入长按; 小窗打开 复用 v81 词条)
        m("小窗打开；编辑态拖动", "小窓で開く／編集モードでドラッグ",
                "Open in small window; drag in edit mode");
        m("分页栏划动开两窗口；列表滚动",
                "ページバーのスワイプで2つのウィンドウを開く／一覧スクロール",
                "Swipe the page bar for two windows; scroll the list");
        m("平时：单击图标打开应用、网页或快捷方式（全屏）。",
                "通常：アイコンをタップするとアプリ・ウェブ・ショートカットを全画面で開きます。",
                "Normally: tap an icon to open an app, web page or shortcut (full screen).");
        m("编辑态：单击图标弹出选项窗口（改名、换图标、调整前景、添加描述、从列表移除等）。",
                "編集モード：アイコンをタップするとオプション画面を表示します（名前変更、アイコン変更、前景調整、説明追加、リストから削除など）。",
                "Edit mode: tap an icon to open its options (rename, change icon, adjust foreground, add description, remove from list, etc.).");
        m("平时：长按图标，图标先左右轻晃，随后以小窗打开。",
                "通常：アイコンを長押しすると、軽く揺れた後、小窓で開きます。",
                "Normally: long-press an icon; it sways gently, then opens in a small window.");
        m("编辑态：长按图标后拖动，可在页内排序；拖到分页栏的其它页签上可跨页移动。",
                "編集モード：アイコンを長押ししてドラッグすると、ページ内で並べ替えできます。ページバーの別のタブへドラッグするとページ間を移動できます。",
                "Edit mode: long-press and drag an icon to reorder within a page; drop it on another tab in the page bar to move it across pages.");
        m("分页栏（编辑态）：长按页签拖动，可调整页序。",
                "ページバー（編集モード）：タブを長押ししてドラッグすると、ページ順を変更できます。",
                "Page bar (edit mode): long-press and drag a tab to reorder pages.");
        m("应用列表：上下划动滚动查看本页全部应用。",
                "アプリ一覧：上下にスワイプしてこのページのアプリをすべて表示します。",
                "App list: swipe up or down to scroll through all apps on this page.");

        // ---------- v115 说明属可视化交互 + 主题属分页栏 ----------
        // ("分页栏" 独立词条已随 v116 主题属去标签撤除; 字样仍存在于
        //  速览行 "分页栏划动开两窗口" 等词条)
        m("单击图标：打开应用", "アイコンをタップ：アプリを開く",
                "Tap an icon: open the app");
        m("编辑态：单击图标弹出选项", "編集モード：タップでオプション表示",
                "Edit mode: tap for options");
        m("长按图标：小窗打开", "アイコンを長押し：小窓で開く",
                "Long-press an icon: small window");
        // ("面板保持开启" 词条随 v131 说明属长按演示页删行撤除 —— v130
        //  起长按小窗后 面板退到后台而不保持开启, 标注已不成立)
        m("编辑态：长按拖动排序、跨页移动",
                "編集モード：長押しドラッグで並べ替え・ページ移動",
                "Edit mode: long-press and drag to reorder or move across pages");
        m("沿分页栏划动：打开设定面板/添加快捷方式面板",
                "ページバーをスワイプ：設定パネル/ショートカット追加パネルを開く",
                "Swipe along the page bar: open the settings or add-shortcut panel");
        m("应用列表：上下划动滚动", "アプリ一覧：上下にスワイプ",
                "App list: swipe up or down to scroll");
        m("操作说明 · {0}", "操作説明 · {0}", "How to use · {0}");

        // ---------- v113 页满自动顺延 (v114: 桌面快捷方式词条已随功能撤除) ----------
        m("{0} 已满，已加入 {1}", "{0} が満杯のため {1} に追加しました",
                "{0} is full; added to {1}");
    }

    /** 当前语言档 (0 中文 / 1 日文 / 2 英文; 繁项·翻译属) */
    public static int lang() {
        try {
            return Prefs.descLang();
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 单条翻译: 日/英词典查不到 = 回落中文原文 (零风险) */
    public static String t(String zh) {
        if (zh == null) {
            return null;
        }
        int l = lang();
        if (l == 0) {
            return zh;
        }
        String s = (l == 1 ? JA : EN).get(zh);
        return s != null ? s : zh;
    }

    /**
     * 模板翻译: "已添加 {0} 个应用" —— 日/英模板可重排占位符。
     * args 缺位时占位符以空串替换; 未知占位符原样保留。
     */
    public static String f(String zh, Object... args) {
        String tpl = t(zh);
        if (args == null || args.length == 0) {
            return tpl;
        }
        StringBuilder sb = new StringBuilder(tpl.length() + 24);
        for (int i = 0; i < tpl.length(); i++) {
            char c = tpl.charAt(i);
            if (c == '{' && i + 1 < tpl.length()) {
                int j = tpl.indexOf('}', i + 1);
                if (j > i) {
                    String idx = tpl.substring(i + 1, j);
                    boolean num = true;
                    for (int k = 0; k < idx.length(); k++) {
                        char d = idx.charAt(k);
                        if (d < '0' || d > '9') {
                            num = false;
                            break;
                        }
                    }
                    if (num) {
                        int n = Integer.parseInt(idx);
                        if (n >= 0 && n < args.length && args[n] != null) {
                            sb.append(String.valueOf(args[n]));
                        }
                        i = j;
                        continue;
                    }
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    // ---------- 分页默认序词 (v76) ----------
    // 新建分页的默认页名: 漢文仍 页1..页N (f("页{0}")); 日文改 ペ一..ペ九
    // (ペ = ページ 首音 + 一..九 汉数字), 英文改 one..nine (单词, 不再
    // "Page N" 长名) —— 页签胶囊短, 长名被截断 ("Page" 只剩前缀);
    // 按反馈 "日文面板分页名称应该显示 ペ一—ペ九, 英文是 one—nine"。
    /** 日文分页序词 (下标 0 = 第 1 页) */
    static final String[] PAGE_JA = {
            "ペ一", "ペ二", "ペ三", "ペ四", "ペ五",
            "ペ六", "ペ七", "ペ八", "ペ九"
    };
    /** 英文分页序词 (下标 0 = 第 1 页) */
    static final String[] PAGE_EN = {
            "one", "two", "three", "four", "five",
            "six", "seven", "eight", "nine"
    };

    /** 当前语言第 n 页的默认序词 (1..9); 漢文/越界回空串 —— 调用方回落 页N */
    public static String pageWord(int n) {
        if (n < 1 || n > 9) {
            return "";
        }
        int l = lang();
        return l == 1 ? PAGE_JA[n - 1] : (l == 2 ? PAGE_EN[n - 1] : "");
    }

    /** 是否任一语言的分页序词 (默认页名判定用, 不随当前语言档变化) */
    public static boolean isPageWord(String s) {
        if (s == null || s.length() == 0) {
            return false;
        }
        for (String w : PAGE_JA) {
            if (w.equals(s)) {
                return true;
            }
        }
        for (String w : PAGE_EN) {
            if (w.equals(s)) {
                return true;
            }
        }
        return false;
    }
}
