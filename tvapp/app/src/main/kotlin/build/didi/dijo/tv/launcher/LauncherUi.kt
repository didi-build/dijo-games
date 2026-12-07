package build.didi.dijo.tv.launcher

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import build.didi.dijo.tv.core.launcher.Catalog
import build.didi.dijo.tv.core.launcher.Game
import build.didi.dijo.tv.core.launcher.PlayerChip
import build.didi.dijo.tv.core.launcher.buildView
import kotlinx.coroutines.delay

/** Status shown in the top bar: where phones join and whether the relay is healthy. */
data class HostStatus(
    val joinAddress: String?,
    val relayHealthy: Boolean,
    val fpsMeter: Boolean = false,
    /** Version of a downloaded, verified update waiting for Install (e.g. "v4"); null = none. */
    val updateReady: String? = null,
    /** The "Check for updates" chip's label; null hides it (the Update ready pill replaces it). */
    val checkLabel: String? = "Check for updates",
)

/** TV-safe margins: ~5% of a 960x540 dp screen. */
private val SafeX = 48.dp
private val SafeY = 27.dp

@Composable
fun LauncherApp(
    catalog: Catalog?,
    error: String?,
    status: HostStatus,
    onCheckUpdates: () -> Unit = {},
    onInstallUpdate: () -> Unit = {},
    onHost: (Game) -> Unit,
) {
    var updatePanel by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Dijo.Bg).drawBehind { glows() }) {
        when {
            error != null -> Message("Couldn't load the games", error)
            catalog == null -> Message("Getting the games ready…", null)
            else -> Screens(catalog, status, onCheckUpdates, onUpdate = { updatePanel = true }, onHost)
        }
        val ready = status.updateReady
        if (updatePanel && ready != null) {
            UpdatePanel(ready, onInstall = { updatePanel = false; onInstallUpdate() }, onDismiss = { updatePanel = false })
        }
        if (status.fpsMeter) FpsMeter(Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
    }
}

/**
 * The calm "an update is ready" signal: a small purple dot and two words, only on the launcher's
 * home screen (never on a game screen). Selecting it opens [UpdatePanel].
 */
@Composable
private fun UpdatePill(onClick: () -> Unit) = Surface(
    onClick = onClick,
    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
    colors = ClickableSurfaceDefaults.colors(
        containerColor = Dijo.Surface, contentColor = Dijo.Ink,
        focusedContainerColor = Dijo.Ink, focusedContentColor = Dijo.Bg,
    ),
    border = ClickableSurfaceDefaults.border(
        border = Border(BorderStroke(1.dp, Dijo.Iris.copy(alpha = 0.55f))),
        focusedBorder = Border(BorderStroke(1.dp, Dijo.Ink)),
    ),
    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
) {
    Row(Modifier.padding(start = 14.dp, end = 16.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(Dijo.Iris))
        Spacer(Modifier.width(9.dp))
        Text("Update ready", fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
    }
}

/**
 * Install, asked once and plainly. Focus stays inside the panel; Back or "Not now" closes it and
 * the pill stays, so it can be installed any time later.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun UpdatePanel(version: String, onInstall: () -> Unit, onDismiss: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    val install = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { install.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Dijo.Bg.copy(alpha = 0.72f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .width(560.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Dijo.Bg2)
                .background(Dijo.Surface2)
                .padding(horizontal = 40.dp, vertical = 36.dp)
                .focusProperties { exit = { FocusRequester.Cancel } }   // D-pad can't wander behind
                .focusGroup(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Kicker carries 6 dp of bottom padding; match it so the dot centres on the text.
                Box(Modifier.padding(bottom = 6.dp).size(8.dp).clip(CircleShape).background(Dijo.Iris))
                Spacer(Modifier.width(10.dp))
                Kicker("Update ready")
            }
            Text("Dijo Games $version is ready", color = Dijo.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 34.sp, lineHeight = 38.sp)
            Spacer(Modifier.height(14.dp))
            Text(
                "Installing takes about a minute. Dijo Games closes and opens again by itself.",
                color = Dijo.InkSoft, fontFamily = Dijo.Body, fontSize = 18.sp, lineHeight = 27.sp,
            )
            Spacer(Modifier.height(8.dp))
            Text("Android may ask you to confirm.", color = Dijo.Mute, fontFamily = Dijo.Body, fontSize = 15.sp)
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ActionButton("Install", primary = true, modifier = Modifier.focusRequester(install), onClick = onInstall)
                ActionButton("Not now", primary = false, onClick = onDismiss)
            }
        }
    }
}

/** Same readout as the web pages' meter (theme/live.js): frames per second and the longest
 *  gap between frames over the last second, measured on Compose's frame clock. */
@Composable
private fun FpsMeter(modifier: Modifier) {
    var text by remember { mutableStateOf("… fps") }
    LaunchedEffect(Unit) {
        var frames = 0; var worst = 0L
        var last = withFrameNanos { it }; var start = last
        while (true) {
            val t = withFrameNanos { it }
            worst = maxOf(worst, t - last); last = t; frames++
            if (t - start >= 1_000_000_000L) {
                text = "${(frames * 1e9 / (t - start)).toInt()} fps · worst ${worst / 1_000_000} ms"
                frames = 0; worst = 0; start = t
            }
        }
    }
    Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 10.dp, vertical = 6.dp))
}

