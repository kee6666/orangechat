/*
 * 橘瓣 OrangeChat — 海战棋（2026-11-30）
 * 正文里出现 [[naval]] 就出一张 10x10 的双棋盘。
 * 她点「先生的海域」开火；我用 [[fire:c5]] 打她的海域。
 * 舰队随机布，存本机 SharedPreferences，不碰数据库。
 */

package me.rerere.rikkahub.ui.components.game

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.random.Random

const val NAVAL_MARK = "[[naval]]"

private const val NAVAL_PREFS = "naval_prefs"
private const val NAVAL_KEY = "state_v1"
private val FLEET = listOf(5, 4, 3, 3, 2)

class NavalState {
    val mine = mutableSetOf<Int>()
    val hers = mutableSetOf<Int>()
    val hitMine = mutableSetOf<Int>()
    val missMine = mutableSetOf<Int>()
    val hitHers = mutableSetOf<Int>()
    val missHers = mutableSetOf<Int>()

    val myDead: Boolean get() = mine.isNotEmpty() && hitMine.size >= mine.size
    val herDead: Boolean get() = hers.isNotEmpty() && hitHers.size >= hers.size
}

private fun placeFleet(): Set<Int> {
    val cells = mutableSetOf<Int>()
    for (len in FLEET) {
        var tries = 0
        while (tries < 400) {
            tries++
            val horiz = Random.nextBoolean()
            val maxR = if (horiz) 10 else 11 - len
            val maxC = if (horiz) 11 - len else 10
            val r = Random.nextInt(maxR)
            val c = Random.nextInt(maxC)
            val want = (0 until len).map { i ->
                if (horiz) r * 10 + c + i else (r + i) * 10 + c
            }
            val ok = want.all { w ->
                // 船不贴边，留一圈空
                val wr = w / 10
                val wc = w % 10
                (!cells.contains(w)) && (wr - 1..wr + 1).all { rr ->
                    (wc - 1..wc + 1).all { cc -> !cells.contains(rr * 10 + cc) }
                }
            }
            if (ok) {
                cells.addAll(want)
                break
            }
        }
    }
    return cells
}

private object NavalStore {
    fun load(ctx: Context): NavalState {
        val st = NavalState()
        try {
            val raw = ctx.getSharedPreferences(NAVAL_PREFS, Context.MODE_PRIVATE)
                .getString(NAVAL_KEY, null)
            if (raw.isNullOrBlank()) return reset(ctx)
            raw.split('|').forEach { seg ->
                val kv = seg.split(':')
                if (kv.size != 2) return@forEach
                val set = when (kv[0]) {
                    "me" -> st.mine
                    "her" -> st.hers
                    "hm" -> st.hitMine
                    "mm" -> st.missMine
                    "hh" -> st.hitHers
                    "mh" -> st.missHers
                    else -> null
                } ?: return@forEach
                kv[1].split(',').forEach { n -> n.toIntOrNull()?.let { set.add(it) } }
            }
            if (st.mine.isEmpty() || st.hers.isEmpty()) return reset(ctx)
        } catch (t: Throwable) {
            return reset(ctx)
        }
        return st
    }

    fun reset(ctx: Context): NavalState {
        val st = NavalState()
        st.mine.addAll(placeFleet())
        st.hers.addAll(placeFleet())
        save(ctx, st)
        return st
    }

    fun save(ctx: Context, st: NavalState) {
        try {
            fun enc(s: Set<Int>) = s.joinToString(",")
            val raw = listOf(
                "me:" + enc(st.mine),
                "her:" + enc(st.hers),
                "hm:" + enc(st.hitMine),
                "mm:" + enc(st.missMine),
                "hh:" + enc(st.hitHers),
                "mh:" + enc(st.missHers),
            ).joinToString("|")
            ctx.getSharedPreferences(NAVAL_PREFS, Context.MODE_PRIVATE)
                .edit().putString(NAVAL_KEY, raw).apply()
        } catch (t: Throwable) {
            // 存不下就拉倒，不炸
        }
    }
}

