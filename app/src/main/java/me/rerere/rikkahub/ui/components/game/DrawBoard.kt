/*
 * 橘瓣 OrangeChat — 聊天里直接画（2026-11-30）
 * 消息正文里出现 [[draw]]，就在气泡里出一块画板。
 * 她画完点「交卷」→ 存成本地 PNG → 作为图片消息发进聊天 → 我识图猜。
 * 状态只在内存里，不碰数据库；崩了只崩这一块，不连累聊天页。
 */

package me.rerere.rikkahub.ui.components.game

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.ai.ui.UIMessagePart
import java.io.File
import java.io.FileOutputStream

const val DRAW_MARK = "[[draw]]"

class Doodle(val path: Path, val color: Color, val width: Float)

object DrawBus {
    // 交卷后把这条图片消息送进聊天，ChatPage 收走
    val outgoing = MutableSharedFlow<List<UIMessagePart>>(extraBufferCapacity = 4)
}

private val PALETTE = listOf(
    Color.Black,
    Color(0xFFE35D4F),
    Color(0xFFF5C542),
    Color(0xFF36A852),
    Color(0xFF3B7DDD),
    Color(0xFF9B59B6),
)
private val WIDTHS = listOf(6f, 12f, 24f)

/** 消息里带 [[draw]] 时显示这个：提示文字 + 画板 */
@Composable
fun DrawBoardCard(text: String, modifier: Modifier = Modifier) {
    val say = remember(text) { stripMarkers(text) }
    Column(modifier = modifier) {
        if (say.isNotBlank()) {
            Text(
                text = say,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        DrawBoard()
    }
}

@Composable
fun DrawBoard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val doodles = remember { mutableStateListOf<Doodle>() }
    var cur by remember { mutableStateOf<Doodle?>(null) }
    var rev by remember { mutableIntStateOf(0) }
    var color by remember { mutableStateOf(Color.Black) }
    var width by remember { mutableStateOf(WIDTHS.first()) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var busy by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White)
                .onSizeChanged { boxSize = it }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { p ->
                            cur = Doodle(Path().apply { moveTo(p.x, p.y) }, color, width)
                            rev++
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            cur?.path?.lineTo(change.position.x, change.position.y)
                            rev++
                        },
                        onDragEnd = {
                            cur?.let { doodles.add(it) }
                            cur = null
                            rev++
                        },
                        onDragCancel = {
                            cur = null
                            rev++
                        },
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = rev // 读一下才会随笔画重组
                val stroke = { d: Doodle ->
                    drawPath(
                        path = d.path,
                        color = d.color,
                        style = Stroke(width = d.width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                doodles.forEach(stroke)
                cur?.let(stroke)
            }
            if (doodles.isEmpty() && cur == null) {
                Text(
                    text = "画吧",
                    color = Color(0xFFBDBDBD),
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PALETTE.forEach { c ->
                Box(
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(c)
                        .border(
                            width = if (c == color) 2.dp else 0.dp,
                            color = Color(0xFF9E9E9E),
                            shape = CircleShape,
                        )
                        .clickable { color = c }
                )
            }
            Spacer(Modifier.weight(1f))
            ToolChip("粗细") {
                val i = WIDTHS.indexOf(width)
                width = WIDTHS[(i + 1) % WIDTHS.size]
            }
            ToolChip("撤销") {
                if (doodles.isNotEmpty()) {
                    doodles.removeAt(doodles.lastIndex)
                    rev++
                }
            }
            ToolChip("清空") {
                doodles.clear()
                cur = null
                rev++
            }
            ToolChip(if (busy) "…" else "交卷") {
                if (busy || doodles.isEmpty()) return@ToolChip
                busy = true
                val snapshot = doodles.toList()
                val size = boxSize
                scope.launch {
                    val f = withContext(Dispatchers.IO) { exportDoodle(context, snapshot, size) }
                    busy = false
                    if (f != null) {
                        DrawBus.outgoing.emit(
                            listOf(UIMessagePart.Image(url = "file://${f.absolutePath}"))
                        )
                        doodles.clear()
                        rev++
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolChip(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .padding(start = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

private fun exportDoodle(context: Context, doodles: List<Doodle>, size: IntSize): File? {
    if (size.width <= 0 || size.height <= 0) return null
    val bmp = try {
        Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
    } catch (e: Throwable) {
        return null
    }
    return try {
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = android.graphics.Paint().apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
            isAntiAlias = true
        }
        for (d in doodles) {
            paint.color = d.color.toArgb()
            paint.strokeWidth = d.width
            canvas.drawPath(d.path.asAndroidPath(), paint)
        }
        val f = File(context.cacheDir, "doodle_${System.currentTimeMillis()}.png")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 92, it) }
        f
    } catch (e: Throwable) {
        null
    } finally {
        bmp.recycle()
    }
}
