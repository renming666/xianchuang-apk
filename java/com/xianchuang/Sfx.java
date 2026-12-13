package com.xianchuang;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

/**
 * 专属音效 (assets/sfx/*.flac, 构建期合成, 共 9 枚 t1..t9):
 *   设定页签 "水花" 复用 t9 泉滴石上, "+" 弹出复用 t2 轻拨双弦 (不额外多两枚);
 *   t1..t9 = 主页分页栏点击分页签的九种古筝主题音 (每页一音):
 *     t1 水淹没 (流水琶音) / t2 翻阅书卷 (轻拨双弦) / t3 轱辘滚滚 (轮指滚奏) /
 *     t4 竹林轻拂 (拂弦上行) / t5 风落山谷 (下行滑落) / t6 鸟鸣啾啾 (高音泛音啁啾) /
 *     t7 水止波平 (余音平波) / t8 鲸落 (低音长沉) / t9 泉滴石上 (稀疏泛音水滴 + 回响)。
 *
 * v45: 音频资产由 WAV 换为 FLAC (体积减半)。SoundPool 不吃 FLAC, 故启动时
 * 后台用 MediaExtractor + MediaCodec 把九枚 FLAC 解成 16bit PCM 缓存, 播放时
 * 以 AudioTrack (MODE_STATIC) 直灌 —— 仍是低延迟即点即响, 全程 Throwable 包裹,
 * 解码/播放失败静默不影响操作。
 *
 * v85: 分页音效补「高音 + 持续减弱余音」—— t1/t2/t3/t4/t6/t9 按反馈补
 * t7 式包络 (尾音取各自原声末段按指数衰减叠展, 约 1.85s; t5/t7/t8 原
 * 已有长尾不动), 每页仍保持各自音色, 只统一「击弦后余音渐弱」的收尾。
 */
public final class Sfx {

    private static final int PAGE_SOUNDS = 9;

    /** 九页古筝主题音名 (按页序, 超出回环) */
    public static final String[] PAGE_SOUND_NAMES = {
            "水淹没", "翻阅书卷", "轱辘滚滚", "竹林轻拂", "风落山谷",
            "鸟鸣啾啾", "水止波平", "鲸落", "泉滴石上"
    };

    /** 一枚已解码的音 (16bit PCM) */
    private static final class Sound {
        final byte[] pcm;
        final int rate;
        final int ch;

        Sound(byte[] p, int r, int c) {
            pcm = p;
            rate = r;
            ch = c;
        }
    }

    private static Sound tabS;
    private static Sound plusS;
    private static final Sound[] pageS = new Sound[PAGE_SOUNDS];
    private static volatile boolean loaded;
    private static boolean started;
    private static long lastAt;
    private static final Handler H = new Handler(Looper.getMainLooper());

    private Sfx() {
    }

