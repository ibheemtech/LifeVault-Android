package com.lifevault

import android.content.Context

/** Standard Android build intentionally keeps the optional QVAC runtime out. */
object OfflineTranslation {
    fun isSupported(): Boolean = false

    suspend fun translate(
        context: Context,
        text: String,
        source: String,
        target: String,
        onProgress: (String) -> Unit = {},
    ): String {
        throw UnsupportedOperationException(
            "Offline translation requires the QVAC Android 10+ ARM64 build."
        )
    }
}
