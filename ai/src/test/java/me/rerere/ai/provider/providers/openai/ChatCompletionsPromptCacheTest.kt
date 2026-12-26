/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.ai.provider.providers.openai

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.util.KeyRoulette
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

/**
 * 提示缓存路由亲和键：同一会话必须发同一个 prompt_cache_key，
 * 否则 OpenAI 只按前缀 hash 分路由，缓存命中时有时无。
 */
class ChatCompletionsPromptCacheTest {

    private lateinit var api: ChatCompletionsAPI

    @Before
    fun setUp() {
        api = ChatCompletionsAPI(OkHttpClient(), KeyRoulette.default())
    }

    private fun build(cacheKey: String?): JsonObject {
        val params = TextGenerationParams(
            model = Model(modelId = "gpt-5.5", displayName = "gpt-5.5"),
            cacheKey = cacheKey
        )
        return api.buildChatCompletionRequest(
            messages = listOf(UIMessage.user("hello")),
            params = params,
            providerSetting = ProviderSetting.OpenAI(baseUrl = "https://api.openai.com/v1"),
            stream = false
        )
    }

    @Test
    fun `chat completion request should carry prompt_cache_key when cache key provided`() {
        val body = build("conv-abc-123")
        assertEquals("conv-abc-123", body["prompt_cache_key"]?.jsonPrimitive?.content)
    }

    @Test
    fun `chat completion request should omit prompt_cache_key when cache key absent`() {
        assertFalse(build(null).containsKey("prompt_cache_key"))
        assertFalse(build("   ").containsKey("prompt_cache_key"))
    }
}