/** The same three soft glows as the Doot theme's page background. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.glows() {
    fun glow(c: Color, alpha: Float, x: Float, y: Float, r: Float) = drawRect(
        Brush.radialGradient(listOf(c.copy(alpha = alpha), Color.Transparent), Offset(size.width * x, size.height * y), size.width * r),
    )
    glow(Dijo.Iris, 0.20f, 0.88f, -0.12f, 0.50f)
    glow(Dijo.GlowBlue, 0.18f, -0.12f, 0.30f, 0.45f)
    glow(Dijo.GlowViolet, 0.16f, 0.55f, 1.25f, 0.55f)
}

@Composable
private fun Message(title: String, detail: String?) = Column(
    Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(title, color = Dijo.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp)
    if (detail != null) Text(detail, color = Dijo.InkSoft, fontFamily = Dijo.Body, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp))
}

@Composable
private fun Screens(catalog: Catalog, status: HostStatus, onCheckUpdates: () -> Unit, onUpdate: () -> Unit, onHost: (Game) -> Unit) {
    var chip by remember { mutableStateOf(PlayerChip.ANY) }
    var open by remember { mutableStateOf<Game?>(null) }
    var restoreFocusTo by remember { mutableStateOf<String?>(null) }
    // Hoisted so scroll positions survive opening a game's detail screen.
    val columnState = rememberLazyListState()
    val rowStates = remember { mutableMapOf<String, LazyListState>() }

    val game = open
    if (game != null) {
        Detail(catalog, game, onHost = { onHost(game) }, onBack = { restoreFocusTo = game.id; open = null })
    } else {
        Home(
            catalog, status, chip, onChip = { chip = it }, onCheckUpdates, onUpdate, columnState, rowStates,
            restoreFocusTo = restoreFocusTo, onRestored = { restoreFocusTo = null },
            onOpen = { open = it },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun pivot(fraction: Float, leadPx: Float = 0f) = object : BringIntoViewSpec {
    // Keep the focused item at a fixed keyline (Netflix-style) instead of the edge.
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        offset - containerSize * fraction - leadPx
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Home(
    catalog: Catalog,
    status: HostStatus,
    chip: PlayerChip,
    onChip: (PlayerChip) -> Unit,
    onCheckUpdates: () -> Unit,
    onUpdate: () -> Unit,
    columnState: LazyListState,
    rowStates: MutableMap<String, LazyListState>,
    restoreFocusTo: String?,
    onRestored: () -> Unit,
    onOpen: (Game) -> Unit,
) {
    val view = remember(catalog, chip) { buildView(catalog, chip) }
    var focused by remember(view) { mutableStateOf(view.all.firstOrNull()) }
    LaunchedEffect(view) { if (restoreFocusTo == null) columnState.scrollToItem(0) }
    // The hero follows focus after a short rest, so fast scrolling doesn't decode every cover.
    var hero by remember { mutableStateOf(focused) }
    LaunchedEffect(focused) { delay(140); hero = focused }
    val firstCard = remember { FocusRequester() }
    // First focus once the first row has been laid out (it isn't on the very first frame).
    LaunchedEffect(Unit) {
        if (restoreFocusTo != null) return@LaunchedEffect
        repeat(20) { if (runCatching { firstCard.requestFocus() }.isSuccess) return@LaunchedEffect; delay(50) }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(chip, onChip, onCheckUpdates, onUpdate, status)
        Hero(hero, catalog, Modifier.fillMaxWidth().height(250.dp))
        if (view.all.isEmpty()) {
            Text("No games for that many players.", color = Dijo.InkSoft, fontFamily = Dijo.Body, fontSize = 18.sp, modifier = Modifier.padding(horizontal = SafeX, vertical = 24.dp))
        }
        // Lead = the row title above the focused card, so it stays in view.
        val lead = with(LocalDensity.current) { 52.dp.toPx() }
        CompositionLocalProvider(LocalBringIntoViewSpec provides pivot(0f, lead)) {
            LazyColumn(state = columnState, contentPadding = PaddingValues(bottom = 200.dp), modifier = Modifier.fillMaxSize()) {
                val rows = buildList {
                    if (view.featured.isNotEmpty()) add("featured" to ("Featured" to view.featured))
                    view.shelves.forEach { add(it.shelf.id to (it.shelf.name to it.games)) }
                }
                items(rows, key = { it.first }) { (id, row) ->
                    val (title, games) = row
                    ShelfRow(
                        title, games, rowStates.getOrPut(id) { LazyListState() },
                        firstCard = if (id == rows.first().first) firstCard else null,
                        restoreFocusTo = restoreFocusTo, onRestored = onRestored,
                        onFocus = { focused = it }, onOpen = onOpen,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBar(chip: PlayerChip, onChip: (PlayerChip) -> Unit, onCheckUpdates: () -> Unit, onUpdate: () -> Unit, status: HostStatus) = Row(
    Modifier.fillMaxWidth().padding(start = SafeX, end = SafeX, top = SafeY, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text("dijo", color = Dijo.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 30.sp)
    Spacer(Modifier.width(32.dp))
    Text("PLAYERS", color = Dijo.Mute, fontFamily = Dijo.Body, fontSize = 12.sp, letterSpacing = 2.sp)
    Spacer(Modifier.width(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlayerChip.entries.forEach { c -> Chip(c.label, selected = c == chip) { onChip(c) } }
    }
    Spacer(Modifier.weight(1f))
    // An available update takes the place of the relay dot and join text (Doot shows the join
    // address in every lobby anyway): one calm signal, and the bar never overflows a 1080p screen.
    if (status.updateReady != null) {
        UpdatePill(onClick = onUpdate)
    } else {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (status.relayHealthy) Dijo.Ok else Dijo.Bad))
        Spacer(Modifier.width(10.dp))
        Text(
            status.joinAddress?.let { "Join at $it" } ?: "Not on Wi-Fi: phones can't join",
            color = Dijo.InkSoft, fontFamily = Dijo.Body, fontSize = 14.sp, maxLines = 1,
        )
    }
    Spacer(Modifier.width(16.dp))
    status.checkLabel?.let { Chip(it, selected = false, onClick = onCheckUpdates) }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) = Surface(
    onClick = onClick,
    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
    colors = ClickableSurfaceDefaults.colors(
        containerColor = if (selected) Dijo.Iris.copy(alpha = 0.22f) else Dijo.Surface,
        contentColor = if (selected) Dijo.Ink else Dijo.InkSoft,
        focusedContainerColor = Dijo.Ink, focusedContentColor = Dijo.Bg,
    ),
    border = ClickableSurfaceDefaults.border(
        border = Border(BorderStroke(1.dp, if (selected) Dijo.Iris else Dijo.Line)),
        focusedBorder = Border(BorderStroke(1.dp, Dijo.Ink)),
    ),
    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
) {
    Text(label, fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp))
}

@Composable
private fun Hero(game: Game?, catalog: Catalog, modifier: Modifier) = Crossfade(game, animationSpec = tween(260), modifier = modifier, label = "hero") { g ->
    if (g == null) return@Crossfade
    Box(Modifier.fillMaxSize()) {
        FadedArt(g, artWidth = 0.6f, modifier = Modifier.fillMaxSize())
        Column(Modifier.padding(start = SafeX, top = 18.dp).widthIn(max = 500.dp)) {
            Kicker(catalog.shelves.firstOrNull { it.id == g.shelf }?.name ?: "")
            val long = g.name.length > 16
            Text(g.name, color = Dijo.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = if (long) 36.sp else 46.sp, lineHeight = if (long) 38.sp else 48.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Text(g.blurb, color = Dijo.InkSoft, fontFamily = Dijo.Body, fontSize = 17.sp, lineHeight = 25.sp, maxLines = if (long) 2 else 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            Pill(g.players.label)
        }
    }
}

/** Hero art on the right; its edges are faded in the bitmap itself (see [Covers.Size.HERO]). */
@Composable
private fun FadedArt(game: Game, artWidth: Float, modifier: Modifier) = Box(modifier) {
    CoverImage(game, Covers.Size.HERO, Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(artWidth), placeholder = false)
}

