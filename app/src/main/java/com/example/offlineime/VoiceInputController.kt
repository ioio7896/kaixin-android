package com.example.offlineime

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper
import java.io.IOException
import java.util.ArrayList
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Captures audio continuously while a separate worker recognizes bounded segments. */
internal class VoiceInputController : AutoCloseable {
    companion object {
        private const val SAMPLE_RATE: Int = 16000
        // 100 ms blocks cut first-word latency in half compared with 200 ms blocks.
        private const val SAMPLES_PER_BLOCK: Int = 1600
        // About one minute of PCM; never let a slow model grow memory indefinitely.
        private const val MAX_QUEUED_BLOCKS: Int = 600
        private const val BLOCK_POOL_SIZE: Int = 16
        // Bound the final IPC payload while allowing much longer than 30 seconds.
        private const val MAX_TEXT_LENGTH: Int = 20_000
        // Keep the loaded NCNN voice model warm across consecutive utterances, then release when
        // idle.
        private const val IDLE_RELEASE_DELAY_MS: Long = 60_000L
        private const val QUICK_RELEASE_DELAY_MS: Long = 20_000L
        private const val SPEECH_RMS_THRESHOLD: Float = 0.012f
        private const val SHORT_PAUSE_COMMA_MS: Int = 520
        private const val LOW_SIGNAL_WARNING_MS: Long = 4_000L

        private fun formatSegment(
            raw: String?,
            clauseBreaks: List<Int>,
            config: Config,
            endSentence: Boolean,
        ): String {
            if (raw == null || raw.isEmpty()) return ""
            val withCommas: String =
                VoiceTextPostProcessor.insertClauseCommas(raw, clauseBreaks, config.autoPunctuation)
            val processed: String =
                VoiceTextPostProcessor.process(
                    withCommas,
                    config.spokenPunctuation,
                    config.smartNumbers,
                )
            if (!endSentence) return processed
            val sb = StringBuilder(processed)
            VoiceTextPostProcessor.finishSentence(sb, config.autoPunctuation)
            return sb.toString()
        }
    }

    class Config {
        @JvmField val rule2SilenceSec: Float
        @JvmField val autoPunctuation: Boolean
        @JvmField val spokenPunctuation: Boolean
        @JvmField val smartNumbers: Boolean
        @JvmField val silenceTimeoutSec: Int
        @JvmField val segmentCommitMode: Boolean
        @JvmField val hotwordsText: String
        @JvmField val hotwordsScore: Float

        constructor(
            rule2SilenceSec: Float,
            autoPunctuation: Boolean,
            spokenPunctuation: Boolean,
            smartNumbers: Boolean,
            silenceTimeoutSec: Int,
            segmentCommitMode: Boolean,
            hotwordsText: String?,
            hotwordsScore: Float,
        ) {
            this.rule2SilenceSec = rule2SilenceSec
            this.autoPunctuation = autoPunctuation
            this.spokenPunctuation = spokenPunctuation
            this.smartNumbers = smartNumbers
            this.silenceTimeoutSec = silenceTimeoutSec
            this.segmentCommitMode = segmentCommitMode
            this.hotwordsText = (hotwordsText ?: "")
            this.hotwordsScore = hotwordsScore
        }
    }

    interface Listener {
        fun onVoiceListening()

        fun onVoiceAudioState(
            level: Float,
            elapsedMs: Long,
            paused: Boolean,
            lowSignalWarning: Boolean,
        )

        fun onVoicePartial(text: String)

        fun onVoiceSegmentCommit(segment: String)

        fun onVoiceDraining(message: String)

        fun onVoiceComplete(text: String, warning: String)

        fun onVoiceError(message: String)
    }

    private val context: Context
    private val listener: Listener
    private val main: Handler = Handler(Looper.getMainLooper())
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
    private val idleReleaseTask: Runnable = Runnable { releaseModelIfIdle() }
    @Volatile private var active: Session? = null
    private val sessionGeneration: AtomicLong = AtomicLong()
    @Volatile private var closed: Boolean = false
    // Owned exclusively by the single worker thread.
    private var cachedModel: OfflineVoiceModel? = null

