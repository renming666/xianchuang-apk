package com.xianchuang;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * AI 接口 (舷窗 v41): OpenAI 兼容 chat/completions 客户端 —— 纯
 * HttpURLConnection + org.json, 零第三方依赖。
 * - 配置: 繁项 › AI 接口 (接口地址 填到 /v1 为止 / 密钥 / 模型; Prefs
 *   dg_ai_base / dg_ai_key / dg_ai_model; 密钥只存本机不进备份);
 * - 用途 ①: 网址详情 › 网址描述 › "AI 分析并生成" —— 抓网页文本摘录后
 *   生成一句 ≤48 字描述, 填入输入框供修改;
 * - 用途 ②: 文本选择菜单 "舷窗—识别" (AiOpenActivity) —— 把选中文本
 *   交给模型, 从舷窗各页项 (应用/快捷方式/书签) 里挑最合适的一项打开;
 *   v44: 泛词按语义链展开 (如 「图片」→ 图源/相册/壁纸, 「棋」→ 围棋/象棋),
 *   模型可回多项, 多候选项弹弹窗让用户点选;
 * - v46: 站内搜索模板派生 (原用途 ③) 随「舷窗—搜索」入口移除。
 * - 所有网络调用只在后台线程, 回调切回主线程; 回复统一清洗 (think 段 /
 *   代码围栏 / 成对引号 / 多行压单行)。
 */
public final class AiKit {

    private AiKit() {
    }

    /** 回调 (主线程) */
    public interface Callback {
        void onDone(String text);

        void onFail(String msg);
    }

    /** 应用选择回调 (主线程): idx = 命中候选下标, -1 = 无合适项 */
    public interface PickCallback {
        void onPick(int idx);

        void onFail(String msg);
    }

    /** v44 多候选选择回调 (主线程): idxs = 命中候选下标 (按匹配度排序, 0..3 个) */
    public interface PickAppsCallback {
        void onPick(int[] idxs);

        void onFail(String msg);
    }

    /**
     * v44 泛词语义链 (识别多候选的本地展开): 泛词 -> 相关概念词组,
     * 与各页项 名称/描述 求交得出候选项 (例: 「图片」→ 图源/相册/壁纸;
     * 「棋」→ 围棋/象棋/棋牌; 「好听」→ 音乐/音频)。
     * 返回与文本相关的展开词 (含原文), 无匹配返回原文本身。
     */
    public static String[] expandText(String text) {
        String t = text == null ? "" : text.trim().toLowerCase();
        if (t.length() == 0) {
            return new String[0];
        }
        // 组: 触发词 | 展开词 (触发词命中 => 整组展开词参与匹配)
        String groups = "图片|图源 壁纸 相册 图库 画廊 照片 摄影 看图" + "\n"
                + "照片|图源 壁纸 相册 图库 画廊 摄影" + "\n"
                + "壁纸|图源 壁纸 相册 图库 背景 桌面" + "\n"
                + "图|图源 壁纸 相册 图库 画廊" + "\n"
                + "棋|围棋 象棋 五子棋 跳棋 军棋 棋牌" + "\n"
                + "牌|扑克 麻将 斗地主 棋牌" + "\n"
                + "音乐|音乐 音频 歌曲 电台 播放器" + "\n"
                + "好听|音乐 音频 歌曲 电台" + "\n"
                + "歌|音乐 歌曲 音频 唱歌 电台" + "\n"
                + "视频|视频 影视 播放 短剧 动画" + "\n"
                + "好看|视频 影视 播放 图片" + "\n"
                + "电影|影视 播放 视频 电影院" + "\n"
                + "书|阅读 小说 图书 文库 漫画" + "\n"
                + "小说|阅读 小说 图书 文库" + "\n"
                + "新闻|新闻 资讯 日报 头条" + "\n"
                + "购物|购物 商城 电商 比价" + "\n"
                + "天气|天气 气象 预报" + "\n"
                + "笔记|笔记 备忘 文档 编辑" + "\n"
                + "翻译|翻译 词典 词典 外语" + "\n"
                + "地图|地图 导航 路线 定位";
        String[] lines = groups.split("\n");
        for (String ln : lines) {
            int bar = ln.indexOf('|');
            if (bar <= 0) {
                continue;
            }
            String trig = ln.substring(0, bar).trim();
            if (t.contains(trig) || trig.contains(t)) {
                String[] ext = ln.substring(bar + 1).trim().split(" ");
                String[] out = new String[ext.length + 1];
                out[0] = text == null ? "" : text.trim();
                System.arraycopy(ext, 0, out, 1, ext.length);
                return out;
            }
        }
        return new String[]{text == null ? "" : text.trim()};
    }