@Composable
private fun Kicker(text: String) = Text(
    text.uppercase(), color = Dijo.Mute, fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 2.5.sp,
    modifier = Modifier.padding(bottom = 6.dp),
)

@Composable
private fun Pill(text: String) = Text(
    text, color = Dijo.Ink, fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
    modifier = Modifier.clip(RoundedCornerShape(50)).background(Dijo.Surface2).padding(horizontal = 14.dp, vertical = 6.dp),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShelfRow(
    title: String,
    games: List<Game>,
    state: LazyListState,
    firstCard: FocusRequester?,
    restoreFocusTo: String?,
    onRestored: () -> Unit,
    onFocus: (Game) -> Unit,
    onOpen: (Game) -> Unit,
) = Column(Modifier.padding(bottom = 18.dp)) {
    Text(title, color = Dijo.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, modifier = Modifier.padding(start = SafeX, bottom = 10.dp))
    CompositionLocalProvider(LocalBringIntoViewSpec provides pivot(0.05f)) {
        LazyRow(
            state = state,
            contentPadding = PaddingValues(horizontal = SafeX, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            items(games, key = { it.id }) { g ->
                val requester = remember { FocusRequester() }
                if (g.id == restoreFocusTo) LaunchedEffect(Unit) { runCatching { requester.requestFocus() }; onRestored() }
                GameCard(
                    g,
                    Modifier
                        .then(if (firstCard != null && g == games.first()) Modifier.focusRequester(firstCard) else Modifier)
                        .focusRequester(requester)
                        .onFocusChanged { if (it.isFocused) onFocus(g) },
                ) { onOpen(g) }
            }
        }
    }
}

@Composable
private fun GameCard(game: Game, modifier: Modifier, onClick: () -> Unit) = Column(Modifier.width(232.dp)) {
    Surface(
        onClick = onClick,
        modifier = modifier.width(232.dp).height(130.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(containerColor = Dijo.Surface, focusedContainerColor = Dijo.Surface),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Dijo.Line)),
            focusedBorder = Border(BorderStroke(3.dp, Dijo.Iris)),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(Dijo.Iris.copy(alpha = 0.55f), 14.dp)),
    ) {
        CoverImage(game, Covers.Size.CARD, Modifier.fillMaxSize())
    }
    Text(
        game.name, color = Dijo.InkSoft, fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp, start = 2.dp),
    )
}

