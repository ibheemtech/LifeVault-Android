package com.lifevault

import android.content.Context

/** Flavor adapter used by the shared Translator screen. */
object OfflineTranslation {
    fun isSupported(): Boolean = QvacOfflineTranslator.isSupported()

    suspend fun translate(
        context: Context,
        text: String,
        source: String,
        target: String,
        onProgress: (String) -> Unit = {},
    ): String = QvacOfflineTranslator.translate(
        context = context,
        text = text,
        source = source,
        target = target,
        onProgress = onProgress,
    )
}
