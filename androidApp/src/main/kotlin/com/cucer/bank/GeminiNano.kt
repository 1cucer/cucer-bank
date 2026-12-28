package com.cucer.bank

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import java.io.IOException

/**
 * Gemini Nano, which some newer phones run in a system service of their own. The service holds the model and downloads it.
 * This app has no permission to use the internet, so a question can go no further than to that service.
 */
internal class GeminiNano : PlainModel {
    override val name = "Gemini Nano"
    // Made when first needed, because most phones do not have it.
    private val model: GenerativeModel by lazy { Generation.getClient() }

    override suspend fun state(): PlainModel.State = when (model.checkStatus()) {
        FeatureStatus.AVAILABLE -> PlainModel.State.Ready
        FeatureStatus.DOWNLOADABLE, FeatureStatus.DOWNLOADING -> PlainModel.State.Downloadable
        else -> PlainModel.State.Unavailable
    }

    override suspend fun fetch() = model.download().collect { if (it is DownloadStatus.DownloadFailed) throw IOException("The download failed", it.e) }

    override suspend fun reply(rules: String, text: String, options: List<String>): String? =
        model.generateContent("$rules\n\n$text").candidates.firstOrNull()?.text
}
