package com.xianchuang

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * 专属音效 (assets/sfx 下的 flac, 构建期合成, 共 18 枚 t1..t9 + o1..o9):
 *   t1..t9 = 主页分页栏点击分页签的九种 三分损益五音主题音;
 *   o1..o9 = 分页栏划动手势的 古代管弦—箜篌音 (柔和口径, 独立节流);
 *   设定页签 "水花" 复用 t9, "+" 弹出复用 t2。
 *
 * v45: 音频资产由 WAV 换为 FLAC。SoundPool 不吃 FLAC, 故启动时后台用
 * MediaExtractor + MediaCodec 把 FLAC 解成 16bit PCM 缓存, 播放时以
 * AudioTrack (MODE_STATIC) 直灌 —— 低延迟即点即响, 全程 Throwable 包裹,
 * 解码/播放失败静默不影响操作。
 *
 * v188: Java -> Kotlin (第 13 个迁移文件)。对外 init/tab/page/plus/orch/
 * pageSoundName 与 PAGE_SOUND_NAMES 保持 @JvmStatic / @JvmField,
 * 调用点零改动。
 */
object Sfx {

    private const val PAGE_SOUNDS = 9

    /** 九页三分损益五音主题音名 (按页序, 超出回环) */
    @JvmField
    val PAGE_SOUND_NAMES = arrayOf(
        "水淹没", "翻阅书卷", "轱辘滚滚", "竹林轻拂", "风落山谷",
        "鸟鸣啾啾", "水止波平", "鲸落", "泉滴石上"
    )

    /** 一枚已解码的音 (16bit PCM) */
    private class Sound(val pcm: ByteArray, val rate: Int, val ch: Int)

    private var tabS: Sound? = null
    private var plusS: Sound? = null
    private val pageS = arrayOfNulls<Sound>(PAGE_SOUNDS)

    /** 分页栏划动手势的箜篌音 (o1..o9, 每页一音) */
    private val orchS = arrayOfNulls<Sound>(PAGE_SOUNDS)
    @Volatile
    private var loaded = false
    private var started = false
    private var lastAt = 0L

    /** 管弦音独立节流时钟 (不被点击音 90ms 节流挤占) */
    private var lastAtOrch = 0L
    private val H = Handler(Looper.getMainLooper())

    @JvmStatic
    fun init(c: Context?) {
        if (started || c == null) return
        started = true
        val app = c.applicationContext
        Thread({
            try {
                tabS = decode(app, "sfx/t9.flac")
                plusS = decode(app, "sfx/t2.flac")
                for (i in 0 until PAGE_SOUNDS) {
                    pageS[i] = decode(app, "sfx/t" + (i + 1) + ".flac")
                    orchS[i] = decode(app, "sfx/o" + (i + 1) + ".flac")
                }
                var any = tabS != null || plusS != null
                var i = 0
                while (i < PAGE_SOUNDS && !any) {
                    any = pageS[i] != null || orchS[i] != null
                    i++
                }
                loaded = any
            } catch (t: Throwable) {
                loaded = false
            }
        }, "sfx-decode").start()
    }

