package org.podbahn.app.ui

import android.graphics.Paint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import kotlin.math.*

/** Where browsing has got to. Deliberately nothing to do with what is playing. */
class FlowPlace {
    var page by mutableIntStateOf(-1)
    var open by mutableStateOf(false)
}

private val ALBUMS = LibraryQuery(BrowseTab.ALBUMS)

@Composable
internal fun CoverFlow(state: PlayerUiState, actions: PlayerActions, place: FlowPlace, wide: Boolean,
                       onPlayed: () -> Unit, modifier: Modifier) {
    LaunchedEffect(state.demo, place.open) { if (!place.open) actions.show(ALBUMS) }
    val listing = state.listings[ALBUMS] ?: Listing()
    Column(modifier) {
        if (listing.count <= 0) {
            Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black), contentAlignment = Alignment.Center) {
                Text(listing.error ?: if (listing.count == 0) "No albums" else "Loading albums…", color = Muted, fontSize = 19.sp,
                    modifier = Modifier.testTag("shelf-title"))
            }
        } else if (place.open) {
            AlbumIndex(state, actions, place, listing, wide, onPlayed, Modifier.weight(1f).fillMaxWidth())
        } else {
            Shelf(state, actions, place, listing, Modifier.weight(1f).fillMaxWidth())
        }
        MiniPlayer(state, actions, onPlayed)
    }
}

/** The design lab's reflected sleeves, fed by the real album list. */
@Composable
private fun Shelf(state: PlayerUiState, actions: PlayerActions, place: FlowPlace, listing: Listing, modifier: Modifier) {
    val start = place.page.takeIf { it in 0 until listing.count }
        ?: listing.rows.values.firstOrNull { it.title == state.album }?.index ?: 0
    val pager = rememberPagerState(initialPage = start, pageCount = { listing.count })
    val scope = rememberCoroutineScope()
    val current = pager.currentPage
    LaunchedEffect(current, listing.count) {
        place.page = current
        (current - 3..current + 3).filter { it in 0 until listing.count && it !in listing.rows }
            .forEach { actions.load(ALBUMS, it) }
    }
    val covers = (current - 6..current + 6).filter { it in 0 until listing.count }.associateWith { i ->
        val row = listing.rows[i]
        sleeveBitmap(row?.album.orEmpty(), row?.let { state.covers[it.album] }, state.demo)
    }
    BoxWithConstraints(modifier.background(Color.Black)) {
        val w = maxWidth
        val side = minOf(maxHeight * 0.68f, w * 0.405f)
        HorizontalPager(state = pager, pageSize = PageSize.Fixed(side), contentPadding = PaddingValues(horizontal = (w - side) / 2),
            modifier = Modifier.fillMaxSize().testTag("shelf")) { i ->
            Box(Modifier.fillMaxSize().testTag("sleeve-$i").clickable(onClickLabel = listing.rows[i]?.title) {
                if (i == pager.currentPage) place.open = true
                else scope.launch { pager.animateScrollToPage(i) }
            })
        }
        Canvas(Modifier.fillMaxSize()) {
            val pos = pager.currentPage + pager.currentPageOffsetFraction
            val edge = side.toPx()
            val mid = size.width / 2
            val y = size.height * 0.403f
            val canvas = drawContext.canvas.nativeCanvas
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            // Project the far sleeves first. Outer edges are closer to the viewer.
            for (i in covers.keys.sortedByDescending { abs(it - pos) }) {
                val image = covers.getValue(i).asAndroidBitmap()
                val iw = image.width.toFloat()
                val ih = image.height.toFloat()
                val source = floatArrayOf(0f, 0f, iw, 0f, iw, ih, 0f, ih)
                val offset = i - pos
                val t = abs(offset).coerceAtMost(1f)
                val x = mid + sign(offset) * edge * (0.65f * t + 0.215f * max(0f, abs(offset) - 1f))
                val half = edge * (0.5f - 0.29f * t)
                val left = edge * (0.5f - 0.12f * t - 0.09f * sign(offset) * t)
                val right = edge * (0.5f - 0.12f * t + 0.09f * sign(offset) * t)
                fun project(mirror: Boolean) {
                    val yl = y + left
                    val yr = y + right
                    val dest = if (mirror) floatArrayOf(x - half, yl + 2 * left, x + half, yr + 2 * right, x + half, yr, x - half, yl)
                        else floatArrayOf(x - half, y - left, x + half, y - right, x + half, yr, x - half, yl)
                    val matrix = android.graphics.Matrix()
                    matrix.setPolyToPoly(source, 0, dest, 0, 4)
                    // Occlude the rear reflections before blending with the floor.
                    if (mirror) {
                        paint.color = android.graphics.Color.BLACK
                        canvas.drawPath(android.graphics.Path().apply {
                            moveTo(dest[0], dest[1])
                            for (k in 2..6 step 2) lineTo(dest[k], dest[k + 1])
                            close()
                        }, paint)
                        paint.alpha = 142
                    } else paint.alpha = 255
                    canvas.drawBitmap(image, matrix, paint)
                }
                project(true)
                project(false)
            }
            // Let the mirror continue through the caption to the bottom edge.
            val floor = y + edge * 0.5f
            drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.6f to Color.Black.copy(alpha = 0.49f),
                1f to Color.Black, startY = floor, endY = size.height))
        }
        val row = listing.rows[pager.currentPage]
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(row?.title ?: "Loading…", color = Color.White, fontSize = 26.sp, letterSpacing = (-0.45).sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("shelf-title"))
            val detail = row?.let { if (state.demo) it.artist else it.subtitle }.orEmpty()
            if (detail.isNotEmpty()) Text(detail, color = Color(0xffbbbbbd), fontSize = 18.sp)
        }
    }
}

