package com.example.domain.agent.runtime

import com.example.data.security.ApiKeySecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

data class LlmToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

data class LlmMessage(
    val role: String, // system, user, assistant, tool
    val content: String? = null,
    val toolCallId: String? = null,
    val toolName: String? = null,
    val toolCalls: List<LlmToolCall> = emptyList()
)

data class LlmToolDefinition(
    val name: String,
    val description: String,
    val parametersSchemaJson: String
)

data class LlmUsage(
    val promptTokens: Int?,
    val completionTokens: Int?,
    val totalTokens: Int?,
    val isEstimated: Boolean = false
)

data class LlmResponse(
    val content: String?,
    val toolCalls: List<LlmToolCall> = emptyList(),
    val usage: LlmUsage? = null,
    val finishReason: String? = null,
    val rawModel: String? = null
)

data class LlmRequestConfig(
    val baseUrl: String,
    val modelName: String,
    val timeoutSec: Int = 45,
    val maxTokens: Int = 1200,
    val temperature: Double = 0.2,
    val supportsToolCalling: Boolean = true,
    val supportsStructuredOutput: Boolean = true
)

interface LlmProvider {
    val providerId: String

    suspend fun chat(
        messages: List<LlmMessage>,
        tools: List<LlmToolDefinition>,
        config: LlmRequestConfig
    ): LlmResponse
}

/**
 * OpenAI-compatible HTTP client supporting user-configured cloud or LAN endpoints
 * (OpenAI, DeepSeek, Ollama, vLLM, LM Studio, OpenRouter, etc.).
 * - Reads API key directly from Android Keystore-backed [ApiKeySecureStore]
 * - Never logs API keys or raw Authorization headers
 * - Preserves provider-reported token usage honestly (never fabricates token counts)
 */