    private class AudioBlock {
        @JvmField val pcm = ShortArray(SAMPLES_PER_BLOCK)
        @JvmField var length: Int = 0
    }

    private class Session {
        @JvmField val config: Config
        @JvmField val audio: ArrayBlockingQueue<AudioBlock> = ArrayBlockingQueue(MAX_QUEUED_BLOCKS)
        @JvmField
        val freeBlocks: ArrayBlockingQueue<AudioBlock> = ArrayBlockingQueue(BLOCK_POOL_SIZE)
        @JvmField val clearRequested: AtomicBoolean = AtomicBoolean()
        @JvmField val backspaceRequests: AtomicInteger = AtomicInteger()
        @Volatile @JvmField var canceled: Boolean = false
        @Volatile @JvmField var finishing: Boolean = false
        @Volatile @JvmField var paused: Boolean = false
        @Volatile @JvmField var captureDone: Boolean = false
        @Volatile @JvmField var consumerDone: Boolean = false
        @Volatile @JvmField var hasRecognizedText: Boolean = false
        @Volatile @JvmField var autoSilentStop: Boolean = false
        @Volatile @JvmField var committedSegments: Int = 0
        @Volatile @JvmField var warning: String = ""
        @JvmField var recorder: AudioRecord? = null
        // Accessed only under this session's monitor.
        @JvmField var noiseSuppressor: NoiseSuppressor? = null
        @JvmField var gainControl: AutomaticGainControl? = null

        constructor(config: Config) {
            this.config = config
        }

        fun obtainBlock(): AudioBlock {
            val recycled: AudioBlock? = freeBlocks.poll()
            return (if (recycled != null) recycled else AudioBlock())
        }

        fun recycleBlock(block: AudioBlock?) {
            if (block != null) freeBlocks.offer(block)
        }

        @Synchronized
        fun requestStop(cancel: Boolean) {
            if (cancel) canceled = true else finishing = true
            val recorder = recorder
            if (
                recorder != null &&
                    recorder.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING
            ) {
                try {
                    recorder.stop()
                } catch (ignored: IllegalStateException) {}
            }
        }

        @Synchronized
        fun releaseAudioEffectsAndRecorder(device: AudioRecord?) {
            if (noiseSuppressor != null) {
                try {
                    noiseSuppressor?.release()
                } catch (ignored: RuntimeException) {}
                noiseSuppressor = null
            }
            if (gainControl != null) {
                try {
                    gainControl?.release()
                } catch (ignored: RuntimeException) {}
                gainControl = null
            }
            if (device != null) {
                if (device.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                    try {
                        device.stop()
                    } catch (ignored: IllegalStateException) {}
                }
                if (recorder == device) recorder = null
                try {
                    device.release()
                } catch (ignored: RuntimeException) {}
            }
        }
    }

    constructor(context: Context, listener: Listener) {
        this.context = context.applicationContext
        this.listener = listener
    }

    fun start(config: Config) {
        cancel()
        if (closed) return
        main.removeCallbacks(idleReleaseTask)
        val session = Session(config)
        active = session
        sessionGeneration.incrementAndGet()
        worker.execute({ run(session) })
    }

    fun finish() {
        active?.requestStop(false)
    }

    fun setPaused(paused: Boolean) {
        val session: Session? = active
        if (session != null && !session.canceled && !session.finishing) {
            session.paused = paused
        }
    }

    fun isPaused(): Boolean {
        val session: Session? = active
        return session != null && session.paused
    }

    fun clearRecognized() {
        val session: Session? = active
        if (session != null && !session.canceled && !session.finishing) {
            session.clearRequested.set(true)
        }
    }