/** The lab's album index and track list. Looking at another album changes nothing that is playing. */
@Composable
private fun AlbumIndex(state: PlayerUiState, actions: PlayerActions, place: FlowPlace, listing: Listing, wide: Boolean,
                       onPlayed: () -> Unit, modifier: Modifier) {
    if (!LocalInspectionMode.current) BackHandler { place.open = false }
    val selected = place.page.coerceIn(0, listing.count - 1)
    val album = listing.rows[selected]
    val query = LibraryQuery(BrowseTab.ALBUMS, selected, album?.title.orEmpty())
    LaunchedEffect(query, state.demo) { if (album != null) actions.show(query) }
    val tracks = state.listings[query] ?: Listing()
    Column(modifier) {
        Row(Modifier.fillMaxWidth().background(BarMetal).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            AluTab("‹  Covers", "flow-back") { place.open = false }
            Text(album?.title.orEmpty(), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            if (wide) {
                LazyColumn(Modifier.weight(1f).fillMaxHeight().background(IndexPaper).testTag("flow-index")) {
                    items(listing.count, key = { it }) { i ->
                        val row = listing.rows[i]
                        if (row == null) LaunchedEffect(i) { actions.load(ALBUMS, i) }
                        val on = i == selected
                        Row(Modifier.fillMaxWidth().height(78.dp).background(if (on) SelectedBlue else IndexRow)
                            .testTag("index-$i").clickable { place.page = i }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Sleeve(row?.album.orEmpty(), row?.let { state.covers[it.album] }, state.demo, Modifier.size(60.dp))
                            Column(Modifier.weight(1f)) {
                                Text(row?.title ?: "…", color = if (on) Color.White else IndexInk, fontSize = 20.sp,
                                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val detail = row?.let { if (state.demo) it.artist else it.subtitle }.orEmpty()
                                if (detail.isNotEmpty())
                                    Text(detail, color = if (on) Color.White else Color.DarkGray, fontSize = 15.sp, maxLines = 1)
                            }
                            Text("›", fontSize = 30.sp, color = if (on) Color.White else IndexInk)
                        }
                    }
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxHeight().background(BodyMetal).testTag("flow-tracks"),
                horizontalAlignment = Alignment.CenterHorizontally, contentPadding = PaddingValues(14.dp)) {
                item {
                    Sleeve(album?.album.orEmpty(), album?.let { state.covers[it.album] }, state.demo,
                        Modifier.size(150.dp).sleeveShadow(), album?.title)
                    Spacer(Modifier.height(12.dp))
                }
                val empty = tracks.error ?: when (tracks.count) { -1 -> "Loading…"; 0 -> "No tracks"; else -> null }
                if (empty != null) item { Text(empty, color = Muted) }
                else items(tracks.count, key = { it }) { i ->
                    val row = tracks.rows[i]
                    if (row == null) LaunchedEffect(query, i) { actions.load(query, i) }
                    Row(Modifier.fillMaxWidth().height(64.dp).testTag("song-$i")
                        .clickable(enabled = row != null) { row?.let { actions.play(query, it); onPlayed() } }
                        .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("%02d".format(i + 1), color = Color.Gray, fontSize = 15.sp, modifier = Modifier.width(44.dp))
                        Text(row?.title ?: "…", color = Color.White, fontSize = 19.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        MediaGlyph("play", Color.LightGray, Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}
