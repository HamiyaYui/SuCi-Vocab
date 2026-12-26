package com.suci.vocab.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import com.suci.vocab.data.prefs.TtsAccent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

class WordTtsManager(context: Context) {
    private val appContext = context.applicationContext
    private val cacheDir = File(appContext.cacheDir, "pronunciation_cache").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val requestSeq = AtomicLong(0L)
    private val audioLock = Any()

    @Volatile
    private var currentAccent: TtsAccent = TtsAccent.US

    @Volatile
    private var preferOnlineAudio: Boolean = true

    @Volatile
    private var ttsReady: Boolean = false

    @Volatile
    private var ttsInitializing: Boolean = true

    @Volatile
    private var ttsLanguageSupported: Boolean = false

    @Volatile
    private var pendingTtsRequest: PendingTtsRequest? = null

    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null

    private data class PendingTtsRequest(
        val word: String,
        val reqId: Long,
        val onFailure: ((String) -> Unit)?
    )

    init {
        initTts()
    }

    private fun initTts() {
        ttsInitializing = true
        ttsReady = false
        ttsLanguageSupported = false
        tts = runCatching {
            TextToSpeech(appContext) { status ->
                ttsInitializing = false
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    configureTtsEngine()
                    val pending = pendingTtsRequest
                    pendingTtsRequest = null
                    if (pending != null && pending.reqId == requestSeq.get()) {
                        speakWithSystemTts(pending.word, pending.reqId, pending.onFailure)
                    }
                } else {
                    ttsReady = false
                    val pending = pendingTtsRequest
                    pendingTtsRequest = null
                    if (pending != null && pending.reqId == requestSeq.get()) {
                        notifyFailure(pending.onFailure)
                    }
                }
            }
        }.onFailure {
            ttsInitializing = false
            ttsReady = false
        }.getOrNull()
    }

    fun setAccent(accent: TtsAccent) {
        currentAccent = accent
        if (ttsReady) {
            applyTtsLocale(accent)
        }
    }

    fun setPreferOnlineAudio(enabled: Boolean) {
        preferOnlineAudio = enabled
    }

    private fun configureTtsEngine() {
        val engine = tts ?: return
        runCatching {
            engine.setAudioAttributes(buildSpeechAudioAttributes())
            engine.setSpeechRate(0.92f)
        }
        applyTtsLocale(currentAccent)
    }

    private fun applyTtsLocale(accent: TtsAccent) {
        val engine = tts ?: return
        val candidates = if (accent == TtsAccent.UK) {
            listOf(Locale.UK, Locale.US, Locale.ENGLISH, Locale.getDefault())
        } else {
            listOf(Locale.US, Locale.UK, Locale.ENGLISH, Locale.getDefault())
        }
        var supported = false
        for (locale in candidates) {
            val result = runCatching { engine.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                supported = true
                break
            }
        }
        ttsLanguageSupported = supported
    }

    fun speak(word: String, onFailure: ((String) -> Unit)? = null) {
        val clean = word.trim()
        if (clean.isEmpty()) return

        val reqId = requestSeq.incrementAndGet()
        val accentSnapshot = currentAccent
        val useOnlineSnapshot = preferOnlineAudio

        stopCurrentPlayback()

        scope.launch {
            if (reqId != requestSeq.get()) return@launch

            val cachedFile = File(cacheDir, cacheFileName(clean, accentSnapshot))
            if (cachedFile.exists() && cachedFile.length() > MIN_AUDIO_BYTES) {
                val played = playAudioFile(cachedFile, reqId)
                if (played || reqId != requestSeq.get()) return@launch
            }

            if (useOnlineSnapshot) {
                val downloaded = downloadDictVoice(clean, accentSnapshot, cachedFile)
                if (reqId != requestSeq.get()) return@launch
                if (downloaded != null) {
                    val played = playAudioFile(downloaded, reqId)
                    if (played || reqId != requestSeq.get()) return@launch
                }
            }

            if (reqId != requestSeq.get()) return@launch
            speakWithSystemTts(clean, reqId, onFailure)
        }
    }

    private fun downloadDictVoice(word: String, accent: TtsAccent, targetFile: File): File? {
        val urlString = buildDictVoiceUrl(word, accent)
        var conn: HttpURLConnection? = null
        val tempFile = File(cacheDir, "${targetFile.name}.${System.nanoTime()}.tmp")
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 5000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "SuCiVocab/1.0")
            }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) return null

            val contentType = conn.contentType?.lowercase().orEmpty()
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.size <= MIN_AUDIO_BYTES) return null

            val looksLikeAudio = contentType.startsWith("audio/") ||
                contentType.contains("mpeg") ||
                contentType.contains("octet-stream") ||
                (bytes.isNotEmpty() && bytes[0] != '<'.code.toByte())
            if (!looksLikeAudio) return null

            tempFile.writeBytes(bytes)
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            targetFile
        } catch (_: Exception) {
            runCatching { if (tempFile.exists()) tempFile.delete() }
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun playAudioFile(file: File, reqId: Long): Boolean {
        return try {
            if (reqId != requestSeq.get()) return false
            val player = MediaPlayer().apply {
                setAudioAttributes(buildSpeechAudioAttributes())
                setDataSource(file.absolutePath)
                setOnCompletionListener { mp ->
                    releasePlayerIfSame(mp)
                }
                setOnErrorListener { mp, _, _ ->
                    releasePlayerIfSame(mp)
                    true
                }
                prepare()
            }
            synchronized(audioLock) {
                if (reqId != requestSeq.get()) {
                    runCatching { player.release() }
                    return false
                }
                releaseMediaPlayerLocked()
                mediaPlayer = player
                player.start()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun speakWithSystemTts(
        word: String,
        reqId: Long,
        onFailure: ((String) -> Unit)?
    ) {
        if (reqId != requestSeq.get()) return
        if (ttsInitializing) {
            pendingTtsRequest = PendingTtsRequest(word, reqId, onFailure)
            return
        }
        val engine = tts
        if (!ttsReady || engine == null || !ttsLanguageSupported) {
            notifyFailure(onFailure)
            return
        }
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val result = runCatching {
            engine.speak(word, TextToSpeech.QUEUE_FLUSH, params, "suci_$reqId")
        }.getOrDefault(TextToSpeech.ERROR)
        if (result != TextToSpeech.SUCCESS) {
            notifyFailure(onFailure)
        }
    }

    private fun notifyFailure(onFailure: ((String) -> Unit)?) {
        val callback = onFailure ?: return
        scope.launch {
            withContext(Dispatchers.Main) {
                callback(FAILURE_MESSAGE)
            }
        }
    }

    private fun stopCurrentPlayback() {
        synchronized(audioLock) {
            releaseMediaPlayerLocked()
        }
        runCatching { tts?.stop() }
    }

    private fun releasePlayerIfSame(player: MediaPlayer) {
        synchronized(audioLock) {
            if (mediaPlayer === player) {
                releaseMediaPlayerLocked()
            } else {
                runCatching { player.release() }
            }
        }
    }

    private fun releaseMediaPlayerLocked() {
        val existing = mediaPlayer ?: return
        mediaPlayer = null
        runCatching {
            if (existing.isPlaying) {
                existing.stop()
            }
        }
        runCatching { existing.release() }
    }

    private fun buildSpeechAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    fun shutdown() {
        requestSeq.incrementAndGet()
        pendingTtsRequest = null
        stopCurrentPlayback()
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
        ttsInitializing = false
        scope.cancel()
    }

    companion object {
        private const val MIN_AUDIO_BYTES = 256
        const val FAILURE_MESSAGE = "未能播放发音：请检查网络连接，或确认设备媒体音量已开启 / 已安装语音引擎"

        fun buildDictVoiceUrl(word: String, accent: TtsAccent): String {
            val encoded = URLEncoder.encode(word.trim(), "UTF-8")
            val type = if (accent == TtsAccent.UK) 1 else 2
            return "https://dict.youdao.com/dictvoice?audio=$encoded&type=$type"
        }

        fun cacheFileName(word: String, accent: TtsAccent): String {
            val normalized = word.trim().lowercase(Locale.ROOT)
            val accentPrefix = if (accent == TtsAccent.UK) "uk" else "us"
            val safePrefix = normalized
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .take(24)
                .ifEmpty { "word" }
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$accentPrefix:$normalized".toByteArray(Charsets.UTF_8))
                .take(6)
                .joinToString("") { "%02x".format(it) }
            return "${accentPrefix}_${safePrefix}_${digest}.mp3"
        }
    }
}