    fun backspaceRecognized() {
        val session: Session? = active
        if (session != null && !session.canceled && !session.finishing) {
            session.backspaceRequests.incrementAndGet()
        }
    }

    fun cancel() {
        val session: Session? = active
        active = null
        if (session != null) {
            session.requestStop(true)
            scheduleIdleRelease(IDLE_RELEASE_DELAY_MS)
        }
    }

    /** Shortens cached model retention when leaving an input field. */
    fun scheduleQuickRelease() {
        if (active == null && !closed) scheduleIdleRelease(QUICK_RELEASE_DELAY_MS)
    }

    /** Releases the cached NCNN model when no recording session is active (e.g., onTrimMemory). */
    fun trimMemory() {
        main.removeCallbacks(idleReleaseTask)
        if (!closed) releaseModelIfIdle()
    }

    private fun scheduleIdleRelease(delayMs: Long) {
        main.removeCallbacks(idleReleaseTask)
        if (!closed) main.postDelayed(idleReleaseTask, delayMs)
    }

    private fun releaseModelIfIdle() {
        if (closed) return
        val generation: Long = sessionGeneration.get()
        try {
            worker.execute({ if (sessionGeneration.get() == generation) disposeCachedModel() })
        } catch (ignored: RuntimeException) {}
    }

    private fun acquireModel(): OfflineVoiceModel {
        if (cachedModel == null) cachedModel = OfflineVoiceModel(context.getAssets())
        return checkNotNull(cachedModel)
    }

    private fun disposeCachedModel() {
        if (cachedModel != null) {
            cachedModel?.close()
            cachedModel = null
        }
    }

    private fun post(session: Session, callback: Runnable) {
        main.post({ if (!closed && active === session && !session.canceled) callback.run() })
    }

    private fun interruptCapture(session: Session, warning: String) {
        synchronized(session) {
            if (session.canceled || session.finishing) return
            session.warning = warning
            session.requestStop(false)
        }
        if (warning.isNotEmpty()) {
            post(session, { listener.onVoiceDraining(warning + "，正在处理已录语音…") })
        }
    }

    private fun requestTransientAudioFocus(
        audioManager: AudioManager?,
        session: Session,
    ): AudioFocusRequest? {
        if (audioManager == null) return null
        try {
            val request: AudioFocusRequest =
                AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener({ focusChange ->
                        if (
                            focusChange == AudioManager.AUDIOFOCUS_LOSS ||
                                focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                        ) {
                            interruptCapture(session, "录音被其他应用中断")
                        }
                    })
                    .build()
            val granted: Int = audioManager.requestAudioFocus(request)
            return (if (granted == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) request else null)
        } catch (ignored: RuntimeException) {
            return null
        }
    }

    private fun abandonAudioFocus(audioManager: AudioManager?, request: AudioFocusRequest?) {
        if (audioManager == null || request == null) return
        try {
            audioManager.abandonAudioFocusRequest(request)
        } catch (ignored: RuntimeException) {}
    }

    private fun openRecorder(): AudioRecord {
        // Permission may have changed while the recognition worker was starting.
        if (
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            throw SecurityException("permission denied")
        }
        val minBuffer: Int =
            AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        if (minBuffer <= 0) throw IOException("麦克风不可用")
        val bufferBytes: Int = Math.max(minBuffer, SAMPLE_RATE * 4)
        val sources: IntArray =
            intArrayOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
        for (source in sources) {
            var candidate: AudioRecord? = null
            try {
                candidate =
                    AudioRecord(
                        source,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferBytes,
                    )
                if (candidate.getState() == AudioRecord.STATE_INITIALIZED) return candidate
            } catch (ignored: IllegalArgumentException) {}
            if (candidate != null) {
                try {
                    candidate.release()
                } catch (ignored: RuntimeException) {}
            }
        }
        throw IOException("麦克风不可用")
    }

