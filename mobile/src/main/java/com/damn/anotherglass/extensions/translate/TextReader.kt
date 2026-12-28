package com.damn.anotherglass.extensions.translate

import android.content.Context
import android.graphics.Bitmap
import com.damn.anotherglass.logging.ALog
import com.damn.xray.core.Logger
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await

/** Finds text in pictures, with the recognizers of Google Play services. */
internal class TextReader(private val context: Context) {

    private val recognizers = HashMap<Script, TextRecognizer>()
    private val ready = HashSet<Script>()
    private val requested = HashSet<Script>()

    /** The [scripts] that can be read now. Gets the others, that are a few MB each. */
    suspend fun available(scripts: Collection<Script>): Set<Script> {
        val client = ModuleInstall.getClient(context)
        for (script in scripts) {
            if (script in ready) continue
            if (client.areModulesAvailable(recognizer(script)).await().areModulesAvailable()) ready += script
            else if (requested.add(script)) {
                log.i(TAG, "Getting the recognizer for $script")
                client.installModules(request(recognizer(script)))
                    .addOnFailureListener {
                        log.e(TAG, "Can't get the recognizer for $script", it)
                        requested -= script // on the main thread, as the rest
                    }
            }
        }
        return ready intersect scripts.toSet()
    }

    suspend fun read(image: Bitmap, scripts: Collection<Script>): Map<Script, List<FoundBlock>> = coroutineScope {
        val input = InputImage.fromBitmap(image, 0)
        scripts
            .map { script -> script to async { convert(recognizer(script).process(input).await(), image) } }
            .associate { (script, blocks) -> script to blocks.await() }
    }

    private fun recognizer(script: Script) = recognizers.getOrPut(script) { create(script) }

    private fun convert(text: Text, image: Bitmap): List<FoundBlock> = text.textBlocks.mapNotNull { block ->
        val box = block.boundingBox ?: return@mapNotNull null
        FoundBlock(
            // it is 0 if the recognizer is too old to tell
            block.lines.map { FoundLine(it.text, if (it.confidence > 0) it.confidence else 1f) },
            (box.left.toFloat() / image.width).coerceIn(0f, 1f),
            (box.top.toFloat() / image.height).coerceIn(0f, 1f),
            (box.right.toFloat() / image.width).coerceIn(0f, 1f),
            (box.bottom.toFloat() / image.height).coerceIn(0f, 1f)
        )
    }

    fun close() {
        recognizers.values.forEach { it.close() }
        recognizers.clear()
        requested.clear()
    }

    companion object {
        private const val TAG = "TextReader"
        private val log = ALog(Logger.get(TAG))

        private fun create(script: Script): TextRecognizer = TextRecognition.getClient(
            when (script) {
                Script.Latin -> TextRecognizerOptions.DEFAULT_OPTIONS
                Script.Chinese -> ChineseTextRecognizerOptions.Builder().build()
                Script.Japanese -> JapaneseTextRecognizerOptions.Builder().build()
                Script.Korean -> KoreanTextRecognizerOptions.Builder().build()
                Script.Devanagari -> DevanagariTextRecognizerOptions.Builder().build()
            }
        )

        private fun request(recognizer: TextRecognizer) =
            ModuleInstallRequest.newBuilder().addApi(recognizer).build()

        /** Returns when it is on its way, Google Play services do the rest. */
        suspend fun install(context: Context, script: Script) {
            val recognizer = create(script)
            try {
                ModuleInstall.getClient(context).installModules(request(recognizer)).await()
            } finally {
                recognizer.close()
            }
        }
    }
}
