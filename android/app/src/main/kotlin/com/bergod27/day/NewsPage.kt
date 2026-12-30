package com.bergod27.day

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.bergod27.day.core.News
import com.bergod27.day.core.NewsDesk
import com.bergod27.day.core.Source
import com.bergod27.day.core.Topic
import com.bergod27.day.core.ago
import com.bergod27.day.core.plural
import com.bergod27.day.core.tab
import com.bergod27.day.core.tabs
import java.time.Instant
import java.time.LocalDateTime
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where the topic bar has its place in the list, and the globe. */
private const val BAR = 1
private const val GLOBE = 3
private val BAR_HEIGHT = 52.dp

/** The headlines that the server collects, put together by story and by topic. */
@Composable
fun NewsPage(desk: NewsDesk, now: LocalDateTime, clock: () -> Instant) {
    val state by desk.state.collectAsStateWithLifecycle()
    val news = state.news
    val at = remember(now, state) { clock() }
    val kept = LocalContext.current.getSharedPreferences("news", Context.MODE_PRIVATE)
    var topic by remember { mutableStateOf(kept.getString("topic", null)) }
    val tab = news?.tab(topic) ?: Topic.TOP
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val typed = rememberTextFieldState()
    val query = typed.text.toString().trim().lowercase()
    var all by rememberSaveable { mutableStateOf(false) }   // also the stories after "Show more"
    var covered by rememberSaveable { mutableStateOf(emptySet<String>()) }   // stories with their full coverage
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()

    KeepUp(desk)
    val pictures = LocalPictures.current
    LaunchedEffect(news) { pictures.retry() }

    fun endSearch() { searching = false; typed.clearText() }
    fun go(to: Topic) {
        topic = to.id
        kept.edit { putString("topic", to.id) }
        source = null
        all = false
        endSearch()
        if (list.firstVisibleItemIndex > BAR) scope.launch { list.scrollToItem(BAR) }   // from its top
    }
    BackHandler(searching) { endSearch() }
    val globe = if (news != null && tab === Topic.GLOBE) rememberGlobe(news, at) else null

    val behind = rememberGraphicsLayer()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sticks = maxHeight >= 480.dp   // a turned phone has no room for one more bar that stays
        val under = with(LocalDensity.current) { if (sticks) BAR_HEIGHT.roundToPx() else 0 }
        LazyPage(Modifier.recordedIn(behind), list, gap = 0.dp) { width ->
            item { PageTitle("News", "Top stories from Portugal and the world, by topic.") }
            item { Spacer(Modifier.padding(top = 16.dp).height(BAR_HEIGHT)) }
            item { if (news == null) Spacer(Modifier.height(12.dp)) else StatusLine(news, state.offline, at, source) { source = it } }
            val covers = Coverage(covered) { id -> covered = if (id in covered) covered - id else covered + id }
            when {
                news == null -> item {
                    if (state.loading) StoriesToCome()
                    else Note(Icon.WARNING, "Headlines could not load", "The server did not answer. Try again in a moment.", Modifier.glass(), "Try again", Tokens.danger) { desk.load() }
                }
                query.isNotEmpty() || source != null -> results(news, query, source, at, width) { source = null; endSearch() }
                globe != null -> globePage(globe, at, width) { story ->
                    globe.pick(story)
                    // Back to it, where the page has moved on.
                    if (list.layoutInfo.visibleItemsInfo.none { it.index == GLOBE && it.offset >= under }) scope.launch { list.animateScrollToItem(GLOBE, -under) }
                }
                tab === Topic.TOP -> frontPage(news, now, at, width, covers, all, { all = true }, { go(it) })
                else -> topicPage(news, tab, at, width, covers, all, { all = true }, { go(it) })
            }
        }
        TopicBar(
            news.tabs, tab, { go(it) }, searching, typed, { searching = true }, { endSearch() }, state.loading, { desk.load(now = true) },
            Modifier.windowInsetsPadding(freeArea.only(WindowInsetsSides.Horizontal)).padding(horizontal = 16.dp).overItsPlace(list, sticks).frosted(behind, Tokens.pill),
        )
    }
}

/** Asks for the news now and then while the page is on screen. */
@Composable
private fun KeepUp(desk: NewsDesk) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(desk, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                desk.load().join()
                delay(desk.state.value.run { if (offline) 1 else news?.every ?: 15 }.minutes)
            }
        }
    }
}

// ---------------------------------------------------------------- the topic bar

/** Where the list keeps room for the bar; or, when that is scrolled away, under the top bar if this one [sticks]. */
@Composable
private fun Modifier.overItsPlace(list: LazyListState, sticks: Boolean): Modifier {
    val top = freeArea.getTop(LocalDensity.current)
    return offset {
        val high = BAR_HEIGHT.roundToPx()
        val stuck = top + 64.dp.roundToPx()
        val place = list.layoutInfo.run { visibleItemsInfo.find { it.index == BAR }?.let { beforeContentPadding + it.offset + it.size - high } }
        val away = if (sticks && list.firstVisibleItemIndex > BAR) stuck else -2 * high
        IntOffset(0, if (place == null) away else if (sticks) maxOf(place, stuck) else place)
    }
}