@Composable
private fun CoverImage(game: Game, size: Covers.Size, modifier: Modifier, placeholder: Boolean = true) {
    val path = game.cover
    val bitmap: Bitmap? by produceState(path?.let { Covers.cached(it, size) }, path, size) {
        if (path != null && value == null) value = Covers.load(path, size)
    }
    Box(modifier) {
        // Heroes keep the whole image (their faded edges would be cropped off), pinned right.
        val scale = if (size == Covers.Size.HERO) ContentScale.FillHeight else ContentScale.Crop
        bitmap?.let { Image(it.asImageBitmap(), contentDescription = game.name, contentScale = scale, alignment = Alignment.CenterEnd, modifier = Modifier.fillMaxSize()) }
            ?: if (placeholder) Box(Modifier.fillMaxSize().background(Dijo.Surface2)) else Unit
    }
}

@Composable
private fun Detail(catalog: Catalog, game: Game, onHost: () -> Unit, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    val hostButton = remember { FocusRequester() }
    LaunchedEffect(game.id) { runCatching { hostButton.requestFocus() } }
    Box(Modifier.fillMaxSize()) {
        FadedArt(game, artWidth = 0.66f, modifier = Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.CenterStart).padding(start = SafeX + 16.dp).widthIn(max = 540.dp)) {
            Kicker(catalog.shelves.firstOrNull { it.id == game.shelf }?.name ?: "")
            Text(game.name, color = Dijo.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 60.sp, lineHeight = 62.sp)
            Spacer(Modifier.height(14.dp))
            Text(game.blurb, color = Dijo.InkSoft, fontFamily = Dijo.Body, fontSize = 20.sp, lineHeight = 30.sp)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill(game.players.label)
                game.players.bestWith?.let { Pill("Best with ${it.first}–${it.last}") }
            }
            Spacer(Modifier.height(34.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ActionButton("Host game", primary = true, modifier = Modifier.focusRequester(hostButton), onClick = onHost)
                ActionButton("Back", primary = false, onClick = onBack)
            }
            Spacer(Modifier.height(16.dp))
            Text("Opens the game on the TV; everyone joins from their phone.", color = Dijo.Mute, fontFamily = Dijo.Body, fontSize = 14.sp)
        }
    }
}

@Composable
private fun ActionButton(label: String, primary: Boolean, modifier: Modifier = Modifier, small: Boolean = false, onClick: () -> Unit) = Surface(
    onClick = onClick,
    modifier = modifier,
    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
    colors = if (primary) ClickableSurfaceDefaults.colors(
        containerColor = Dijo.Iris.copy(alpha = 0.85f), contentColor = Dijo.IrisInk,
        focusedContainerColor = Dijo.Iris, focusedContentColor = Dijo.IrisInk,
    ) else ClickableSurfaceDefaults.colors(
        containerColor = Dijo.Surface, contentColor = Dijo.InkSoft,
        focusedContainerColor = Dijo.Ink, focusedContentColor = Dijo.Bg,
    ),
    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
    glow = ClickableSurfaceDefaults.glow(focusedGlow = if (primary) Glow(Dijo.Iris.copy(alpha = 0.6f), 16.dp) else Glow.None),
) {
    Text(
        label, fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = if (small) 15.sp else 18.sp, maxLines = 1, softWrap = false,
        modifier = if (small) Modifier.padding(horizontal = 18.dp, vertical = 7.dp) else Modifier.padding(horizontal = 30.dp, vertical = 13.dp),
    )
}