    private static final Handler UI = new Handler(Looper.getMainLooper());

    /** 包内主线程投递 (各处共用同一 Handler, 不再各处自建) */
    static void UI_POST(Runnable r) {
        UI.post(r);
    }

    /** 是否已配置 (接口地址 + 模型 非空; 密钥可空) */
    public static boolean configured() {
        try {
            return Prefs.aiBase().length() > 0 && Prefs.aiModel().length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 接口地址规范化: 去首尾空白与尾部斜杠 */
    public static String baseUrl() {
        String b = Prefs.aiBase().trim();
        while (b.endsWith("/")) {
            b = b.substring(0, b.length() - 1);
        }
        return b;
    }

    /** 错误简述 (Toast 用, 单行截 120 字) */
    public static String brief(Throwable t) {
        String m = t == null ? "" : String.valueOf(t.getMessage() == null ? t : t.getMessage());
        m = m.replace('\n', ' ').replace('\r', ' ').trim();
        return m.length() > 120 ? m.substring(0, 120) + "…" : m;
    }

    /**
     * 同步 chat/completions (后台线程调用); system 可空。返回清洗后的
     * 回复文本 (单行)。
     */
    public static String chat(String system, String user, int maxTokens) throws Exception {
        String base = baseUrl();
        String model = Prefs.aiModel();
        if (base.length() == 0 || model.length() == 0) {
            throw new IllegalStateException("AI 接口未配置 (设定 › 繁项 › AI 接口)");
        }
        JSONObject body = new JSONObject();
        body.put("model", model);
        body.put("temperature", 0.2);
        body.put("max_tokens", maxTokens);
        body.put("stream", false);
        JSONArray msgs = new JSONArray();
        if (system != null && system.trim().length() > 0) {
            msgs.put(new JSONObject().put("role", "system").put("content", system));
        }
        msgs.put(new JSONObject().put("role", "user").put("content", user));
        body.put("messages", msgs);
        byte[] resp = http("POST", base + "/chat/completions",
                body.toString().getBytes("UTF-8"));
        JSONObject o = new JSONObject(new String(resp, "UTF-8"));
        JSONArray ch = o.optJSONArray("choices");
        if (ch == null || ch.length() == 0) {
            throw new Exception("接口无返回 (检查地址/密钥/模型)");
        }
        JSONObject first = ch.optJSONObject(0);
        JSONObject msg = first == null ? null : first.optJSONObject("message");
        String content = msg == null ? "" : msg.optString("content", "");
        if (content.trim().length() == 0 && msg != null) {
            // 兼容推理模型: content 空时取 reasoning_content
            content = msg.optString("reasoning_content", "");
        }
        return cleanReply(content);
    }

    /** 同步 GET /models (后台线程调用): 返回按名排序 (忽略大小写) 的模型 id 列表 */
    public static String[] listModels() throws Exception {
        String base = baseUrl();
        if (base.length() == 0) {
            throw new IllegalStateException("请先填写接口地址");
        }
        byte[] resp = http("GET", base + "/models", null);
        JSONObject o = new JSONObject(new String(resp, "UTF-8"));
        JSONArray data = o.optJSONArray("data");
        TreeSet<String> set = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        if (data != null) {
            for (int i = 0; i < data.length(); i++) {
                JSONObject m = data.optJSONObject(i);
                if (m != null) {
                    String id = m.optString("id", "").trim();
                    if (id.length() > 0) {
                        set.add(id);
                    }
                }
            }
        }
        return set.toArray(new String[set.size()]);
    }

    /** HTTP (JSON 进出; 4xx/5xx 抛 HTTP 码 + 响应片段) */
    private static byte[] http(String method, String url, byte[] body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(60000);
        conn.setRequestMethod(method);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("User-Agent", "XianChuang/41");
        String key = Prefs.aiKey();
        if (key.length() > 0) {
            conn.setRequestProperty("Authorization", "Bearer " + key);
        }
        if (body != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            OutputStream os = conn.getOutputStream();
            os.write(body);
            os.flush();
            os.close();
        }
        int code = conn.getResponseCode();
        InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (in != null) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
            }
            in.close();
        }
        if (code >= 400) {
            throw new Exception("HTTP " + code + ": " + shorten(new String(bo.toByteArray(), "UTF-8"), 160));
        }
        if (bo.size() == 0) {
            throw new Exception("HTTP " + code + " 空响应");
        }
        return bo.toByteArray();
    }