@Composable
private fun TopicBar(
    tabs: List<Topic>, chosen: Topic, onChoose: (Topic) -> Unit, searching: Boolean, typed: TextFieldState, onSearch: () -> Unit, onEndSearch: () -> Unit,
    loading: Boolean, onRefresh: () -> Unit, modifier: Modifier,
) {
    var opened by remember { mutableStateOf(false) }   // just now, by a tap: only then does the keyboard come up
    Row(modifier.fillMaxWidth().height(BAR_HEIGHT).border(1.dp, Tokens.glassBorder, Tokens.pill).padding(4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        if (searching) {
            SearchField(typed, focused = opened, Modifier.weight(1f))
            IconButton(Icon.CLEAR, "Close search", onEndSearch, color = Tokens.text2)
        } else {
            TabStrip(tabs, chosen, { it.label }, onChoose, Modifier.weight(1f).fadedEnd().clip(Tokens.pill), room = 16.dp, before = 0.dp, after = 24.dp)
            IconButton(Icon.SEARCH, "Search headlines", { opened = true; onSearch() }, color = Tokens.text2)
        }
        IconButton(Icon.REFRESH, "Refresh now", onRefresh, color = Tokens.text2, enabled = !loading)
    }
}

/** Shows that there is more to the right. */
private fun Modifier.fadedEnd(): Modifier = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
    drawContent()
    drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - 24.dp.toPx(), endX = size.width), blendMode = BlendMode.DstIn)
}

@Composable
private fun SearchField(typed: TextFieldState, focused: Boolean, modifier: Modifier) {
    val touches = remember { MutableInteractionSource() }
    val active by touches.collectIsFocusedAsState()
    val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }
    if (focused) LaunchedEffect(Unit) { field.requestFocus() }
    Row(
        modifier.height(TOUCH).clip(Tokens.pill).background(Tokens.inputBg).border(1.dp, if (active) Tokens.bright else Tokens.borderInput, Tokens.pill).padding(horizontal = 12.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Icon(Icon.SEARCH, color = Tokens.text3)
        BareInput(
            typed, "Search headlines", Modifier.weight(1f).focusRequester(field), "Search headlines", keyboard = KeyboardOptions(imeAction = ImeAction.Search),
            onAction = { focus.clearFocus() }, touches = touches, inner = Modifier.fillMaxHeight(),
        )
    }
}

// ---------------------------------------------------------------- where the news come from

/** How fresh the news are and, when opened, all the sources. Choosing one shows only what it wrote. */
@Composable
private fun StatusLine(news: News, offline: Boolean, now: Instant, chosen: String?, onChoose: (String?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val failed = news.sources.count { it.problem != null }
    FlowRow(Modifier.fillMaxWidth().padding(4.dp), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        val style = Type.s12.tabular()
        val warning = SpanStyle(color = Tokens.warningOnPage)
        Text(buildAnnotatedString {
            append("Updated ${ago(news.updated, now)}")
            if (offline) { append(" · "); withStyle(warning) { append("offline snapshot") } }
        }, color = Tokens.textOnPage, style = style)
        if (news.sources.isNotEmpty()) Row(
            Modifier.clip(Tokens.radiusXs).clickable(onClickLabel = if (open) "close" else "open", role = Role.Button) { open = !open }.heightIn(min = TOUCH),
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) {
            Text(buildAnnotatedString {
                append(plural(news.sources.size, "source"))
                if (failed > 0) { append(" "); withStyle(warning) { append("· $failed failed") } }
            }, color = Tokens.textOnPage, style = style.medium())
            Icon(if (open) Icon.UP else Icon.DOWN, size = 14.dp, color = Tokens.textOnPage)
        }
        if (open) FlowRow(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
            for (source in news.sources) SourcePill(source, source.name == chosen) { onChoose(if (it) source.name else null) }
        }
    }
}

@Composable
private fun SourcePill(source: Source, chosen: Boolean, onChoose: (Boolean) -> Unit) {
    Row(
        Modifier.glass(Tokens.pill, if (chosen) Tokens.surface3 else Tokens.glass, if (chosen) Tokens.borderInput else Tokens.glassBorder).clip(Tokens.pill)
            .toggleable(chosen, role = Role.Button, onValueChange = onChoose).semantics { source.problem?.let { stateDescription = it } }
            .heightIn(min = 36.dp).padding(horizontal = 12.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) {
        if (source.problem != null) Icon(Icon.WARNING, size = 12.dp, color = Tokens.warning)
        Text(source.name, color = if (source.problem != null) Tokens.warning else if (chosen) Tokens.text1 else Tokens.text2, style = Type.s12.medium())
    }
}
