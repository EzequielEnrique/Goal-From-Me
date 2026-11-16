package com.goalfromme.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.FilterQuality
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.transformations
import com.goalfromme.GameViewModel
import com.goalfromme.data.NetPrefs
import com.goalfromme.data.NewsFeed
import com.goalfromme.data.NewsItem

/**
 * La foto de portada de una nota, pixelada para que combine con el juego ([cols] píxeles de ancho). Si no hay (o no
 * carga) queda un recuadro del color del juego.
 */
@Composable
private fun NewsImage(item: NewsItem, modifier: Modifier, cols: Int = 72) {
    if (item.image == null) {
        Box(modifier.background(C.Surface2))
    } else {
        val ctx = LocalPlatformContext.current
        val request = remember(item.image, cols) {
            ImageRequest.Builder(ctx).data(item.image).transformations(Pixelate(cols)).build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.None,
            placeholder = ColorPainter(C.Surface2),
            error = ColorPainter(C.Surface2),
            modifier = modifier.background(C.Surface2),
        )
    }
}

/** Noticias de fútbol de varios medios: últimos fichajes y novedades de los futbolistas. Tocar una nota abre el sitio del medio. */
@Composable
fun NewsScreen(vm: GameViewModel) {
    BackHandler(onBack = vm::closeNews)
    var onlyTransfers by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    val now = System.currentTimeMillis()
    val shown = if (onlyTransfers) vm.news.filter { it.transfer } else vm.news

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SecondaryButton("Volver", onClick = vm::closeNews)
            Text("NOTICIAS", style = T.Display.copy(fontSize = 34.sp), modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            SecondaryButton("Actualizar", enabled = !vm.newsLoading && NetPrefs.newsOnline) { vm.loadNews(force = true) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectChip("Todas", !onlyTransfers) { onlyTransfers = false }
            SelectChip("Fichajes", onlyTransfers) { onlyTransfers = true }
        }
        Vspace(8.dp)
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                when {
                    !NetPrefs.newsOnline -> Text("Las noticias por Internet están apagadas en Ajustes: se ven las últimas que se guardaron.", style = T.Small.copy(color = C.Amber))
                    vm.newsOffline && vm.news.isNotEmpty() -> Text("Sin conexión: se ven las últimas noticias que se guardaron.", style = T.Small.copy(color = C.Amber))
                    vm.newsLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = C.Lime, strokeWidth = 3.dp)
                        Hspace(10.dp)
                        Text("Buscando las últimas noticias…", style = T.Small)
                    }
                    vm.newsFetchedAt > 0L -> Text("Actualizado ${NewsFeed.ago(vm.newsFetchedAt, now)}", style = T.Small)
                }
            }
            if (shown.isEmpty() && !vm.newsLoading) {
                item {
                    Panel {
                        Text(
                            when {
                                onlyTransfers && vm.news.isNotEmpty() -> "Por ahora no hay fichajes en las noticias."
                                vm.newsOffline || !NetPrefs.newsOnline -> "No hay noticias guardadas. Conéctate a Internet para ver las últimas."
                                else -> "No hay noticias por ahora."
                            },
                            style = T.Body,
                        )
                    }
                }
            }
            items(shown, key = { it.link }) { item ->
                NewsCard(item, now) { runCatching { uri.openUri(item.link) } }
            }
            if (shown.isNotEmpty()) {
                item {
                    Text(
                        "Las noticias son de cada medio, que aparece en cada nota. Toca una para leerla completa en su sitio.",
                        style = T.Small.copy(fontSize = 15.sp, color = C.Faint),
                        modifier = Modifier.navigationBarsPadding(),
                    )
                }
            }
        }
    }
}

@Composable
private fun NewsCard(item: NewsItem, now: Long, onOpen: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .pxShadow()
            .clip(PxShape)
            .background(C.Surface)
            .border(3.dp, C.Line, PxShape)
            .tapClickable(onClick = onOpen),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            NewsImage(item, Modifier.fillMaxSize())
            if (item.image == null) {
                Text(up(item.source), style = T.Label, modifier = Modifier.align(Alignment.Center))
            }
            if (item.transfer) {
                Box(Modifier.align(Alignment.TopStart).padding(8.dp).clip(PxShape).background(C.Amber).padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Text("FICHAJE", style = T.Label.copy(fontSize = 8.sp, color = C.Ink))
                }
            }
        }
        Column(Modifier.padding(12.dp)) {
            Text("${item.source}  ·  ${com.goalfromme.i18n.I18n.tr(NewsFeed.ago(item.publishedMs, now))}", style = T.Small.copy(fontSize = 16.sp, color = C.Lime), maxLines = 1)
            Vspace(2.dp)
            Text(item.title, style = T.Title.copy(fontSize = 24.sp, lineHeight = 26.sp), maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (item.summary.isNotEmpty()) {
                Vspace(4.dp)
                Text(item.summary, style = T.Small, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Tarjeta de la pestaña HOY: el último titular con su foto. Lleva a las noticias. */
@Composable
fun NewsPromoCard(vm: GameViewModel) {
    val top = vm.news.firstOrNull { it.image != null } ?: vm.news.firstOrNull()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(PxShape)
            .background(C.Surface)
            .border(2.dp, C.Line, PxShape)
            .tapClickable(onClick = vm::openNews)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (top != null) {
            NewsImage(top, Modifier.size(64.dp).clip(PxShape), cols = 24)
            Hspace(12.dp)
        }
        Column(Modifier.weight(1f)) {
            SectionLabel("Noticias del fútbol")
            Vspace(3.dp)
            Text(
                top?.title ?: "Fichajes y novedades de los futbolistas, al día.",
                style = T.Body.copy(fontSize = 19.sp, lineHeight = 21.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Hspace(8.dp)
        Text("›", style = T.Display.copy(fontSize = 34.sp, color = C.Lime))
    }
}