    public static void init(Context c) {
        if (started || c == null) {
            return;
        }
        started = true;
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    tabS = decode(app, "sfx/t9.flac");
                    plusS = decode(app, "sfx/t2.flac");
                    for (int i = 0; i < PAGE_SOUNDS; i++) {
                        pageS[i] = decode(app, "sfx/t" + (i + 1) + ".flac");
                    }
                    boolean any = tabS != null || plusS != null;
                    for (int i = 0; i < PAGE_SOUNDS && !any; i++) {
                        any = pageS[i] != null;
                    }
                    loaded = any;
                } catch (Throwable t) {
                    loaded = false;
                }
            }
        }, "sfx-decode").start();
    }

    /** FLAC -> 16bit PCM (MediaExtractor + MediaCodec; 失败回 null) */
    private static Sound decode(Context c, String asset) {
        AssetFileDescriptor afd = null;
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            try {
                afd = c.getAssets().openFd(asset);
                ex.setDataSource(afd.getFileDescriptor(),
                        afd.getStartOffset(), afd.getLength());
            } catch (Throwable tOpen) {
                // 资产被压缩时 openFd 不可用: 拷到缓存文件再喂 MediaExtractor
                java.io.File tmp = new java.io.File(c.getCacheDir(),
                        "sfx_" + asset.replace('/', '_'));
                java.io.InputStream in = c.getAssets().open(asset);
                java.io.FileOutputStream fo = new java.io.FileOutputStream(tmp);
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    fo.write(buf, 0, n);
                }
                fo.close();
                in.close();
                ex.setDataSource(tmp.getAbsolutePath());
            }
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    fmt = f;
                    ex.selectTrack(i);
                    break;
                }
            }
            if (fmt == null) {
                return null;
            }
            String mime = fmt.getString(MediaFormat.KEY_MIME);
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(fmt, null, null, 0);
            codec.start();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;
            while (!outputDone) {
                if (!inputDone) {
                    int inIdx = codec.dequeueInputBuffer(10000);
                    if (inIdx >= 0) {
                        ByteBuffer ib = codec.getInputBuffer(inIdx);
                        int n = ib != null ? ex.readSampleData(ib, 0) : -1;
                        if (n < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(inIdx, 0, n,
                                    ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int outIdx = codec.dequeueOutputBuffer(info, 10000);
                if (outIdx >= 0) {
                    ByteBuffer ob = codec.getOutputBuffer(outIdx);
                    if (ob != null && info.size > 0) {
                        byte[] chunk = new byte[info.size];
                        ob.position(info.offset);
                        ob.get(chunk);
                        out.write(chunk);
                    }
                    codec.releaseOutputBuffer(outIdx, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true;
                    }
                }
            }
            int rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            byte[] pcm = out.toByteArray();
            return pcm.length > 0 ? new Sound(pcm, rate, ch) : null;
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                if (codec != null) {
                    codec.stop();
                }
            } catch (Throwable t) {
                // 忽略
            }
            try {
                if (codec != null) {
                    codec.release();
                }
            } catch (Throwable t) {
                // 忽略
            }
            try {
                ex.release();
            } catch (Throwable t) {
                // 忽略
            }
            try {
                if (afd != null) {
                    afd.close();
                }
            } catch (Throwable t) {
                // 忽略
            }
        }
    }

    public static void tab(Context c) {
        play(tabS);
    }

    /** 第 pageIdx 页的古筝主题音名 (v74: 经 LangKit 按语言出文) */
    public static String pageSoundName(int pageIdx) {
        int i = pageIdx % PAGE_SOUND_NAMES.length;
        if (i < 0) {
            i += PAGE_SOUND_NAMES.length;
        }
        return LangKit.t(PAGE_SOUND_NAMES[i]);
    }

    /** 分页签点击: 按页序播放对应古筝主题音 (t1..t9, 超出回环) */
    public static void page(Context c, int pageIdx) {
        int i = pageIdx % PAGE_SOUNDS;
        if (i < 0) {
            i += PAGE_SOUNDS;
        }
        play(pageS[i]);
    }

    public static void plus(Context c) {
        play(plusS);
    }

    private static void play(Sound s) {
        try {
            if (s == null || !loaded || !Prefs.soundOn()) {
                return;
            }
            long now = SystemClock.uptimeMillis();
            if (now - lastAt < 90) {
                return;
            }
            lastAt = now;
            int chMask = s.ch >= 2
                    ? AudioFormat.CHANNEL_OUT_STEREO
                    : AudioFormat.CHANNEL_OUT_MONO;
            int minBuf = AudioTrack.getMinBufferSize(s.rate, chMask,
                    AudioFormat.ENCODING_PCM_16BIT);
            int buf = Math.max(minBuf, s.pcm.length);
            final AudioTrack at = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(
                                    AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(s.rate)
                            .setChannelMask(chMask)
                            .build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(buf)
                    .build();
            at.write(s.pcm, 0, s.pcm.length);
            try {
                at.setVolume(0.8f);
            } catch (Throwable tV) {
                // 忽略
            }
            at.play();
            long dur = s.pcm.length * 1000L / (s.rate * (long) s.ch * 2L);
            H.postDelayed(new Runnable() {
                @Override
                public void run() {
                    try {
                        at.stop();
                    } catch (Throwable t) {
                        // 忽略
                    }
                    try {
                        at.release();
                    } catch (Throwable t) {
                        // 忽略
                    }
                }
            }, dur + 80L);
        } catch (Throwable t) {
            // 静默
        }
    }
}
