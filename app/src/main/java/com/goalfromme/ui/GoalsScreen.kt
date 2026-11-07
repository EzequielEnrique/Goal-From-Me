package com.goalfromme.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.GameViewModel
import com.goalfromme.engine.Achievement
import com.goalfromme.engine.Achievements
import com.goalfromme.engine.Economy
import com.goalfromme.engine.Rewards
import com.goalfromme.model.Career
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.util.Locale

private val es = Locale("es")
private fun n(v: Int): String = NumberFormat.getIntegerInstance(es).format(v)

/** Importes cortos para las casillas de la racha: 30, 1,2K, 12K. */
private fun compact(v: Long): String = when {
    v >= 1_000_000 -> String.format(es, "%.1fM", v / 1_000_000.0)
    v >= 10_000 -> "${v / 1000}K"
    v >= 1_000 -> String.format(es, "%.1fK", v / 1000.0)
    else -> "$v"
}

private val TROPHY = listOf(
    "XXXXXXXXX",
    "X.XXXXX.X",
    "X.XXXXX.X",
    ".XXXXXXX.",
    "..XXXXX..",
    "...XXX...",
    "....X....",
    "...XXX...",
    "..XXXXX..",
)

@Composable
private fun TrophyIcon(color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val u = size.width / TROPHY.size
        TROPHY.forEachIndexed { y, row ->
            row.forEachIndexed { x, ch ->
                if (ch == 'X') drawRect(color, Offset(x * u, y * u), Size(u + .5f, u + .5f))
            }
        }
    }
}

/** Una barra de avance simple, en el mismo estilo que el resto. */
@Composable
private fun ProgressBar(value: Int, total: Int, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = C.Lime) {
    Box(modifier.height(10.dp).clip(PxShape).background(C.Surface2)) {
        Box(Modifier.fillMaxWidth((value.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)).height(10.dp).background(color))
    }
}

/** La pestaña METAS: recompensa diaria, misiones del día y logros. */
@Composable
fun GoalsTab(vm: GameViewModel, c: Career) {
    val today = vm.dayStamp
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text("METAS", style = T.Display.copy(fontSize = 34.sp))
        Text("Cobra tu premio de cada día, cumple misiones y consigue logros.", style = T.Small)
        Vspace(14.dp)
        DailyRewardCard(vm, c, today)
        Vspace(18.dp)
        MissionsSection(vm, c, today)
        Vspace(18.dp)
        AchievementsSection(c)
    }
}

@Composable
private fun DailyRewardCard(vm: GameViewModel, c: Career, today: Int) {
    val claimed = Rewards.claimedToday(c, today)
    val day = Rewards.dayInCycle(c, today)
    Panel {
        Column {
            SectionLabel("Recompensa diaria")
            Vspace(4.dp)
            val streak = if (claimed) c.board.streak else Rewards.liveStreak(c, today)
            Text(if (streak == 1) "Racha: $streak día" else "Racha: $streak días", style = T.Title.copy(color = C.Amber))
            Vspace(10.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                for (i in 1..Rewards.STREAK_MULT.size) {
                    val done = i < day || (i == day && claimed)
                    val current = i == day && !claimed
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(PxShape)
                            .background(if (current) C.Lime else if (done) C.Surface2 else C.Surface)
                            .border(2.dp, if (current) C.Ink else if (i == Rewards.STREAK_MULT.size) C.Amber else C.Line, PxShape)
                            .padding(vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("D$i", style = T.Label.copy(fontSize = 8.sp, color = if (current) C.Ink else C.Muted))
                        Vspace(3.dp)
                        Text(
                            if (done) "✓" else compact(Rewards.dailyAmount(c, i)),
                            style = T.Small.copy(fontSize = 15.sp, color = if (current) C.Ink else if (done) C.Lime else C.Text),
                            maxLines = 1,
                        )
                    }
                }
            }
            Vspace(4.dp)
            Text("Premio en dólares. El día 7 paga lo más. Si te saltas un día, la racha vuelve a empezar.", style = T.Small.copy(fontSize = 15.sp))
            Vspace(12.dp)
            if (!claimed) {
                PrimaryButton("Cobrar ${Economy.fmt(Rewards.dailyAmount(c, day))}", onClick = vm::claimDaily)
            } else {
                Text("Ya cobraste hoy. Vuelve mañana: el premio crece cada día seguido.", style = T.Body.copy(color = C.Lime))
            }
        }
    }
}

