package com.lifevault

import android.content.Context
import android.os.Build
import io.tether.qvac.sdk.QvacClient
import io.tether.qvac.sdk.QvacProgressEvent
import io.tether.qvac.sdk.barekit.AndroidServiceTransport
import io.tether.qvac.sdk.models
import io.tether.qvac.sdk.translation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Offline English/Hausa/Igbo/Yoruba translation using the compact AfriNano
 * Bergamot packs. This class exists only in the qvac product flavor.
 *
 * The tiny packs are downloaded on first use and retained in QVAC's model
 * cache. Translation runs locally after that; no translation text is sent to
 * the online translation endpoint.
 */
object QvacOfflineTranslator {
    private const val MODEL_BASE =
        "https://huggingface.co/qvac/TranslatePsy-AfriNano/resolve/main"
    private const val MODEL_SIZE = "Tiny"

    private val operationMutex = Mutex()

    fun isSupported(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            Build.SUPPORTED_ABIS.any { it == "arm64-v8a" }

    suspend fun translate(
        context: Context,
        text: String,
        source: String,
        target: String,
        onProgress: (String) -> Unit = {},
    ): String = operationMutex.withLock {
        require(isSupported()) { "Offline translation requires Android 10 or later on a 64-bit ARM device." }
        require(text.isNotBlank()) { "Enter text to translate." }
        require(source in SUPPORTED_LANGUAGES && target in SUPPORTED_LANGUAGES) {
            "This language is not supported by the offline translation model."
        }
        require(source != target) { "Choose two different languages." }

        val client = QvacClient(AndroidServiceTransport.connect(context.applicationContext))
        try {
            if (source == "en") {
                translateWithPack(client, text, "en-xx", source, target, onProgress)
            } else if (target == "en") {
                translateWithPack(client, text, "xx-en", source, target, onProgress)
            } else {
                // AfriNano packs translate through English; the two model legs
                // are loaded/unloaded sequentially to keep peak memory lower.
                onProgress("Translating to English offline…")
                val english = translateWithPack(
                    client, text, "xx-en", source, "en", onProgress
                )
                onProgress("Translating into the selected language offline…")
                translateWithPack(
                    client, english, "en-xx", "en", target, onProgress
                )
            }
        } finally {
            client.close()
        }
    }

    private suspend fun translateWithPack(
        client: QvacClient,
        text: String,
        direction: String,
        source: String,
        target: String,
        onProgress: (String) -> Unit,
    ): String {
        val modelSource =
            "$MODEL_BASE/$direction/$MODEL_SIZE/intgemm/model.intgemm.alphas.bin?download=true"
        // QVAC requires explicit vocabulary sources for HTTP(S) model URLs.
        // AfriNano keeps one shared SentencePiece vocabulary beside each
        // directional model file on Hugging Face.
        val vocabularySource =
            "$MODEL_BASE/$direction/$MODEL_SIZE/intgemm/vocab.spm"
        val config = buildJsonObject {
            put("engine", "Bergamot")
            put("from", source)
            put("to", target)
            put("srcVocabSrc", vocabularySource)
            put("dstVocabSrc", vocabularySource)
            put("beamSize", 1)
            put("normalize", 1)
            if (direction == "en-xx") put("targetTag", true)
        }

        var modelId: String? = null
        var lastPercent = -1
        try {
            onProgress("Preparing offline language model…")
            client.models.loadWithProgress(
                source = modelSource,
                modelType = "nmt",
                modelName = "TranslatePsy-AfriNano-$direction-$MODEL_SIZE",
                modelConfig = config,
            ).collect { event ->
                when (event) {
                    is QvacProgressEvent.Progress -> {
                        val percent = event.value.percentage.toInt().coerceIn(0, 100)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress("Downloading offline model: $percent%")
                        }
                    }
                    is QvacProgressEvent.Result -> {
                        check(event.value.success) {
                            event.value.error ?: "Could not load the offline language model."
                        }
                        modelId = event.value.modelId
                    }
                }
            }

            val loadedId = requireNotNull(modelId) {
                "The offline language model did not finish loading."
            }
            onProgress("Translating offline…")
            val result = client.translation.run(
                from = source,
                modelId = loadedId,
                modelType = "nmt",
                stream = false,
                text = text,
                to = target,
            ).text().trim()
            check(result.isNotBlank()) { "The offline model returned an empty translation." }
            return result
        } catch (error: CancellationException) {
            throw error
        } finally {
            modelId?.let { id ->
                runCatching { client.models.unload(id, clearStorage = false) }
            }
        }
    }

    private val SUPPORTED_LANGUAGES = setOf("en", "ha", "ig", "yo")
}
