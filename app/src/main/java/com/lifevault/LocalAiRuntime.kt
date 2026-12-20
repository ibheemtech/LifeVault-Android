package com.lifevault

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Conversation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class LocalAiRuntime(private val context: Context) : AutoCloseable {
    private var engine: Engine? = null
    private var conversation: Conversation? = null

    suspend fun load(modelFile: File) = withContext(Dispatchers.IO) {
        require(modelFile.exists() && modelFile.isFile && modelFile.length() > 0L) {
            "Choose a valid .litertlm model file first."
        }
        closeInternal()
        val created = Engine(
            EngineConfig(
                modelPath = modelFile.absolutePath,
                backend = Backend.CPU(),
                cacheDir = context.cacheDir.absolutePath
            )
        )
        try {
            created.initialize()
            engine = created
            conversation = created.createConversation()
        } catch (error: Throwable) {
            created.close()
            throw error
        }
    }

    suspend fun ask(prompt: String): String = withContext(Dispatchers.IO) {
        val active = conversation ?: error("Load an on-device model before chatting.")
        val answer = active.sendMessage(prompt).toString()
        answer.ifBlank { "The local model returned an empty response. Try asking again." }
    }

    private fun closeInternal() {
        runCatching { conversation?.close() }
        conversation = null
        runCatching { engine?.close() }
        engine = null
    }

    override fun close() = closeInternal()
}