@Composable
private fun MissionsSection(vm: GameViewModel, c: Career, today: Int) {
    SectionLabel("Misiones de hoy")
    Vspace(4.dp)
    Text("Se renuevan cada día. Cobra el premio apenas las completas.", style = T.Small)
    Vspace(8.dp)
    val missions = if (c.board.missionDay == today) c.board.missions else emptyList()
    if (missions.isEmpty()) {
        Text(if (c.retired) "Ya colgaste los botines: no hay misiones." else "Hoy no hay misiones.", style = T.Body.copy(color = C.Muted))
        return
    }
    missions.forEach { m ->
        val def = Rewards.def(m.id) ?: return@forEach
        val have = Rewards.progress(c, m)
        val ready = have >= def.target && !m.claimed
        Panel(Modifier.padding(bottom = 8.dp), padding = 12.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(def.text, style = T.Title.copy(fontSize = 23.sp, lineHeight = 25.sp, color = if (m.claimed) C.Faint else C.Text))
                    Vspace(6.dp)
                    ProgressBar(have, def.target, color = if (m.claimed) C.LimeDim else C.Lime)
                    Vspace(3.dp)
                    Text("$have / ${def.target}  ·  ${Economy.fmt(Rewards.reward(c, m))}", style = T.Small.copy(fontSize = 16.sp))
                }
                Hspace(10.dp)
                when {
                    m.claimed -> Text("✓", style = T.Display.copy(fontSize = 34.sp, color = C.Lime))
                    ready -> SecondaryButton("Cobrar") { vm.claimMission(m.id) }
                }
            }
        }
    }
}

@Composable
private fun AchievementsSection(c: Career) {
    val done = Achievements.ALL.count { it.id in c.achievements }
    val points = Achievements.ALL.filter { it.id in c.achievements }.sumOf { it.points }
    SectionLabel("Logros")
    Vspace(4.dp)
    Text("Conseguidos: $done / ${Achievements.ALL.size}  ·  $points puntos", style = T.Title.copy(color = C.Amber))
    Vspace(8.dp)
    Achievements.ALL.forEach { a ->
        val ok = a.id in c.achievements
        val have = Achievements.progressOf(a, c)
        Panel(Modifier.padding(bottom = 6.dp), padding = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrophyIcon(if (ok) C.Amber else C.Faint, Modifier.size(26.dp))
                Hspace(10.dp)
                Column(Modifier.weight(1f)) {
                    Text(a.name, style = T.Title.copy(color = if (ok) C.Lime else C.Text))
                    Text(a.desc, style = T.Small.copy(color = if (ok) C.Muted else C.Faint))
                    if (!ok && a.target > 1) {
                        Vspace(4.dp)
                        ProgressBar(have, a.target, color = C.LimeDim)
                        Text("${n(have)} / ${n(a.target)}", style = T.Small.copy(fontSize = 15.sp, color = C.Faint))
                    }
                }
                Hspace(8.dp)
                Text(if (ok) "✓" else "${a.points}", style = T.Title.copy(color = if (ok) C.Lime else C.Faint), textAlign = TextAlign.End)
            }
        }
    }
}

/** El aviso que baja desde arriba cuando se consigue un logro. Toca para cerrarlo; si no, se va solo. */
@Composable
fun AchievementToast(a: Achievement, onDone: () -> Unit) {
    LaunchedEffect(a.id) {
        delay(3800)
        onDone()
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(12.dp), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier
                .fillMaxWidth()
                .pxShadow()
                .clip(PxShape)
                .background(C.Surface)
                .border(3.dp, C.Amber, PxShape)
                .tapClickable(onClick = onDone)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrophyIcon(C.Amber, Modifier.size(34.dp))
            Hspace(12.dp)
            Column(Modifier.weight(1f)) {
                Text("LOGRO DESBLOQUEADO", style = T.Label.copy(color = C.Amber))
                Text(a.name, style = T.Title)
                Text(a.desc, style = T.Small.copy(fontSize = 16.sp))
            }
        }
    }
}