    private static String shorten(String s, int n) {
        String t = s == null ? "" : s.replaceAll("\\s+", " ").trim();
        return t.length() > n ? t.substring(0, n) + "…" : t;
    }

    /** 清洗模型回复: 去 think 段 / 代码围栏 / 首尾成对引号, 多行压单行 */
    public static String cleanReply(String s) {
        if (s == null) {
            return "";
        }
        String r = s;
        int th = r.indexOf("<think>");
        if (th >= 0) {
            int te = r.indexOf("</think>", th);
            r = te >= 0 ? r.substring(te + 8) : "";
        }
        r = r.replace("```", "").trim();
        while (r.length() >= 2) {
            char f = r.charAt(0);
            char l = r.charAt(r.length() - 1);
            if ((f == '"' && l == '"') || (f == '\u201c' && l == '\u201d')
                    || (f == '\'' && l == '\'')
                    || (f == '\u300c' && l == '\u300d')) {
                r = r.substring(1, r.length() - 1).trim();
            } else {
                break;
            }
        }
        r = r.replace('\r', ' ').replace('\n', ' ').replaceAll("[ \\t\\x0B\\f]+", " ").trim();
        return r;
    }

    /**
     * 网址描述生成 (后台线程; 回调主线程): 抓网页标题/meta/正文摘录, 让模型
     * 输出一句 ≤48 字中文描述; 网页抓取失败时仅凭 网址+名称 保守概括。
     */
    public static void describeUrl(final Context c, final String url, final String site,
                                   final String curDesc, final Callback cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final String excerpt = pageExcerpt(url);
                    String system = "你是网站描述助手。根据给出的网站信息, 用一句不超过 48 个汉字的简体中文描述该网站的主要内容或用途。"
                            + "客观中立, 不加引号, 不加解释, 不换行, 直接输出描述本身。信息不足时基于域名与名称做保守概括, 不要编造具体事实。";
                    StringBuilder user = new StringBuilder();
                    user.append("网站名称: ").append(site == null ? "" : site);
                    user.append("\n网址: ").append(url == null ? "" : url);
                    if (curDesc != null && curDesc.trim().length() > 0) {
                        user.append("\n现有描述: ").append(curDesc.trim());
                    }
                    if (excerpt.length() > 0) {
                        user.append("\n页面文本摘录: ").append(excerpt);
                    }
                    final String out = chat(system, user.toString(), 160);
                    UI.post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                cb.onDone(out);
                            } catch (Throwable t) {
                                // 不崩
                            }
                        }
                    });
                } catch (final Throwable t) {
                    UI.post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                cb.onFail(brief(t));
                            } catch (Throwable t2) {
                                // 不崩
                            }
                        }
                    });
                }
            }
        }).start();
    }

    /** 网页可见文本摘录 (标题 + meta 描述 + 正文 ≤1200 字; 去 script/style/标签) */
    static String pageExcerpt(String url) {
        try {
            byte[] html = AppRepo.httpGet(url, 160 * 1024);
            if (html == null) {
                return "";
            }
            String page = new String(html, java.nio.charset.StandardCharsets.UTF_8);
            StringBuilder sb = new StringBuilder();
            java.util.regex.Matcher tm = java.util.regex.Pattern
                    .compile("<title[^>]*>(.*?)</title>",
                            java.util.regex.Pattern.CASE_INSENSITIVE
                                    | java.util.regex.Pattern.DOTALL)
                    .matcher(page);
            if (tm.find() && tm.group(1) != null && tm.group(1).trim().length() > 0) {
                sb.append(tm.group(1).trim()).append(' ');
            }
            String meta = AppRepo.metaDescription(page);
            if (meta != null && meta.trim().length() > 0) {
                sb.append(meta.trim()).append(' ');
            }
            String body = page
                    .replaceAll("(?is)<script.*?</script>", " ")
                    .replaceAll("(?is)<style.*?</style>", " ")
                    .replaceAll("(?s)<[^>]+>", " ");
            body = body.replace("&nbsp;", " ").replace("&amp;", "&")
                    .replace("&lt;", "<").replace("&gt;", ">")
                    .replace("&quot;", "\"").replace("&#39;", "'")
                    .replaceAll("\\s+", " ").trim();
            sb.append(body);
            String out = sb.toString().trim();
            return out.length() > 1200 ? out.substring(0, 1200) : out;
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * 文本 -> 候选项选择 (后台线程; 回调主线程): 候选 = 舷窗各页项 (应用/
     * 快捷方式/书签), 模型只回一个名称; 解析: 精确 (忽略大小写) / 互含
     * (最长命中) / NONE = -1。
     */
    public static void pickApp(final Context c, final String text,
                               final List<AppRepo.Item> cands, final PickCallback cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    // v42: 候选附 简介 (书签 = 网站描述) —— 修 "好听" 类文本
                    // 选不中应用: 模型先理解语义 (好听→音频/音乐), 再按 各项
                    // 名称与描述 匹配能播放音乐的应用/书签
                    StringBuilder user = new StringBuilder(
                            "候选列表 (序号. 类型: 名称 — 简介):\n");
                    for (int i = 0; i < cands.size(); i++) {
                        AppRepo.Item it = cands.get(i);
                        String kind;
                        if (it.kind == AppRepo.KIND_WEB) {
                            kind = "书签";
                        } else if (it.kind == AppRepo.KIND_SHORTCUT || it.kind == AppRepo.KIND_INTENT) {
                            kind = "快捷方式";
                        } else {
                            kind = "应用";
                        }
                        String lb = it.label == null ? "" : it.label;
                        if (lb.length() > 24) {
                            lb = lb.substring(0, 24);
                        }
                        user.append(i + 1).append(". ").append(kind).append(": ")
                                .append(lb);
                        String d = "";
                        try {
                            d = AppRepo.itemDescOf(it);
                        } catch (Throwable tD) {
                            d = "";
                        }
                        if (d != null && d.trim().length() > 0) {
                            d = d.trim().replaceAll("\\s+", " ");
                            if (d.length() > 40) {
                                d = d.substring(0, 40);
                            }
                            user.append(" — ").append(d);
                        }
                        user.append('\n');
                    }
                    String t = text == null ? "" : text.trim();
                    if (t.length() > 600) {
                        t = t.substring(0, 600) + "…";
                    }
                    user.append("\n选中文本:\n").append(t);
                    String system = "你是舷窗启动器的应用选择助手。用户在其它应用里选中了一段文本并要求用舷窗打开。"
                            + "请先理解选中文本的语义意图 (例如 「好听」多指音频/音乐 → 找能播放音乐的应用或音乐网站书签; "
                            + "「好看」多指视频/图片 → 找视频类应用或书签; 带网址时找能打开该网站的应用/书签), "
                            + "再结合候选列表的 名称与简介 (书签简介 = 网站描述) 选出最合适处理这段文本的一项 (应用/快捷方式/书签), "
                            + "只输出该项的完整名称 (与候选列表中的名称逐字一致, 不加序号、引号或解释); 若没有合适项, 只输出 NONE。";
                    final String reply = chat(system, user.toString(), 80);
                    final int idx = matchIndex(reply, cands);
                    UI.post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                cb.onPick(idx);
                            } catch (Throwable t2) {
                                // 不崩
                            }
                        }
                    });
                } catch (final Throwable t) {
                    UI.post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                cb.onFail(brief(t));
                            } catch (Throwable t2) {
                                // 不崩
                            }
                        }
                    });
                }
            }
        }).start();
    }

    /** 回复 -> 候选下标 (精确忽略大小写 / 互含取最长名称; NONE 或无命中 = -1) */
    static int matchIndex(String reply, List<AppRepo.Item> cands) {
        int[] m = matchIndices(reply, cands, 1);
        return m.length > 0 ? m[0] : -1;
    }

    /**
     * v44 回复 -> 多候选下标 (按匹配度排序; 模型回多项时用)。
     * 回复按 | 或空格分段, 每段独立匹配 (精确 / 互含), 去重后截 cap。
     * 单段时与旧 matchIndex 同口径 (互含取最长名称)。
     */
    static int[] matchIndices(String reply, List<AppRepo.Item> cands, int cap) {
        String r = cleanReply(reply);
        if (r.length() == 0 || "none".equalsIgnoreCase(r) || "无".equals(r)
                || "没有".equals(r)) {
            return new int[0];
        }
        String[] parts = r.split("[|｜\\s、,，;；]+");
        ArrayList<Integer> out = new ArrayList<Integer>();
        java.util.HashSet<Integer> seen = new java.util.HashSet<Integer>();
        for (String part : parts) {
            String p = part.trim();
            if (p.length() == 0 || "none".equalsIgnoreCase(p)) {
                continue;
            }
            int idx = matchOne(p, cands);
            if (idx >= 0 && seen.add(idx)) {
                out.add(idx);
                if (out.size() >= cap) {
                    break;
                }
            }
        }
        int[] a = new int[out.size()];
        for (int i = 0; i < a.length; i++) {
            a[i] = out.get(i);
        }
        return a;
    }

    /** 单段回复 -> 候选下标 (精确忽略大小写 / 互含取最长名称; 无命中 = -1) */
    private static int matchOne(String reply, List<AppRepo.Item> cands) {
        String rl = reply.toLowerCase();
        int best = -1;
        int bestLen = 0;
        for (int i = 0; i < cands.size(); i++) {
            String lb = cands.get(i) == null || cands.get(i).label == null
                    ? "" : cands.get(i).label.trim();
            if (lb.length() == 0) {
                continue;
            }
            String ll = lb.toLowerCase();
            boolean hit = rl.equals(ll) || rl.contains(ll)
                    || (rl.length() >= 2 && ll.contains(rl));
            if (hit && lb.length() > bestLen) {
                best = i;
                bestLen = lb.length();
            }
        }
        return best;
    }

    /**
     * v44 本地语义兜底 (AI 未配置 / 返回 NONE 时): 文本经 expandText
     * 语义链展开, 与各页项 名称/描述 求交打分 (名称直中 3 分, 展开词
     * 中 2 分, 描述中 1 分), 按分排序取前 cap 项下标。纯本地, 无网络。
     */
    public static int[] pickAppsLocal(final String text,
                                      final List<AppRepo.Item> cands, int cap) {
        try {
            String[] kws = expandText(text);
            final float[] score = new float[cands.size()];
            for (int i = 0; i < cands.size(); i++) {
                AppRepo.Item it = cands.get(i);
                String lb = it == null || it.label == null
                        ? "" : it.label.trim().toLowerCase();
                String s = "";
                try {
                    s = AppRepo.itemDescOf(it);
                } catch (Throwable t) {
                    s = "";
                }
                s = s == null ? "" : s.trim().toLowerCase();
                for (int k = 0; k < kws.length; k++) {
                    String kw = kws[k] == null ? "" : kws[k].trim().toLowerCase();
                    if (kw.length() == 0) {
                        continue;
                    }
                    if (lb.contains(kw)
                            || (kw.contains(lb) && lb.length() >= 2)) {
                        score[i] += k == 0 ? 3f : 2.4f;
                    } else if (s.contains(kw)) {
                        score[i] += k == 0 ? 1.6f : 1f;
                    }
                }
            }
            Integer[] order = new Integer[cands.size()];
            for (int i = 0; i < order.length; i++) {
                order[i] = i;
            }
            java.util.Arrays.sort(order, new java.util.Comparator<Integer>() {
                @Override
                public int compare(Integer a, Integer b) {
                    return Float.compare(score[b], score[a]);
                }
            });
            ArrayList<Integer> out = new ArrayList<Integer>();
            for (int i = 0; i < order.length && out.size() < cap; i++) {
                if (score[order[i]] > 0) {
                    out.add(order[i]);
                }
            }
            int[] a = new int[out.size()];
            for (int i = 0; i < a.length; i++) {
                a[i] = out.get(i);
            }
            return a;
        } catch (Throwable t) {
            return new int[0];
        }
    }

    /**
     * v44 文本 -> 多候选项选择 (后台线程; 回调主线程): 与 pickApp 同链路,
     * 但模型可回 最多 3 项 (名称用 | 分隔) —— 泛词 (如 「图片」「棋」)
     * 常对应多个相关应用, 全部带回由用户弹窗点选。
     */
    public static void pickApps(final Context c, final String text,
                                final List<AppRepo.Item> cands,
                                final PickAppsCallback cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    StringBuilder user = new StringBuilder(
                            "候选列表 (序号. 类型: 名称 — 简介):\n");
                    for (int i = 0; i < cands.size(); i++) {
                        AppRepo.Item it = cands.get(i);
                        String kind;
                        if (it.kind == AppRepo.KIND_WEB) {
                            kind = "书签";
                        } else if (it.kind == AppRepo.KIND_SHORTCUT || it.kind == AppRepo.KIND_INTENT) {
                            kind = "快捷方式";
                        } else {
                            kind = "应用";
                        }
                        String lb = it.label == null ? "" : it.label;
                        if (lb.length() > 24) {
                            lb = lb.substring(0, 24);
                        }
                        user.append(i + 1).append(". ").append(kind).append(": ")
                                .append(lb);
                        String d = "";
                        try {
                            d = AppRepo.itemDescOf(it);
                        } catch (Throwable tD) {
                            d = "";
                        }
                        if (d != null && d.trim().length() > 0) {
                            d = d.trim().replaceAll("\\s+", " ");
                            if (d.length() > 40) {
                                d = d.substring(0, 40);
                            }
                            user.append(" — ").append(d);
                        }
                        user.append('\n');
                    }
                    String t = text == null ? "" : text.trim();
                    if (t.length() > 600) {
                        t = t.substring(0, 600) + "…";
                    }
                    user.append("\n选中文本:\n").append(t);
                    String[] ext = expandText(t);
                    if (ext.length > 1) {
                        user.append("\n(语义展开参考: ");
                        for (int i = 1; i < ext.length; i++) {
                            user.append(ext[i]);
                            if (i < ext.length - 1) {
                                user.append('/');
                            }
                        }
                        user.append(")");
                    }
                    String system = "你是舷窗启动器的应用选择助手。用户在其它应用里选中了一段文本并要求用舷窗打开。"
                            + "请先理解选中文本的语义意图, 再结合候选列表的 名称与简介 (书签简介 = 网站描述) 选出能处理这段文本的应用/快捷方式/书签。"
                            + "泛词要按语义链展开关联: 例如 「图片」→ 图源/相册/壁纸 类应用, 「棋」→ 围棋/象棋, 「好听」→ 音乐/音频。"
                            + "只输出候选列表中的完整名称, 最合适的一项在前, 最多 3 项, 多项之间用一个 | 分隔 (不加序号/引号/解释); "
                            + "若没有任何合适项, 只输出 NONE。";
                    final String reply = chat(system, user.toString(), 120);
                    final int[] idxs = matchIndices(reply, cands, 3);
                    UI.post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                cb.onPick(idxs);
                            } catch (Throwable t2) {
                                // 不崩
                            }
                        }
                    });
                } catch (final Throwable t) {
                    UI.post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                cb.onFail(brief(t));
                            } catch (Throwable t2) {
                                // 不崩
                            }
                        }
                    });
                }
            }
        }).start();
    }

    /** 文本中的网址 (整段即网址 / 段内首个 http(s) 链接 / 裸域名); 无 = null */
    public static String extractUrl(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.length() == 0) {
            return null;
        }
        if (t.startsWith("http://") || t.startsWith("https://")) {
            int sp = -1;
            for (int i = 0; i < t.length(); i++) {
                if (Character.isWhitespace(t.charAt(i))) {
                    sp = i;
                    break;
                }
            }
            return sp < 0 ? t : t.substring(0, sp);
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("https?://[^\\s\"'<>\\]]+").matcher(t);
        if (m.find()) {
            return m.group();
        }
        if (t.indexOf(' ') < 0 && looksLikeUrl(t)) {
            return "https://" + t;
        }
        return null;
    }

    /** 裸域名判定 (与 PanelActivity.looksLikeUrl 同口径) */
    static boolean looksLikeUrl(String s) {
        int slash = s.indexOf('/');
        String host = slash >= 0 ? s.substring(0, slash) : s;
        return host.matches("[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    }
}
