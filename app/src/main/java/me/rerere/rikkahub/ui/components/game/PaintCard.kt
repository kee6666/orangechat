/*
 * 橘瓣 OrangeChat — 先生也能画（2026-11-30）
 * 正文里出现 [[paint:...]] 就在气泡里把我画的线条画出来。
 * 格式：[[paint:HEX~线宽~x1,y1 x2,y2 ...;HEX~线宽~...]]
 * 坐标 0~1000，相对棋盘宽高，不依赖分辨率。
 * 解析全程 try-catch，坏了就当没这段，不连累别的。
 */

package me.rerere.rikkahub.ui.components.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

private data class PStroke(
    val color: Color,
    val width: Float,
    val points: List<Pair<Float, Float>>,
)

/** 消息里带 [[paint:...]] 时显示：我的字 + 我画的图 */
@Composable
fun PaintCard(text: String, modifier: Modifier = Modifier) {
    val say = remember(text) { stripMarkers(text) }
    val strokes = remember(text) { parsePaint(text) }
    Column(modifier = modifier) {
        if (say.isNotBlank()) {
            Text(
                text = say,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        if (strokes.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    strokes.forEach { s ->
                        val pts = s.points.map { (x, y) ->
                            Offset(x / 1000f * w, y / 1000f * h)
                        }
                        val px = s.width.dp.toPx()
                        if (pts.size == 1) {
                            drawCircle(s.color, radius = px / 2f, center = pts.first())
                        } else if (pts.size > 1) {
                            val path = Path().apply {
                                moveTo(pts.first().x, pts.first().y)
                                pts.drop(1).forEach { lineTo(it.x, it.y) }
                            }
                            drawPath(
                                path = path,
                                color = s.color,
                                style = Stroke(width = px, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun parsePaint(text: String): List<PStroke> {
    return try {
        val m = Regex("""\[\[paint:(.*?)\]\]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(text) ?: return emptyList()
        val body = m.groupValues.getOrNull(1).orEmpty()
        body.split(';').mapNotNull { seg ->
            val parts = seg.split('~')
            if (parts.size < 3) return@mapNotNull null
            val color = try {
                Color(android.graphics.Color.parseColor(parts[0].trim()))
            } catch (t: Throwable) {
                Color.Black
            }
            val lw = parts[1].trim().toFloatOrNull()?.takeIf { it > 0f } ?: 8f
            val pts = parts[2].trim().split(' ').mapNotNull { p ->
                val xy = p.trim().split(',')
                if (xy.size != 2) return@mapNotNull null
                val x = xy[0].toFloatOrNull() ?: return@mapNotNull null
                val y = xy[1].toFloatOrNull() ?: return@mapNotNull null
                x to y
            }
            if (pts.isEmpty()) null else PStroke(color, lw, pts)
        }
    } catch (t: Throwable) {
        emptyList()
    }
}
