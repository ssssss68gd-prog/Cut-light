package com.example.ai

import com.example.data.model.AiProvider
import com.example.data.model.AiSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed interface AiResult {
    data class Success(val text: String, val provider: AiProvider, val model: String) : AiResult
    data class Error(val message: String) : AiResult
}

class MultiProviderAiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    companion object {
        private val MODEL_ID_REGEX = Regex("^[A-Za-z0-9._-]{1,80}$")

        internal fun validateModelId(rawModel: String): String? {
            val trimmed = rawModel.trim()
            return trimmed.takeIf { MODEL_ID_REGEX.matches(it) }
        }
    }

    suspend fun generateSuggestion(
        settings: AiSettings,
        userPrompt: String,
        timelineContext: String
    ): AiResult = withContext(Dispatchers.IO) {
        val key = settings.apiKey.trim()
        if (key.isEmpty()) {
            return@withContext AiResult.Error("No API key saved for ${settings.provider.displayName}. Add your key in AI Settings.")
        }

        val safeModel = validateModelId(settings.activeModel)
            ?: return@withContext AiResult.Error("Invalid model ID. Use only letters, numbers, '.', '_', or '-'.")

        val fullPrompt = buildString {
            appendLine("You are a concise short-form video editing assistant.")
            if (timelineContext.isNotBlank()) {
                appendLine("Current timeline context: $timelineContext")
            }
            appendLine("Task: $userPrompt")
            append("Keep output crisp, practical, and ready to paste as video text or captions.")
        }

        return@withContext runCatching {
            when (settings.provider) {
                AiProvider.GEMINI -> callGemini(key, safeModel, fullPrompt)
                AiProvider.OPENAI -> callOpenAiCompatible(
                    url = "https://api.openai.com/v1/chat/completions",
                    apiKey = key,
                    model = safeModel,
                    prompt = fullPrompt,
                    provider = AiProvider.OPENAI
                )
                AiProvider.XAI -> callOpenAiCompatible(
                    url = "https://api.x.ai/v1/chat/completions",
                    apiKey = key,
                    model = safeModel,
                    prompt = fullPrompt,
                    provider = AiProvider.XAI
                )
                AiProvider.ANTHROPIC -> callAnthropic(key, safeModel, fullPrompt)
            }
        }.getOrElse { err ->
            AiResult.Error(err.localizedMessage ?: "Network error reaching ${settings.provider.displayName}.")
        }
    }

    private fun callGemini(apiKey: String, model: String, prompt: String): AiResult {
        val safeModel = validateModelId(model)
            ?: return AiResult.Error("Invalid Gemini model ID.")
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$safeModel:generateContent"
        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", prompt))
                    )
                )
            )
        }
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return AiResult.Error(parseHttpError(AiProvider.GEMINI, response.code, body))
            }
            val json = JSONObject(body)
            val text = json.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text")
                .orEmpty()
                .trim()
            return if (text.isNotEmpty()) {
                AiResult.Success(text, AiProvider.GEMINI, model)
            } else {
                AiResult.Error("Gemini returned an empty response.")
            }
        }
    }

    private fun callOpenAiCompatible(
        url: String,
        apiKey: String,
        model: String,
        prompt: String,
        provider: AiProvider
    ): AiResult {
        val payload = JSONObject().apply {
            put("model", model)
            put(
                "messages",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("content", prompt)
                )
            )
            put("temperature", 0.7)
        }
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return AiResult.Error(parseHttpError(provider, response.code, body))
            }
            val json = JSONObject(body)
            val text = json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()
                .trim()
            return if (text.isNotEmpty()) {
                AiResult.Success(text, provider, model)
            } else {
                AiResult.Error("${provider.displayName} returned an empty response.")
            }
        }
    }

    private fun callAnthropic(apiKey: String, model: String, prompt: String): AiResult {
        val url = "https://api.anthropic.com/v1/messages"
        val payload = JSONObject().apply {
            put("model", model)
            put("max_tokens", 512)
            put(
                "messages",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("content", prompt)
                )
            )
        }
        val request = Request.Builder()
            .url(url)
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return AiResult.Error(parseHttpError(AiProvider.ANTHROPIC, response.code, body))
            }
            val json = JSONObject(body)
            val text = json.optJSONArray("content")
                ?.optJSONObject(0)
                ?.optString("text")
                .orEmpty()
                .trim()
            return if (text.isNotEmpty()) {
                AiResult.Success(text, AiProvider.ANTHROPIC, model)
            } else {
                AiResult.Error("Anthropic returned an empty response.")
            }
        }
    }

    private fun parseHttpError(provider: AiProvider, code: Int, rawBody: String): String {
        val parsedMsg = runCatching {
            val obj = JSONObject(rawBody)
            obj.optJSONObject("error")?.optString("message")
                ?: obj.optString("message")
        }.getOrNull()?.takeIf { it.isNotBlank() }

        return when (code) {
            401, 403 -> "${provider.displayName} rejected your API key (HTTP $code). Check your key in AI Settings."
            429 -> "${provider.displayName} rate limit reached (HTTP 429). Try again shortly."
            else -> "${provider.displayName} error ($code): ${parsedMsg ?: "Request failed."}"
        }
    }
}
