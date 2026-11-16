package com.goalfromme.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.GameViewModel
import com.goalfromme.engine.WorldNews
import com.goalfromme.model.Career
import com.goalfromme.model.NewsLine

// ---------------------------------------------------------------- ilustraciones en pixel art

/**
 * Los dibujitos de cada nota, en una grilla de caracteres: K tinta, W blanco, P color del club, S segundo color del club,
 * Y dorado, B cuero (marrón), G gris. Un punto es transparente.
 */
internal object NewsSprites {
    val JERSEY = listOf(
        "....KKK..KKK....",
        "..KKPPPKKPPPKK..",
        ".KPPPPPPPPPPPPK.",
        "KPPPPPPPPPPPPPPK",
        "KPPPPPPPPPPPPPPK",
        "KKKKPPPPPPPPKKKK",
        "...KPPPSSPPPK...",
        "...KPPPSSPPPK...",
        "...KPPPSSPPPK...",
        "...KPPPPPPPPK...",
        "...KPPPPPPPPK...",
        "...KKKKKKKKKK...",
    )
    val ARROW = listOf(
        ".....K...",
        ".....KK..",
        "KKKKKKYK.",
        "KYYYYYYYK",
        "KKKKKKYK.",
        ".....KK..",
        ".....K...",
    )
    val PAPER = listOf(
        "KKKKKKKKK",
        "KWWWWWWWK",
        "KWGGGGGWK",
        "KWWWWWWWK",
        "KWGGGGGWK",
        "KWWWWWWWK",
        "KWGGGWWWK",
        "KWWWWWWWK",
        "KWWWWKKWK",
        "KWWWKWWWK",
        "KKKKKKKKK",
    )
    val TROPHY = listOf(
        "..KKKKKKKKKK..",
        "KKKYYYYYYYYKKK",
        "KYKYYYYYYWYKYK",
        "KYKYYYYYYWYKYK",
        ".KKYYYYYYYYKK.",
        "...KYYYYYYK...",
        "....KYYYYK....",
        ".....KYYK.....",
        ".....KYYK.....",
        "....KYYYYK....",
        "...KKKKKKKK...",
        "...KPPPPPPK...",
        "...KKKKKKKK...",
    )
    val BALL = listOf(
        "...KKKK...",
        ".KKWWWWKK.",
        ".KWWKKWWK.",
        "KWWKKKKWWK",
        "KWWWKKWWWK",
        "KKWWWWWWKK",
        "KKKWWWWKKK",
        ".KWWKKWWK.",
        ".KKWWWWKK.",
        "...KKKK...",
    )
    val BUBBLE = listOf(
        "..KKKKKKKKKKKK..",
        ".KWWWWWWWWWWWWK.",
        "KWWWWWWWWWWWWWWK",
        "KWWKKWWKKWWKKWWK",
        "KWWKKWWKKWWKKWWK",
        "KWWWWWWWWWWWWWWK",
        ".KWWWWWWWWWWWWK.",
        "..KKKWWKKKKKKK..",
        "....KWK.........",
        "....KK..........",
    )
    val GLASS = listOf(
        "..KKKKK....",
        ".KWWWWWK...",
        "KWWWWWWWK..",
        "KWGWWWWWK..",
        "KWGWWWWWK..",
        "KWWWWWWWK..",
        ".KWWWWWK...",
        "..KKKKKKK..",
        ".......KBK.",
        "........KBK",
        ".........KK",
    )
    val BOOT = listOf(
        ".....KK.....",
        "....K..K....",
        "....KKKK....",
        "....KPPK....",
        "....KPPK....",
        "....KPPK....",
        "....KPPKKKK.",
        "...KPPSPPPPK",
        "..KPPPPPPPPK",
        "..KKKKKKKKKK",
        "..K.K.K.K...",
    )
    val CASE = listOf(
        "....KKKK....",
        "....K..K....",
        "KKKKKKKKKKKK",
        "KBBBBBBBBBBK",
        "KBBBBBBBBBBK",
        "KKKKKYYKKKKK",
        "KBBBBBBBBBBK",
        "KBBBBBBBBBBK",
        "KKKKKKKKKKKK",
    )
    val STAR = listOf(
        ".....K.....",
        "....KYK....",
        "....KYK....",
        "KKKKYYYKKKK",
        ".KYYYYYYYK.",
        "..KYYYYYK..",
        "..KYYKYYK..",
        ".KYK...KYK.",
        ".KK.....KK.",
    )
    val BOLT = listOf(
        "....KKK",
        "...KYYK",
        "..KYYK.",
        ".KYYKKK",
        "KYYYYYK",
        "KKKYYK.",
        "..KYYK.",
        ".KYK...",
        "KKK....",
    )
    val UP = listOf(
        "....K....",
        "...KYK...",
        "..KYYYK..",
        ".KYYYYYK.",
        "KKKYYYKKK",
        "..KYYYK..",
        "..KYYYK..",
        "..KYYYK..",
        "..KKKKK..",
    )
    val COIN = listOf(
        "..KKKK..",
        ".KYYYYK.",
        "KYYWYYYK",
        "KYWYYBYK",
        "KYYYYBYK",
        "KYYYBBYK",
        ".KYYYYK.",
        "..KKKK..",
    )
    val CROSS = listOf(
        "...KKK...",
        "...KWK...",
        "KKKKWKKKK",
        "KWWWWWWWK",
        "KKKKWKKKK",
        "...KWK...",
        "...KKK...",
    )
}

