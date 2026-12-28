/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.transformers

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart

/**
 * Transforms VoiceMessage parts into Text parts for AI providers.
 * Voice messages are displayed as voice bubbles in the UI but sent as text to the AI.
 */
object VoiceMessageTransformer : InputMessageTransformer {
    override suspend fun transform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        return messages.map { message ->
            message.copy(
                parts = message.parts.map { part ->
                    when (part) {
                        is UIMessagePart.VoiceMessage -> {
                            // 耳朵的收听报告（2026-12-28）：怎么说的，跟着字一起给 AI
                            val ears = part.metadata?.get("ears_reading")
                                ?.let { (it as? JsonPrimitive)?.contentOrNull }
                                ?.takeIf { it.isNotBlank() }
                            val base = if (part.transcript.isNotBlank()) part.transcript else "[语音消息]"
                            UIMessagePart.Text(
                                text = if (ears == null) base else "$base\n[耳朵·语气] $ears"
                            )
                        }
                        else -> part
                    }
                }
            )
        }
    }
}