    private fun attachAudioEffects(session: Session, recorder: AudioRecord) {
        val audioSessionId: Int = recorder.getAudioSessionId()
        if (audioSessionId == AudioManager.ERROR) return
        try {
            if (NoiseSuppressor.isAvailable()) {
                val ns: NoiseSuppressor? = NoiseSuppressor.create(audioSessionId)
                if (ns != null) {
                    ns.setEnabled(true)
                    session.noiseSuppressor = ns
                }
            }
        } catch (ignored: RuntimeException) {}
        try {
            if (AutomaticGainControl.isAvailable()) {
                val agc: AutomaticGainControl? = AutomaticGainControl.create(audioSessionId)
                if (agc != null) {
                    agc.setEnabled(true)
                    session.gainControl = agc
                }
            }
        } catch (ignored: RuntimeException) {}
    }

    private fun capture(session: Session, recorder: AudioRecord) {
        var elapsedMs: Long = 0L
        var zeroSignalMs: Long = 0L
        var continuousSilenceMs: Long = 0L
        val timeoutMs: Long =
            (if (session.config.silenceTimeoutSec > 0) session.config.silenceTimeoutSec * 1000L
            else 0L)
        try {
            while (!session.canceled && !session.finishing) {
                val block: AudioBlock = session.obtainBlock()
                val count: Int = recorder.read(block.pcm, 0, block.pcm.size)
                if (session.canceled) {
                    session.recycleBlock(block)
                    break
                }
                if (count < 0) {
                    session.recycleBlock(block)
                    if (!session.finishing) interruptCapture(session, "麦克风读取中断")
                    break
                }
                if (count == 0) {
                    session.recycleBlock(block)
                    continue
                }
                if (session.paused) {
                    session.recycleBlock(block)
                    continuousSilenceMs = 0L
                    val reportElapsed: Long = elapsedMs
                    post(session, { listener.onVoiceAudioState(0f, reportElapsed, true, false) })
                    continue
                }
                block.length = count
                val blockMs: Long = (count * 1000L) / SAMPLE_RATE
                elapsedMs += blockMs
                var sumSq: Double = 0.0
                var maxAbs: Int = 0
                for (i in 0 until count) {
                    val s = block.pcm[i].toInt()
                    val abs: Int = (if (s < 0) -s else s)
                    if (abs > maxAbs) maxAbs = abs
                    sumSq += (s).toDouble() * s
                }
                val rms: Float = (Math.sqrt(sumSq / count)).toFloat() / 32768.0f
                val visualLevel: Float =
                    Math.min(1f, (Math.pow(Math.min(1f, rms * 9.0f).toDouble(), 0.72)).toFloat())
                if (maxAbs == 0) zeroSignalMs += blockMs else zeroSignalMs = 0L
                if (rms >= SPEECH_RMS_THRESHOLD) continuousSilenceMs = 0L
                else continuousSilenceMs += blockMs
                val levelOut: Float = visualLevel
                val elapsedOut: Long = elapsedMs
                val lowSignal: Boolean =
                    zeroSignalMs >= LOW_SIGNAL_WARNING_MS && !session.hasRecognizedText
                post(
                    session,
                    { listener.onVoiceAudioState(levelOut, elapsedOut, false, lowSignal) },
                )
                if (!session.audio.offer(block)) {
                    interruptCapture(session, "设备处理较慢，已停止录音")
                    // Preserve the block already read before ending capture.
                    while (
                        !session.canceled &&
                            !session.consumerDone &&
                            !session.audio.offer(block, 100, TimeUnit.MILLISECONDS)
                    ) {}
                    break
                }
                if (timeoutMs > 0 && continuousSilenceMs >= timeoutMs) {
                    session.autoSilentStop = true
                    session.requestStop(false)
                    break
                }
            }
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            interruptCapture(session, "录音被中断")
        } catch (error: RuntimeException) {
            interruptCapture(session, "麦克风不可用")
        } catch (error: OutOfMemoryError) {
            interruptCapture(session, "麦克风不可用")
        } finally {
            try {
                session.releaseAudioEffectsAndRecorder(recorder)
            } finally {
                session.captureDone = true
            }
        }
    }