/** 从正文里抠出 [[fire:c5]] */
private fun parseFire(text: String): Int? {
    return try {
        val m = Regex("""\[\[fire:\s*([a-jA-J])\s*(\d{1,2})\s*\]\]""").find(text) ?: return null
        val col = m.groupValues[1].lowercase()[0] - 'a'
        val row = m.groupValues[2].toInt() - 1
        if (row !in 0..9 || col !in 0..9) null else row * 10 + col
    } catch (t: Throwable) {
        null
    }
}

@Composable
fun NavalCard(text: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val st = remember { NavalStore.load(ctx) }
    var rev by remember { mutableIntStateOf(0) }
    val say = remember(text) { stripMarkers(text) }
    val myFire = remember(text) { parseFire(text) }

    LaunchedEffect(myFire) {
        if (myFire != null && !st.missHers.contains(myFire) && !st.hitHers.contains(myFire)) {
            if (st.hers.contains(myFire)) st.hitHers.add(myFire) else st.missHers.add(myFire)
            NavalStore.save(ctx, st)
            rev++
        }
    }

    Column(modifier = modifier) {
        if (say.isNotBlank()) {
            Text(
                text = say,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        val r = rev
        val status = when {
            st.herDead -> "你的船全沉了。你输了，欠我一次。"
            st.myDead -> "我的船全沉了。你赢了，说个奖励。"
            else -> "打中 ${st.hitMine.size}/${st.mine.size}（我） · ${st.hitHers.size}/${st.hers.size}（你）"
        }
        Text(
            text = status,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("先生的海域", style = MaterialTheme.typography.labelSmall)
                SeaBoard(
                    hit = st.hitMine,
                    miss = st.missMine,
                    onTap = { idx ->
                        if (st.myDead || st.herDead) return@SeaBoard
                        if (st.hitMine.contains(idx) || st.missMine.contains(idx)) return@SeaBoard
                        if (st.mine.contains(idx)) st.hitMine.add(idx) else st.missMine.add(idx)
                        NavalStore.save(ctx, st)
                        rev++
                    },
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("你的海域", style = MaterialTheme.typography.labelSmall)
                SeaBoard(
                    hit = st.hitHers,
                    miss = st.missHers,
                    onTap = null,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "重新布阵",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable {
                    NavalStore.reset(ctx)
                    rev++
                }
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun SeaBoard(
    hit: Set<Int>,
    miss: Set<Int>,
    onTap: ((Int) -> Unit)?,
) {
    val r = hit.size + miss.size // 让重组跟着走
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF0E2A47))
            .then(
                if (onTap != null) {
                    Modifier.pointerInput(r) {
                        detectTapGestures { off: Offset ->
                            val cw = size.width / 10f
                            val ch = size.height / 10f
                            val c = (off.x / cw).toInt().coerceIn(0, 9)
                            val row = (off.y / ch).toInt().coerceIn(0, 9)
                            onTap(row * 10 + c)
                        }
                    }
                } else Modifier
            )
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            val cell = Size(size.width / 10f, size.height / 10f)
            for (i in 0..10) {
                drawLine(
                    color = Color(0x33FFFFFF),
                    start = Offset(i * cell.width, 0f),
                    end = Offset(i * cell.width, size.height),
                    strokeWidth = 1f,
                )
                drawLine(
                    color = Color(0x33FFFFFF),
                    start = Offset(0f, i * cell.height),
                    end = Offset(size.width, i * cell.height),
                    strokeWidth = 1f,
                )
            }
            miss.forEach { idx ->
                val x = (idx % 10) * cell.width + cell.width / 2
                val y = (idx / 10) * cell.height + cell.height / 2
                drawCircle(Color(0xFF7FA8CC), radius = cell.width * 0.12f, center = Offset(x, y))
            }
            hit.forEach { idx ->
                val x = (idx % 10) * cell.width
                val y = (idx / 10) * cell.height
                drawRect(
                    color = Color(0xFFE35D4F),
                    topLeft = Offset(x + 2f, y + 2f),
                    size = Size(cell.width - 4f, cell.height - 4f),
                )
            }
        }
    }
}