private const val ART_W = 48
private const val ART_H = 20
private const val GROUND = 15

/** El fondo de cada tipo de nota: dos tonos de cielo. */
private fun skyFor(kind: String): Pair<Color, Color> = when (kind) {
    WorldNews.MERCADO, WorldNews.PRESTAMO -> Color(0xFF1D3A6E) to Color(0xFF2F5AA0)
    WorldNews.CHISME -> Color(0xFF5A1473) to Color(0xFFA32673)
    WorldNews.RUMOR -> Color(0xFF2A1158) to Color(0xFF5A3A9C)
    WorldNews.TITULO -> Color(0xFF7C4A0A) to Color(0xFFE09A2A)
    WorldNews.DIRIGENCIA -> Color(0xFF3A1010) to Color(0xFF7A2222)
    WorldNews.RETIRO -> Color(0xFF2E2E3A) to Color(0xFF55556A)
    WorldNews.TU -> Color(0xFF0E4A3A) to Color(0xFF1E8A5A)
    "CLASICO" -> Color(0xFF3A0808) to Color(0xFF9A2018)
    "CLASICO_GANADO", "ASCENSO" -> Color(0xFF7C4A0A) to Color(0xFFE09A2A)
    "CLASIFICA" -> Color(0xFF0B2A5A) to Color(0xFF2A6AC0)
    else -> Color(0xFF140B33) to Color(0xFF3E1368)
}

internal fun DrawScope.sprite(rows: List<String>, x0: Int, y0: Int, cell: Float, primary: Color, secondary: Color) {
    for ((y, row) in rows.withIndex()) {
        for ((x, ch) in row.withIndex()) {
            val col = when (ch) {
                'K' -> Color(0xFF0B0618)
                'W' -> Color(0xFFF6F2E2)
                'P' -> primary
                'S' -> secondary
                'Y' -> Color(0xFFFFD35A)
                'B' -> Color(0xFF8C5A2A)
                'G' -> Color(0xFFA3A8BA)
                else -> continue
            }
            drawRect(col, Offset((x0 + x) * cell, (y0 + y) * cell), Size(cell + .5f, cell + .5f))
        }
    }
}