    private fun run(session: Session) {
        val audioManager: AudioManager? =
            (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)
        var focusRequest: AudioFocusRequest? = null
        var recorder: AudioRecord? = null
        var captureThread: Thread? = null
        var captureStarted: Boolean = false
        var bestEffort: String = ""
        try {
            if (session.canceled) return
            if (session.finishing) {
                post(session, { listener.onVoiceComplete("", "") })
                return
            }
            if (
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
                    PackageManager.PERMISSION_GRANTED
            )
                throw SecurityException("permission denied")
            // Request transient audio focus and open the microphone BEFORE loading the model so
            // opening syllables are buffered immediately instead of dropped during cold start.
            focusRequest = requestTransientAudioFocus(audioManager, session)
            recorder = openRecorder()
            synchronized(session) {
                if (session.canceled) return
                if (session.finishing) {
                    post(session, { listener.onVoiceComplete("", "") })
                    return
                }
                session.recorder = recorder
                attachAudioEffects(session, recorder)
                recorder.startRecording()
                if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
                    throw IOException("麦克风未能启动")
            }
            val captureDevice: AudioRecord = recorder
            captureThread = Thread({ capture(session, captureDevice) }, "offline-voice-capture")
            captureThread.setDaemon(true)
            captureThread.start()
            captureStarted = true
            post(session, listener::onVoiceListening)
            val model: OfflineVoiceModel = acquireModel()
            if (session.canceled) return
            model.beginRecording(
                session.config.rule2SilenceSec,
                session.config.hotwordsText,
                session.config.hotwordsScore,
            )
            val completed = StringBuilder()
            val clauseBreaks: MutableList<Int> = ArrayList()
            var previousPreview: String = ""
            var currentText: String = ""
            var editedTail: Boolean = false
            val samples = FloatArray(SAMPLES_PER_BLOCK)
            while (!session.canceled) {
                val block: AudioBlock? = session.audio.poll(60, TimeUnit.MILLISECONDS)
                val inputDrained: Boolean =
                    block == null && session.captureDone && session.audio.isEmpty()
                if (session.clearRequested.getAndSet(false)) {
                    completed.setLength(0)
                    clauseBreaks.clear()
                    currentText = ""
                    editedTail = false
                    session.hasRecognizedText = session.committedSegments > 0
                    model.resetSegment()
                    bestEffort = ""
                    previousPreview = ""
                    post(session, { listener.onVoicePartial("") })
                }
                var backspaces: Int = session.backspaceRequests.getAndSet(0)
                if (backspaces > 0 && (completed.length > 0 || currentText.isNotEmpty())) {
                    if (currentText.isNotEmpty()) {
                        // Keep the formatted preview before resetting the decoder's partial
                        // hypothesis.
                        completed.append(currentText)
                        currentText = ""
                        clauseBreaks.clear()
                        model.resetSegment()
                    }
                    var end: Int = completed.length
                    while (backspaces-- > 0 && end > 0) {
                        end = GraphemeUtils.previousClusterStart(completed, end)
                    }
                    completed.setLength(end)
                    editedTail = true
                    val updated: String = completed.toString()
                    session.hasRecognizedText =
                        updated.isNotEmpty() || session.committedSegments > 0
                    bestEffort = updated
                    previousPreview = updated
                    post(session, { listener.onVoicePartial(updated) })
                }
                if (block == null) {
                    if (inputDrained) break
                    continue
                }
                val count: Int = block.length
                for (i in 0 until count) samples[i] = block.pcm[i] / 32768.0f
                session.recycleBlock(block)
                val currentRaw: String = model.accept(samples, count, false)
                if (
                    session.config.autoPunctuation &&
                        currentRaw.length >= 4 &&
                        model.trailingSilenceMs() >= SHORT_PAUSE_COMMA_MS
                ) {
                    val len: Int = currentRaw.length
                    if (clauseBreaks.isEmpty() || clauseBreaks[clauseBreaks.size - 1] < len) {
                        clauseBreaks.add(len)
                    }
                }
                val endpoint: Int = model.endpointKind()
                if (endpoint != 0) {
                    model.resetSegment()
                    val segment: String =
                        formatSegment(currentRaw, clauseBreaks, session.config, endpoint == 1)
                    if (segment.isNotEmpty()) {
                        completed.append(segment)
                        editedTail = false
                        session.hasRecognizedText = true
                    }
                    if (session.config.segmentCommitMode && completed.length > 0) {
                        val committedSegment: String = completed.toString()
                        completed.setLength(0)
                        session.committedSegments++
                        post(session, { listener.onVoiceSegmentCommit(committedSegment) })
                    }
                    currentText = ""
                    clauseBreaks.clear()
                    if (completed.length >= MAX_TEXT_LENGTH) interruptCapture(session, "听写文字已达长度上限")
                } else {
                    currentText = formatSegment(currentRaw, clauseBreaks, session.config, false)
                }
                val preview: String = completed.toString() + currentText
                if (preview.isNotEmpty()) session.hasRecognizedText = true
                bestEffort = preview
                if (preview != previousPreview) {
                    previousPreview = preview
                    post(session, { listener.onVoicePartial(preview) })
                }
            }
            if (!session.canceled) {
                val tailRaw: String = model.accept(null, 0, true)
                val tail: String = formatSegment(tailRaw, clauseBreaks, session.config, true)
                if (tail.isNotEmpty()) session.hasRecognizedText = true
                completed.append(tail)
                if (!session.config.segmentCommitMode && tail.isEmpty() && !editedTail) {
                    VoiceTextPostProcessor.finishSentence(completed, session.config.autoPunctuation)
                }
                val finalText: String = completed.toString()
                var warning: String = session.warning
                if (
                    warning.isEmpty() &&
                        finalText.isEmpty() &&
                        session.autoSilentStop &&
                        session.committedSegments == 0
                ) {
                    warning = "未检测到说话，已自动停止"
                }
                val outText: String = finalText
                val outWarning: String = warning
                post(session, { listener.onVoiceComplete(outText, outWarning) })
            }
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            reportFailure(session, bestEffort, "语音输入已中断")
        } catch (error: SecurityException) {
            reportFailure(session, bestEffort, "麦克风权限不可用，请在系统设置中允许")
        } catch (error: Exception) {
            disposeCachedModel()
            reportFailure(session, bestEffort, "语音识别中断")
        } catch (error: LinkageError) {
            disposeCachedModel()
            reportFailure(session, bestEffort, "语音识别中断")
        } catch (error: OutOfMemoryError) {
            disposeCachedModel()
            reportFailure(session, bestEffort, "语音识别中断")
        } finally {
            session.consumerDone = true
            session.requestStop(false)
            if (captureStarted && captureThread != null) {
                try {
                    captureThread.join(3000)
                } catch (error: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            } else if (recorder != null) {
                session.releaseAudioEffectsAndRecorder(recorder)
                session.captureDone = true
            }
            abandonAudioFocus(audioManager, focusRequest)
            if (closed) disposeCachedModel()
            else {
                cachedModel?.endRecording()
                scheduleIdleRelease(IDLE_RELEASE_DELAY_MS)
            }
        }
    }

    private fun reportFailure(session: Session, partial: String, message: String) {
        if (partial.isEmpty()) post(session, { listener.onVoiceError(message) })
        else post(session, { listener.onVoiceComplete(partial, message) })
    }

    override fun close() {
        closed = true
        main.removeCallbacks(idleReleaseTask)
        cancel()
        try {
            worker.execute(this::disposeCachedModel)
        } catch (ignored: RuntimeException) {}
        worker.shutdown()
    }
}
