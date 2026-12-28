package com.damn.anotherglass.extensions.translate

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.LruCache
import androidx.core.graphics.createBitmap
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.logging.ALog
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.shared.translate.TranslateAPI
import com.damn.anotherglass.shared.translate.TranslateFrameData
import com.damn.anotherglass.shared.translate.TranslatedBlock
import com.damn.anotherglass.shared.translate.TranslationData
import com.damn.anotherglass.shared.translate.TranslationData.State
import com.damn.xray.core.Logger
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Translates what the camera of Glass sees. All of it happens on the phone, pictures are not
 * stored or sent anywhere. Main thread only.
 */
class TranslateExtension(private val service: GlassService, private val scope: CoroutineScope) {

    private val log = ALog(Logger.get(TAG))

    // Glass waits for the answer, unless the wearer stops the picture: then the last one matters
    private val frames = Channel<TranslateFrameData>(Channel.CONFLATED)
    private var job: Job? = null

    fun onFrame(frame: TranslateFrameData) {
        frames.trySend(frame)
        if (job == null) job = scope.launch {
            val session = Session()
            try {
                while (true) {
                    val next = withTimeoutOrNull(IDLE_MS) { frames.receive() } ?: break
                    service.keepAwake()
                    service.send(RPCMessage(TranslateAPI.ID, session.answer(next)))
                }
            } finally {
                session.close()
                if (job === currentCoroutineContext()[Job]) job = null // or there is a new one already
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        frames.tryReceive()
    }

    /** What is kept while Glass is translating, the recognizers take a lot of memory. */
    private inner class Session {
        private val reader = TextReader(service)
        private val identifier = lazy {
            LanguageIdentification.getClient(
                LanguageIdentificationOptions.Builder().setConfidenceThreshold(MIN_GUESS).build()
            )
        }
        private val translators = HashMap<Pair<String, String>, Translator>()
        private val translated = LruCache<Triple<String, String, String>, String>(500)
        private val vote = LanguageVote()

        private var script: Script? = null
        private var scriptAge = 0
        private var check: Job? = null
        /** What takes how long, for the log */
        private val steps = LinkedHashMap<String, Long>()
        private var stepStarted = 0L
        private val started = SystemClock.elapsedRealtime()
        /** The text could be in a script that the phone can't read yet. */
        private var isLearningToRead = false

        suspend fun answer(frame: TranslateFrameData): TranslationData = try {
            val started = SystemClock.elapsedRealtime()
            steps.clear()
            translate(frame).also {
                step("end")
                log.d(TAG, "${it.state}, ${it.language}, ${it.blocks.size} blocks, " +
                        "${frame.image?.size} bytes, ${SystemClock.elapsedRealtime() - started} ms: $steps")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) { // no Google Play services, or there is no space
            log.e(TAG, "Can't translate", e)
            result(State.Unsupported)
        }.apply { id = frame.id }

        private fun step(name: String) {
            val now = SystemClock.elapsedRealtime()
            if (steps.isNotEmpty()) steps[steps.keys.last()] = now - stepStarted
            steps[name] = 0
            stepStarted = now
        }

        private suspend fun translate(frame: TranslateFrameData): TranslationData {
            step("decode")
            if (frame.image == null) return result(State.NoText).also { warmUp() }
            val image = withContext(Dispatchers.Default) { decode(frame) } ?: return result(State.NoText)
            val from = service.settings.translateFrom.ifEmpty { null }
            val to = service.settings.translateTo.ifEmpty { Languages.ofPhone() }

            step("read")
            val found = read(image, from) ?: return result(State.Downloading)
            val (script, all) = found
            val blocks = if (script == null) emptyList() else all.filter { TextAnalysis.isReadable(it, script) }
            if (script == null || blocks.isEmpty())
                return result(if (isLearningToRead) State.Downloading else State.NoText)

            step("detect")
            val texts = blocks.map { block -> TextAnalysis.join(block.lines.map { it.text }, script) }
            val page = from ?: detect(script, texts) ?: return result(State.Detecting)
            val languages = coroutineScope {
                texts.map { async { if (from != null) from else languageOf(it, script, page, to) } }.awaitAll()
            }
            if (languages.all { it == to }) return result(State.SameLanguage, page)

            step("models")
            val downloaded = LanguageModels.downloaded.value ?: LanguageModels.refresh()
            // the few words in another language don't have to wait for the rest
            val usable = languages.map { it != to && it in downloaded && to in downloaded }
            if (usable.none { it }) {
                val language = languages.first { it != to }
                if (from == null && language == page && !frame.still && !vote.isSure) return result(State.Detecting)
                val missing = listOf(language, to).filter { it !in downloaded }
                return result(download(missing), missing.first())
            }
            step("translate")
            val translations = coroutineScope {
                texts.mapIndexed { i, text ->
                    async { if (usable[i]) translate(text, languages[i], to) else null }
                }.awaitAll()
            }
            return result(State.Translated, languages[usable.indexOf(true)]).apply {
                this.blocks = blocks.indices.filter { usable[it] }.map { i ->
                    val block = blocks[i]
                    TranslatedBlock().apply {
                        left = block.left
                        top = block.top
                        right = block.right
                        bottom = block.bottom
                        lines = block.lines.size
                        original = texts[i]
                        text = translations[i]
                    }
                }.toMutableList()
            }
        }

        private fun decode(frame: TranslateFrameData): Bitmap? =
            frame.image?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }

        /** null if the recognizers are not there yet. */
        private suspend fun read(image: Bitmap, from: String?): Pair<Script?, List<FoundBlock>>? {
            if (from != null) {
                val wanted = Languages.script(from)
                if (reader.available(listOf(wanted)).isEmpty()) return null
                return wanted to reader.read(image, listOf(wanted)).getValue(wanted)
            }
            // looking for all of them takes longer, so stay with the last one while it finds something
            val known = script ?: lastScript
            val found = HashMap<Script, List<FoundBlock>>()
            if (reader.available(listOf(known)).isNotEmpty()) {
                val blocks = reader.read(image, listOf(known)).getValue(known)
                if (TextAnalysis.isClear(known, blocks)) {
                    useScript(known)
                    if (++scriptAge >= CHECK_SCRIPT_EVERY) checkScriptLater(image, blocks)
                    return known to blocks
                }
                found[known] = blocks
            }
            val available = reader.available(Script.entries)
            isLearningToRead = available.size < Script.entries.size
                    && SystemClock.elapsedRealtime() - started < LEARNING_MS
            if (available.isEmpty()) return null
            found += reader.read(image, available - found.keys)
            val best = TextAnalysis.bestScript(found)
            if (best != null) useScript(best)
            return best to found[best].orEmpty()
        }

        private fun useScript(best: Script) {
            if (best != script) {
                vote.clear()
                scriptAge = 0
            }
            script = best
            lastScript = best
        }

        /** There can be another script now, with a few words that this one can read too. */
        private fun checkScriptLater(image: Bitmap, blocks: List<FoundBlock>) {
            if (check?.isActive == true) return
            scriptAge = 0
            val known = script ?: return
            // one after another, the next picture must not wait for it
            check = scope.launch {
                try {
                    val found = hashMapOf(known to blocks)
                    for (other in reader.available(Script.entries) - known) found += reader.read(image, listOf(other))
                    if (script == known) TextAnalysis.bestScript(found)?.let(::useScript)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log.w(TAG, "Can't check the script: ${e.message}")
                }
            }
        }

        /** Loads what is needed for the first picture, and then the rest. */
        private suspend fun warmUp() {
            val from = service.settings.translateFrom
            val likely = if (from.isEmpty()) lastScript else Languages.script(from)
            if (reader.available(listOf(likely)).isEmpty()) return
            val blank = createBitmap(64, 64)
            reader.read(blank, listOf(likely))
            if (from.isEmpty()) {
                script = script ?: likely
                checkScriptLater(blank, emptyList())
            }
        }

        private suspend fun detect(script: Script, texts: List<String>): String? {
            val onlyOne = when (script) {
                Script.Chinese -> "zh"
                Script.Japanese -> "ja"
                Script.Korean -> "ko"
                else -> null
            }
            if (onlyOne != null) return onlyOne.also { vote.add(mapOf(it to 2f)) }
            val downloaded = LanguageModels.downloaded.value.orEmpty()
            vote.add(guess(texts.joinToString("\n"), script).mapValues { (language, confidence) ->
                // short texts could be in several languages, and this one was needed before
                if (language in downloaded) confidence * 1.3f else confidence
            })
            return vote.winner
        }

        /** Signs can be in several languages, one below another. */
        private suspend fun languageOf(text: String, script: Script, page: String, to: String): String {
            // the names and slogans between other letters
            if (script != Script.Latin && TextAnalysis.nativeLetters(
                    if (script == Script.Japanese) Script.Chinese else script, text) == 0
                && (script != Script.Japanese || TextAnalysis.nativeLetters(script, text) == 0)) return to
            if (script != Script.Latin || text.length < MIN_BLOCK_LENGTH) return page
            val best = guess(text, script).maxByOrNull { it.value } ?: return page
            return if (best.value >= SURE_BLOCK) best.key else page
        }

        private suspend fun guess(text: String, script: Script): Map<String, Float> {
            val plain = if (TextAnalysis.isAllCaps(text)) text.lowercase() else text
            return identifier.value.identifyPossibleLanguages(plain).await().mapNotNull { guess ->
                Languages.fromDetected(guess.languageTag)
                    ?.takeIf { Languages.script(it) == script }
                    // most words are the same in Hindi, which is far more likely
                    ?.let { it to if (it == TranslateLanguage.MARATHI) guess.confidence * 0.6f else guess.confidence }
            }.toMap()
        }

        private suspend fun translate(text: String, from: String, to: String): String {
            val key = Triple(from, to, text)
            translated[key]?.let { return it }
            val translator = translators.getOrPut(from to to) {
                Translation.getClient(
                    TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build()
                )
            }
            val isCaps = TextAnalysis.isAllCaps(text)
            val result = translator.translate(if (isCaps) TextAnalysis.fromCaps(text, from) else text).await()
            return result.also { translated.put(key, it) }
        }

        fun close() {
            check?.cancel()
            reader.close()
            if (identifier.isInitialized()) identifier.value.close()
            translators.values.forEach { it.close() }
        }
    }

    private fun download(languages: List<String>): State {
        val missing = languages.filter { it !in LanguageModels.downloading.value }
        if (missing.isEmpty()) return State.Downloading
        if (!LanguageModels.isFreeToDownload(service)) return State.NeedsDownload
        missing.forEach { LanguageModels.download(service, it) }
        return State.Downloading
    }

    private fun result(state: State, language: String? = null) = TranslationData().also {
        it.state = state
        it.language = language?.let(Languages::name)
    }

    private companion object {
        const val TAG = "TranslateExtension"
        // most likely the wearer is still in the same country
        var lastScript = Script.Latin
        const val IDLE_MS = 60_000L
        const val LEARNING_MS = 60_000L // it doesn't get there without internet
        const val CHECK_SCRIPT_EVERY = 10
        const val MIN_GUESS = 0.1f
        const val MIN_BLOCK_LENGTH = 20
        const val SURE_BLOCK = 0.8f
    }
}