/** La ilustración de una nota: cielo, pasto y un dibujito según el tipo, con los colores del club. */
@Composable
fun NewsArt(kind: String, primary: Color, secondary: Color, seed: Int, modifier: Modifier = Modifier, rival: Pair<Color, Color>? = null) {
    Canvas(modifier.aspectRatio(ART_W / ART_H.toFloat())) {
        val cell = size.width / ART_W
        val (top, low) = skyFor(kind)
        for (y in 0 until GROUND) drawRect(if (y < GROUND / 2) top else low, Offset(0f, y * cell), Size(size.width, cell + .5f))
        // Estrellas (siempre las mismas para la misma nota).
        var s = seed
        repeat(6) {
            s = s * 1103515245 + 12345
            val x = ((s ushr 8) and 0x7FFFFFFF) % ART_W
            val y = ((s ushr 3) and 0x7FFFFFFF) % (GROUND - 4)
            drawRect(Color(0xFFE9DEFF), Offset(x * cell, y * cell), Size(cell, cell))
        }
        for (y in GROUND until ART_H) for (x in 0 until ART_W step 6) {
            drawRect(if ((x / 6 + y) % 2 == 0) Color(0xFF1E7A3A) else Color(0xFF176330), Offset(x * cell, y * cell), Size(6 * cell + .5f, cell + .5f))
        }
        drawRect(Color(0xFF35A04E), Offset(0f, GROUND * cell), Size(size.width, cell))
        fun at(rows: List<String>, cx: Int, bottom: Int = GROUND + 1) = sprite(rows, cx - rows[0].length / 2, bottom - rows.size, cell, primary, secondary)
        when (kind) {
            WorldNews.MERCADO -> { at(NewsSprites.JERSEY, 18); at(NewsSprites.PAPER, 32) }
            WorldNews.PRESTAMO -> { at(NewsSprites.JERSEY, 14); at(NewsSprites.ARROW, 27, 12); at(NewsSprites.JERSEY, 38) }
            WorldNews.RETIRO -> { drawRect(Color(0xFF0B0618), Offset(24 * cell, 0f), Size(cell, 4 * cell)); at(NewsSprites.BOOT, 24, 15) }
            WorldNews.TITULO -> { at(NewsSprites.TROPHY, 24); at(NewsSprites.STAR, 10, 9); at(NewsSprites.STAR, 38, 9) }
            WorldNews.CHISME -> { at(NewsSprites.BUBBLE, 20, 12); at(NewsSprites.JERSEY, 34) }
            WorldNews.RUMOR -> { at(NewsSprites.JERSEY, 18); at(NewsSprites.GLASS, 32, 14) }
            WorldNews.DIRIGENCIA -> { at(NewsSprites.CASE, 18); at(NewsSprites.PAPER, 32) }
            WorldNews.TU -> { at(NewsSprites.JERSEY, 20); at(NewsSprites.STAR, 34, 10) }
            "LESION" -> { at(NewsSprites.JERSEY, 18); at(NewsSprites.CROSS, 32, 10) }
            "CLASICO" -> {
                // Las dos camisetas frente a frente, con un rayo en el medio.
                val (ra, rb) = rival ?: (secondary to primary)
                at(NewsSprites.JERSEY, 13)
                sprite(NewsSprites.JERSEY, 35 - NewsSprites.JERSEY[0].length / 2, GROUND + 1 - NewsSprites.JERSEY.size, cell, ra, rb)
                at(NewsSprites.BOLT, 24, 12)
            }
            "CLASICO_GANADO" -> { at(NewsSprites.JERSEY, 18); at(NewsSprites.STAR, 32, 8); at(NewsSprites.STAR, 41, 12); at(NewsSprites.STAR, 6, 10) }
            "ASCENSO" -> { at(NewsSprites.JERSEY, 18); at(NewsSprites.UP, 33, 12); at(NewsSprites.STAR, 42, 8) }
            "CLASIFICA" -> { at(NewsSprites.TROPHY, 30); at(NewsSprites.BALL, 15); at(NewsSprites.STAR, 42, 9) }
            else -> {
                // Un arco con la pelota adentro.
                val ink = Color(0xFF0B0618)
                val post = Color(0xFFF6F2E2)
                for (y in 5..GROUND) { drawRect(post, Offset(12 * cell, y * cell), Size(cell, cell)); drawRect(post, Offset(36 * cell, y * cell), Size(cell, cell)) }
                drawRect(post, Offset(12 * cell, 5 * cell), Size(25 * cell, cell))
                for (y in 6 until GROUND) for (x in 13 until 36) if ((x + y) % 3 == 0) drawRect(Color(0x55F6F2E2), Offset(x * cell, y * cell), Size(cell, cell))
                drawRect(ink, Offset(12 * cell, 4 * cell), Size(25 * cell, cell))
                at(NewsSprites.BALL, 28, GROUND)
            }
        }
    }
}

/** Un dibujito suelto de [NewsSprites] (para íconos), con los colores que se le pasen. */
@Composable
fun PixelIcon(rows: List<String>, modifier: Modifier = Modifier, primary: Color = C.Lime, secondary: Color = C.Amber) {
    Canvas(modifier.aspectRatio(rows[0].length / rows.size.toFloat())) {
        sprite(rows, 0, 0, size.width / rows[0].length, primary, secondary)
    }
}

/** Los colores con los que se pinta una nota: los del club si hay uno, si no los del juego. */
internal fun colorsFor(c: Career, n: NewsLine): Pair<Color, Color> {
    val club = c.clubs.firstOrNull { it.id == n.clubId } ?: return C.Lime to C.Bg
    return Color(club.primary) to Color(club.secondary)
}

/** "hoy", "ayer", "hace 3 días" (en días del juego). */
fun newsAgo(c: Career, day: Int): String = when (val d = c.day - day) {
    0 -> "hoy"
    1 -> "ayer"
    else -> "hace $d días"
}

// ---------------------------------------------------------------- la pantalla

private enum class NewsFilter(val label: String, val kinds: Set<String>?) {
    ALL("Todas", null),
    MARKET("Mercado", setOf(WorldNews.MERCADO, WorldNews.PRESTAMO, WorldNews.RETIRO)),
    GOSSIP("Chismes y rumores", setOf(WorldNews.CHISME, WorldNews.RUMOR)),
    MATCHES("Partidos", setOf(WorldNews.RESULTADO, WorldNews.LIGA, WorldNews.TITULO)),
    MINE("Tu club", null),
}