    /** FLAC -> 16bit PCM (MediaExtractor + MediaCodec; 失败回 null) */
    private fun decode(c: Context, asset: String): Sound? {
        var afd: android.content.res.AssetFileDescriptor? = null
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            try {
                afd = c.assets.openFd(asset)
                ex.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            } catch (tOpen: Throwable) {
                // 资产被压缩时 openFd 不可用: 拷到缓存文件再喂 MediaExtractor
                val tmp = File(c.cacheDir, "sfx_" + asset.replace('/', '_'))
                val inp = c.assets.open(asset)
                val fo = FileOutputStream(tmp)
                val buf = ByteArray(8192)
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    fo.write(buf, 0, n)
                }
                fo.close()
                inp.close()
                ex.setDataSource(tmp.absolutePath)
            }
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("audio/")) {
                    fmt = f
                    ex.selectTrack(i)
                    break
                }
            }
            val f2 = fmt ?: return null
            val mime = f2.getString(MediaFormat.KEY_MIME)!!
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(f2, null, null, 0)
            codec.start()
            val out = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10000)
                    if (inIdx >= 0) {
                        val ib: ByteBuffer? = codec.getInputBuffer(inIdx)
                        val n = if (ib != null) ex.readSampleData(ib, 0) else -1
                        if (n < 0) {
                            codec.queueInputBuffer(
                                inIdx, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10000)
                if (outIdx >= 0) {
                    val ob: ByteBuffer? = codec.getOutputBuffer(outIdx)
                    if (ob != null && info.size > 0) {
                        val chunk = ByteArray(info.size)
                        ob.position(info.offset)
                        ob.get(chunk)
                        out.write(chunk)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }
            val rate = f2.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val ch = f2.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val pcm = out.toByteArray()
            return if (pcm.isNotEmpty()) Sound(pcm, rate, ch) else null
        } catch (t: Throwable) {
            return null
        } finally {
            try {
                codec?.stop()
            } catch (t: Throwable) {
                // 忽略
            }
            try {
                codec?.release()
            } catch (t: Throwable) {
                // 忽略
            }
            try {
                ex.release()
            } catch (t: Throwable) {
                // 忽略
            }
            try {
                afd?.close()
            } catch (t: Throwable) {
                // 忽略
            }
        }
    }

    @JvmStatic
    fun tab(c: Context?) {
        play(tabS)
    }


    /** 分页签点击: 按页序播放对应古筝主题音 (t1..t9, 超出回环) */
    @JvmStatic
    fun page(c: Context?, pageIdx: Int) {
        var i = pageIdx % PAGE_SOUNDS
        if (i < 0) i += PAGE_SOUNDS
        play(pageS[i])
    }

    @JvmStatic
    fun plus(c: Context?) {
        play(plusS)
    }

    /** 分页栏划动手势 —— 手指划过第 pageIdx 枚胶囊时起音 (o1..o9 回环) */
    @JvmStatic
    fun orch(c: Context?, pageIdx: Int) {
        var i = pageIdx % PAGE_SOUNDS
        if (i < 0) i += PAGE_SOUNDS
        playOrch(orchS[i])
    }

    private fun play(s: Sound?) = playImpl(s, 90L, false)

    /** 箜篌音通道 (60ms 节流; 与点击音分时钟, 互不挤占) */
    private fun playOrch(s: Sound?) = playImpl(s, 60L, true)

    private fun playImpl(s: Sound?, gapMs: Long, orchChan: Boolean) {
        try {
            if (s == null || !loaded || !Prefs.soundOn()) return
            val now = SystemClock.uptimeMillis()
            if (orchChan) {
                if (now - lastAtOrch < gapMs) return
                lastAtOrch = now
            } else {
                if (now - lastAt < gapMs) return
                lastAt = now
            }
            val chMask = if (s.ch >= 2) {
                AudioFormat.CHANNEL_OUT_STEREO
            } else {
                AudioFormat.CHANNEL_OUT_MONO
            }
            val minBuf = AudioTrack.getMinBufferSize(
                s.rate, chMask, AudioFormat.ENCODING_PCM_16BIT
            )
            val buf = Math.max(minBuf, s.pcm.size)
            val at = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(s.rate)
                        .setChannelMask(chMask)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(buf)
                .build()
            at.write(s.pcm, 0, s.pcm.size)
            try {
                at.setVolume(0.8f)
            } catch (tV: Throwable) {
                // 忽略
            }
            at.play()
            val dur = s.pcm.size * 1000L / (s.rate * s.ch.toLong() * 2L)
            H.postDelayed({
                try {
                    at.stop()
                } catch (t: Throwable) {
                    // 忽略
                }
                try {
                    at.release()
                } catch (t: Throwable) {
                    // 忽略
                }
            }, dur + 80L)
        } catch (t: Throwable) {
            // 静默
        }
    }
}