class OpenAiCompatibleProvider(
    private val apiKeyStore: ApiKeySecureStore,
    private val baseClient: OkHttpClient = OkHttpClient()
) : LlmProvider {

    override val providerId: String = "OPENAI_COMPATIBLE"

    override suspend fun chat(
        messages: List<LlmMessage>,
        tools: List<LlmToolDefinition>,
        config: LlmRequestConfig
    ): LlmResponse = withContext(Dispatchers.IO) {
        val endpoint = resolveEndpoint(config.baseUrl)
        val payload = buildRequestJson(messages, tools, config)
        val apiKey = apiKeyStore.getApiKey()

        val client = baseClient.newBuilder()
            .connectTimeout(config.timeoutSec.coerceIn(5, 180).toLong(), TimeUnit.SECONDS)
            .readTimeout(config.timeoutSec.coerceIn(5, 180).toLong(), TimeUnit.SECONDS)
            .writeTimeout(config.timeoutSec.coerceIn(5, 180).toLong(), TimeUnit.SECONDS)
            .build()

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))

        if (!apiKey.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }

        val call = client.newCall(reqBuilder.build())
        call.execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val safeMsg = sanitizeError(bodyText, apiKey)
                throw IOException("LLM 请求失败 (HTTP ${response.code}): ${safeMsg.take(240)}")
            }
            parseResponseJson(bodyText)
        }
    }

    internal fun resolveEndpoint(rawBaseUrl: String): String {
        val trimmed = rawBaseUrl.trim().trimEnd('/')
        val uri = runCatching { URI(trimmed) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        require(scheme == "https" || scheme == "http") {
            "Base URL 必须以 http:// 或 https:// 开头"
        }
        require(!uri?.host.isNullOrBlank()) {
            "Base URL 缺少合法主机名"
        }
        return if (trimmed.endsWith("/chat/completions")) {
            trimmed
        } else {
            "$trimmed/chat/completions"
        }
    }

    internal fun buildRequestJson(
        messages: List<LlmMessage>,
        tools: List<LlmToolDefinition>,
        config: LlmRequestConfig
    ): JSONObject {
        val root = JSONObject()
        root.put("model", config.modelName)
        root.put("max_tokens", config.maxTokens.coerceIn(128, 16000))
        root.put("temperature", config.temperature.coerceIn(0.0, 2.0))

        val msgsArray = JSONArray()
        for (m in messages) {
            val obj = JSONObject()
            obj.put("role", m.role)
            if (m.content != null) {
                obj.put("content", m.content)
            } else if (m.role != "assistant") {
                obj.put("content", "")
            }
            if (m.role == "tool" && m.toolCallId != null) {
                obj.put("tool_call_id", m.toolCallId)
                if (m.toolName != null) obj.put("name", m.toolName)
            }
            if (m.role == "assistant" && m.toolCalls.isNotEmpty()) {
                val tcArr = JSONArray()
                for (tc in m.toolCalls) {
                    val fnObj = JSONObject()
                        .put("name", tc.name)
                        .put("arguments", tc.argumentsJson)
                    tcArr.put(
                        JSONObject()
                            .put("id", tc.id)
                            .put("type", "function")
                            .put("function", fnObj)
                    )
                }
                obj.put("tool_calls", tcArr)
            }
            msgsArray.put(obj)
        }
        root.put("messages", msgsArray)

        if (config.supportsToolCalling && tools.isNotEmpty()) {
            val toolsArr = JSONArray()
            for (t in tools) {
                val paramsObj = runCatching { JSONObject(t.parametersSchemaJson) }
                    .getOrElse { JSONObject("""{"type":"object","properties":{}}""") }
                val fnObj = JSONObject()
                    .put("name", t.name)
                    .put("description", t.description)
                    .put("parameters", paramsObj)
                toolsArr.put(JSONObject().put("type", "function").put("function", fnObj))
            }
            root.put("tools", toolsArr)
            root.put("tool_choice", "auto")
        }
        return root
    }

    internal fun parseResponseJson(bodyText: String): LlmResponse {
        val root = JSONObject(bodyText)
        val choices = root.optJSONArray("choices")
            ?: throw IOException("LLM 响应缺少 choices 字段")
        if (choices.length() == 0) {
            throw IOException("LLM 响应 choices 为空")
        }
        val firstChoice = choices.getJSONObject(0)
        val messageObj = firstChoice.optJSONObject("message")
            ?: throw IOException("LLM 响应缺少 message 字段")

        val content = if (messageObj.isNull("content")) null else messageObj.optString("content", null)
        val finishReason = if (firstChoice.isNull("finish_reason")) null else firstChoice.optString("finish_reason", null)

        val toolCalls = mutableListOf<LlmToolCall>()
        val tcArray = messageObj.optJSONArray("tool_calls")
        if (tcArray != null) {
            for (i in 0 until tcArray.length()) {
                val tc = tcArray.getJSONObject(i)
                val fn = tc.optJSONObject("function") ?: continue
                val name = fn.optString("name", "")
                if (name.isBlank()) continue
                val id = tc.optString("id", "call_$i")
                val argsRaw = fn.opt("arguments")
                val argsJson = when (argsRaw) {
                    is String -> argsRaw
                    is JSONObject -> argsRaw.toString()
                    else -> "{}"
                }
                toolCalls += LlmToolCall(id = id, name = name, argumentsJson = argsJson)
            }
        }

        val usageObj = root.optJSONObject("usage")
        val usage = if (usageObj != null) {
            val p = if (usageObj.has("prompt_tokens") && !usageObj.isNull("prompt_tokens")) usageObj.optInt("prompt_tokens") else null
            val c = if (usageObj.has("completion_tokens") && !usageObj.isNull("completion_tokens")) usageObj.optInt("completion_tokens") else null
            val t = if (usageObj.has("total_tokens") && !usageObj.isNull("total_tokens")) usageObj.optInt("total_tokens") else null
            if (p != null || c != null || t != null) {
                LlmUsage(promptTokens = p, completionTokens = c, totalTokens = t, isEstimated = false)
            } else null
        } else null

        return LlmResponse(
            content = content,
            toolCalls = toolCalls,
            usage = usage,
            finishReason = finishReason,
            rawModel = root.optString("model").takeIf { it.isNotBlank() }
        )
    }

    private fun sanitizeError(raw: String, apiKey: String?): String {
        var cleaned = raw.replace(Regex("Bearer\\s+[A-Za-z0-9._-]+"), "Bearer ***")
        if (!apiKey.isNullOrBlank()) {
            cleaned = cleaned.replace(apiKey, "***")
        }
        return cleaned
    }
}