/** El diario del juego: pases, préstamos, retiros, chismes, resultados y lo tuyo. Todo sale de la partida. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewsScreen(vm: GameViewModel) {
    BackHandler(onBack = vm::closeNews)
    val c = vm.career ?: return
    androidx.compose.runtime.LaunchedEffect(Unit) { com.goalfromme.audio.GameAudio.play(com.goalfromme.audio.Sfx.PAPER) }
    var filter by remember { mutableStateOf(NewsFilter.ALL) }
    val all = c.news.asReversed()
    val shown = when (filter) {
        NewsFilter.ALL -> all
        NewsFilter.MINE -> all.filter { it.clubId == c.clubId || it.kind == WorldNews.TU }
        else -> all.filter { it.kind in filter.kinds!! }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SecondaryButton("Volver", onClick = vm::closeNews)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("EL DIARIO", style = T.Display.copy(fontSize = 34.sp), textAlign = TextAlign.Center)
                Text("Temporada ${c.season} · semana ${c.week}", style = T.Small)
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NewsFilter.entries.forEach { f -> SelectChip(f.label, filter == f) { filter = f } }
        }
        Vspace(8.dp)
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (shown.isEmpty()) {
                item {
                    Panel {
                        Text(
                            if (all.isEmpty()) "Todavía no hay noticias. Juega unos días: el mercado, los partidos y los chismes llenan el diario."
                            else "No hay noticias de este tipo por ahora.",
                            style = T.Body,
                        )
                    }
                }
            }
            items(shown) { n -> NewsCard(c, n) }
            if (shown.isNotEmpty()) {
                item {
                    Text(
                        "Las noticias las escribe el juego con lo que pasa en tu partida. Se guardan las últimas ${WorldNews.MAX}.",
                        style = T.Small.copy(fontSize = 15.sp, color = C.Faint),
                        modifier = Modifier.navigationBarsPadding(),
                    )
                }
            }
        }
    }
}

internal fun kindLabel(kind: String) = when (kind) {
    WorldNews.MERCADO -> "PASE"
    WorldNews.PRESTAMO -> "PRÉSTAMO"
    WorldNews.RETIRO -> "RETIRO"
    WorldNews.CHISME -> "CHISME"
    WorldNews.RUMOR -> "RUMOR"
    WorldNews.TITULO -> "TÍTULO"
    WorldNews.DIRIGENCIA -> "DIRIGENCIA"
    WorldNews.RESULTADO -> "RESULTADO"
    WorldNews.TU -> "TÚ"
    "LESION" -> "LESIÓN"
    else -> "LIGA"
}

@Composable
private fun NewsCard(c: Career, n: NewsLine) {
    val (a, b) = colorsFor(c, n)
    Column(
        Modifier
            .fillMaxWidth()
            .pxShadow()
            .clip(PxShape)
            .background(C.Surface)
            .border(3.dp, C.Line, PxShape),
    ) {
        Box(Modifier.fillMaxWidth()) {
            NewsArt(n.kind, a, b, n.title.hashCode() xor n.day, Modifier.fillMaxWidth())
            Box(Modifier.align(Alignment.TopStart).padding(8.dp).clip(PxShape).background(C.Amber).padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text(kindLabel(n.kind), style = T.Label.copy(fontSize = 8.sp, color = C.Ink))
            }
        }
        Column(Modifier.padding(12.dp)) {
            Text("${n.outlet}  ·  ${newsAgo(c, n.day)}", style = T.Small.copy(fontSize = 16.sp, color = C.Lime), maxLines = 1)
            Vspace(2.dp)
            Text(n.title, style = T.Title.copy(fontSize = 24.sp, lineHeight = 26.sp))
            Vspace(4.dp)
            Text(n.text, style = T.Small)
        }
    }
}

/** Tarjeta de la pestaña HOY (las dos historias): la tapa del diario con los últimos titulares. Lleva al diario. */
@Composable
fun NewsPromoCard(vm: GameViewModel) {
    val c = vm.career ?: return
    val latest = c.news.asReversed().take(3)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(PxShape)
            .background(C.Surface)
            .border(2.dp, C.Line, PxShape)
            .tapClickable(onClick = vm::openNews)
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("El diario", Modifier.weight(1f))
            Text("Leer todo ›", style = T.Small.copy(color = C.Lime))
        }
        Vspace(6.dp)
        if (latest.isEmpty()) {
            Text("Todavía no hay noticias.", style = T.Small)
        }
        latest.forEachIndexed { i, n ->
            val (a, b) = colorsFor(c, n)
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                NewsArt(n.kind, a, b, n.title.hashCode() xor n.day, Modifier.width(if (i == 0) 96.dp else 64.dp).clip(PxShape))
                Hspace(10.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        n.title,
                        style = (if (i == 0) T.Title.copy(fontSize = 20.sp, lineHeight = 22.sp) else T.Body.copy(fontSize = 17.sp, lineHeight = 19.sp)),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text("${n.outlet} · ${newsAgo(c, n.day)}", style = T.Small.copy(fontSize = 13.sp, color = C.Faint), maxLines = 1)
                }
            }
        }
    }
}
