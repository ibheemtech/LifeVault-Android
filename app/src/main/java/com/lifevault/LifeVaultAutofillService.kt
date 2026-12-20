package com.lifevault

import android.app.assist.AssistStructure
import android.os.CancellationSignal
import android.service.autofill.*
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import kotlinx.coroutines.runBlocking
import java.util.Locale

class LifeVaultAutofillService : AutofillService() {
    private data class Fields(
        var usernameId: AutofillId? = null,
        var passwordId: AutofillId? = null,
        var usernameValue: String = "",
        var passwordValue: String = "",
        var domain: String = "",
        var title: String = ""
    )

    override fun onFillRequest(request: FillRequest, cancellationSignal: CancellationSignal, callback: FillCallback) {
        try {
            val structure = request.fillContexts.lastOrNull()?.structure
            if (structure == null) { callback.onSuccess(null); return }
            val fields = inspect(structure)
            if (fields.usernameId == null && fields.passwordId == null) { callback.onSuccess(null); return }

            val builder = FillResponse.Builder()
            val credentials = runBlocking { EncryptedPasswordStore.list(this@LifeVaultAutofillService) }
            val host = normalizeHost(fields.domain)
            val activityPackage = structure.activityComponent?.packageName.orEmpty()
            credentials.filter { credential ->
                val rawSaved = credential.website.trim().lowercase(Locale.ROOT)
                val savedHost = normalizeHost(rawSaved)
                val webMatch = host.isNotBlank() && savedHost.isNotBlank() &&
                    (host == savedHost || host.endsWith(".$savedHost") || savedHost.endsWith(".$host"))
                val appMatch = activityPackage.isNotBlank() && (
                    rawSaved == "app://$activityPackage" ||
                    rawSaved == "android://$activityPackage" ||
                    rawSaved == activityPackage
                )
                webMatch || appMatch
            }.take(5).forEach { credential ->
                val presentation = RemoteViews(packageName, R.layout.autofill_suggestion).apply {
                    setTextViewText(R.id.autofill_title, credential.title)
                    setTextViewText(R.id.autofill_subtitle, credential.username.ifBlank { "Saved login" })
                }
                val dataset = Dataset.Builder(presentation)
                fields.usernameId?.let { dataset.setValue(it, AutofillValue.forText(credential.username)) }
                fields.passwordId?.let { dataset.setValue(it, AutofillValue.forText(credential.password)) }
                builder.addDataset(dataset.build())
            }
            fields.passwordId?.let { passwordId ->
                val saveInfo = if (fields.usernameId != null) {
                    SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD, arrayOf(passwordId))
                        .setOptionalIds(arrayOf(fields.usernameId!!)).build()
                } else SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_PASSWORD, arrayOf(passwordId)).build()
                builder.setSaveInfo(saveInfo)
            }
            callback.onSuccess(builder.build())
        } catch (_: Exception) { callback.onSuccess(null) }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        try {
            val structure = request.fillContexts.lastOrNull()?.structure
            if (structure == null) { callback.onFailure("No login form was available to save."); return }
            val fields = inspect(structure)
            if (fields.passwordValue.isBlank()) { callback.onFailure("No password was detected."); return }
            val activityPackage = structure.activityComponent?.packageName.orEmpty()
            val browserPackages = setOf(
                "com.android.chrome", "com.sec.android.app.sbrowser", "org.mozilla.firefox",
                "com.brave.browser", "com.microsoft.emmx", "com.opera.browser",
                "com.duckduckgo.mobile.android"
            )
            val domain = normalizeHost(fields.domain)
            if (domain.isBlank() && activityPackage in browserPackages) {
                callback.onFailure("The browser did not provide this website's address, so LifeVault did not save the login under the wrong app.")
                return
            }
            val website = if (domain.isNotBlank()) "https://$domain" else "app://$activityPackage"
            val accountName = if (domain.isNotBlank()) domain else runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(activityPackage, 0)).toString()
            }.getOrDefault(activityPackage.ifBlank { "Saved login" }).take(100)
            runBlocking {
                EncryptedPasswordStore.save(this@LifeVaultAutofillService, null, accountName,
                    fields.usernameValue, fields.passwordValue, website, "Saved using Android Autofill")
            }
            callback.onSuccess()
        } catch (error: Exception) { callback.onFailure(error.message ?: "LifeVault could not save this login.") }
    }

    private fun normalizeHost(value: String): String {
        val raw = value.trim().lowercase(Locale.ROOT)
        if (raw.isBlank() || raw.startsWith("app://") || raw.startsWith("android://")) return ""
        val withoutScheme = raw.removePrefix("https://").removePrefix("http://")
        return withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
            .substringBefore(':').removePrefix("www.").trimEnd('.')
    }

    private fun inspect(structure: AssistStructure): Fields {
        val result = Fields()
        fun visit(node: AssistStructure.ViewNode) {
            val hints = node.autofillHints?.map { it.lowercase(Locale.ROOT) }.orEmpty()
            val hintText = (node.hint ?: "").lowercase(Locale.ROOT)
            val idName = node.idEntry?.lowercase(Locale.ROOT).orEmpty()
            val className = node.className?.lowercase(Locale.ROOT).orEmpty()
            val html = node.htmlInfo
            val htmlAttributes = html?.attributes?.associate {
                it.first.lowercase(Locale.ROOT) to it.second.lowercase(Locale.ROOT)
            }.orEmpty()
            val htmlType = htmlAttributes["type"].orEmpty()
            val htmlName = htmlAttributes["name"].orEmpty()
            val htmlId = htmlAttributes["id"].orEmpty()
            val autocomplete = htmlAttributes["autocomplete"].orEmpty()
            val placeholder = htmlAttributes["placeholder"].orEmpty()
            val semanticText = listOf(hintText, idName, htmlName, htmlId, placeholder).joinToString(" ")
            val variation = node.inputType and 0x00000ff0
            val passwordLike = hints.any { it.contains("password") } ||
                autocomplete.contains("password") || htmlType == "password" ||
                semanticText.contains("password") ||
                variation == 0x80 || variation == 0x90 || variation == 0xe0 || variation == 0xf0
            val usernameLike = hints.any {
                it.contains("username") || it.contains("email") || it.contains("user")
            } || autocomplete.contains("username") || autocomplete.contains("email") ||
                htmlType == "email" ||
                semanticText.contains("username") || semanticText.contains("email") ||
                semanticText.contains("user_id") || semanticText.contains("login") ||
                variation == 0x20 || variation == 0xd0
            val value = node.autofillValue
            if (passwordLike && node.autofillId != null) {
                result.passwordId = node.autofillId
                if (value?.isText == true) result.passwordValue = value.textValue?.toString().orEmpty()
            } else if (usernameLike && node.autofillId != null) {
                result.usernameId = node.autofillId
                if (value?.isText == true) result.usernameValue = value.textValue?.toString().orEmpty()
            }
            if (result.domain.isBlank() && !node.webDomain.isNullOrBlank()) {
                result.domain = node.webDomain!!
            }
            for (i in 0 until node.childCount) visit(node.getChildAt(i))
        }
        for (i in 0 until structure.windowNodeCount) visit(structure.getWindowNodeAt(i).rootViewNode)
        return result
    }
}
