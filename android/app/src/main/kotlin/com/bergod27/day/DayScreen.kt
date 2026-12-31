package com.bergod27.day

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.bergod27.day.core.Dashboard
import com.bergod27.day.core.DashboardState
import com.bergod27.day.core.SyncStatus
import com.bergod27.day.core.Tutor
import com.bergod27.day.core.UniConnections
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The whole app: sign-in, or the page between the top bar and the tab bar, with the chat over it. */
@Composable
fun DayScreen(dashboard: Dashboard, tutor: Tutor, clock: () -> Instant = Instant::now) {
    val state by dashboard.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(dashboard) {
        dashboard.start()
        onStopOrDispose { dashboard.stop() }
    }
    if (!state.opened) return
    if (!state.signedIn) return SignInScreen(dashboard, state.username)

    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    BackHandler(tab != Tab.TODAY) { tab = Tab.TODAY }
    val kept = rememberSaveableStateHolder()   // where each page was scrolled to, and what was open on it
    val now = rememberNow(clock)
    val page = rememberGraphicsLayer()
    val toasts = remember { Toasts() }
    val training = remember(dashboard) { Training(state.workout) { dashboard.keepWorkout(it) } }
    val barsBelow = if (training.rest == null) TAB_BAR_ROOM else TAB_BAR_ROOM + REST_BAR_ROOM
    val canAsk = state.loaded && (training.rest == null || tab != Tab.WORKOUTS)   // up there it would cover the sets to tick
    var connecting by remember { mutableStateOf(false) }
    var backingUp by rememberSaveable { mutableStateOf(false) }   // still open when Android made room for the file picker
    var asking by rememberSaveable { mutableStateOf(false) }
    val chat = remember { MutableTransitionState(asking) }.also { it.targetState = asking }
    val covered = chat.isIdle && chat.currentState
    val typed = rememberTextFieldState()   // in the chat's box
    CompositionLocalProvider(LocalToasts provides toasts, LocalRoomBelow provides if (canAsk) barsBelow + ASK_ROOM else barsBelow) {
        Box((if (asking) Modifier.clearAndSetSemantics {} else Modifier).fillMaxSize().drawWithContent { if (!covered) drawContent() }) {
            Box(Modifier.fillMaxSize().recordedIn(page), Alignment.Center) {
                if (!state.loaded) FirstLoad(state.sync) else kept.SaveableStateProvider(tab) {
                    when (tab) {
                        Tab.TODAY -> TodayPage(state, now, dashboard::edit, openMeals = { tab = Tab.MEALS })
                        Tab.UNI -> UniPage(state, now, onConnect = { connecting = true })
                        Tab.WORKOUTS -> WorkoutsPage(state, now, clock, training, dashboard::edit)
                        Tab.MEALS -> MealsPage(state, now, dashboard::edit)
                        Tab.NEWS -> NewsPage(dashboard.news, now, clock)
                    }
                }
            }
            TopBar(dashboard, state, { connecting = true }, { backingUp = true }, Modifier.frosted(page))
            Column(Modifier.align(Alignment.BottomCenter), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                RestBar(training, clock, page)
                FontScaleAtMost(1f) { TabBar(tab, { tab = it }, page) }
            }
            val aboveBars = freeArea.add(WindowInsets(bottom = barsBelow))
            if (canAsk) FontScaleAtMost(1.3f) { AskButton(tutor, page, { asking = true }, Modifier.align(Alignment.BottomEnd).windowInsetsPadding(aboveBars).padding(horizontal = 16.dp, vertical = 12.dp)) }
            // Clear of the bars, or of the keyboard when that is higher.
            ToastBar(toasts, page, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(aboveBars.union(WindowInsets.ime)).padding(12.dp))
        }
    }
    AnimatedVisibility(chat, enter = fadeIn(tween(240, easing = EASE_OUT)) + slideInVertically(tween(240, easing = EASE_OUT)) { it / 100 }, exit = fadeOut(tween(120))) {
        TutorScreen(tutor, state.chat, typed, { asking = false }) { page ->
            asking = false
            tab = when (page) { "uni" -> Tab.UNI; "workouts" -> Tab.WORKOUTS; "meals" -> Tab.MEALS; else -> Tab.TODAY }
        }
    }
    state.notice?.let {
        LaunchedEffect(it) {
            toasts.show(it)
            dashboard.noticeShown()
        }
    }
    if (connecting) ConnectionsDialog(remember(dashboard) { UniConnections(dashboard) }) { connecting = false }
    if (backingUp && state.loaded) BackupDialog(state.planner, now.toLocalDate(), dashboard::edit) { backingUp = false }
}

@Composable
private fun FirstLoad(sync: SyncStatus) {
    Column(Modifier.padding(32.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Text(if (sync == SyncStatus.OFFLINE) "The server could not be reached. Trying again…" else "Loading your day…")
        if (sync != SyncStatus.OFFLINE) SlowServerNote()
    }
}

/** The time to the minute, right again as soon as the app comes back to the front. */
@Composable
private fun rememberNow(clock: () -> Instant): LocalDateTime {
    fun local() = LocalDateTime.ofInstant(clock(), ZoneId.systemDefault())
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(local(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = local()
                delay((60 - value.second) * 1000L)
            }
        }
    }
    return now
}

@Composable
private fun TopBar(dashboard: Dashboard, state: DashboardState, onConnect: () -> Unit, onBackup: () -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth()
            .drawBehind { drawLine(Tokens.glassBorder, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
            .windowInsetsPadding(freeArea.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Brand(Modifier.weight(1f))
        SyncDot(state.sync, Modifier.semantics { contentDescription = state.sync.label; liveRegion = LiveRegionMode.Polite })
        AccountMenu(dashboard, state, onConnect, onBackup)
    }
}

/** The dot alone means "saved"; anything else says so in a word. The account menu has the full text. */
@Composable
private fun SyncDot(sync: SyncStatus, modifier: Modifier = Modifier) {
    val (color, text) = when (sync) {
        SyncStatus.SAVED -> Tokens.success to null
        SyncStatus.SAVING -> Tokens.text3 to "Saving…"
        SyncStatus.OFFLINE -> Tokens.warning to "Offline"
        SyncStatus.ERROR -> Tokens.danger to "Not saved yet"
    }
    Row(modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Dot(color)
        if (text != null) Text(text, color = Tokens.text3, style = Type.s12)
    }
}

@Composable
private fun AccountMenu(dashboard: Dashboard, state: DashboardState, onConnect: () -> Unit, onBackup: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<SignOutQuestion?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val links = LocalUriHandler.current

    fun signOut(everywhere: Boolean, discard: Boolean = false) {
        problem = null
        scope.launch {
            when (dashboard.signOut(everywhere, discard)) {
                Dashboard.SignOut.DONE -> asking = null
                Dashboard.SignOut.UNSENT -> asking = if (everywhere) SignOutQuestion.UNSENT_EVERYWHERE else SignOutQuestion.UNSENT
                Dashboard.SignOut.FAILED -> problem = "The server could not be reached, so your other devices are still signed in. Try again when you are online."
            }
        }
    }

    Box {
        IconButton(Icon.USER, "Account", { open = true }, color = Tokens.text2)
        Menu(open, { open = false }) {
            Column(Modifier.padding(horizontal = 4.dp).widthIn(min = 232.dp)) {
                Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                    val name = SpanStyle(color = Tokens.text1, fontWeight = FontWeight.Medium)
                    Text(buildAnnotatedString { append("Signed in as "); withStyle(name) { append(state.username.orEmpty()) } }, color = Tokens.text3, style = Type.s12)
                    Text(state.sync.label, color = Tokens.text3, style = Type.s12)
                }
                HorizontalDivider(Modifier.padding(bottom = 4.dp), color = Tokens.border)
                MenuItem(Icon.UNI, "Uni connections") { open = false; onConnect() }
                if (state.loaded) MenuItem(Icon.BACKUP, "Data and backup") { open = false; onBackup() }
                MenuItem(Icon.WEBSITE, "Open the website") { open = false; links.open(BuildConfig.SERVER) }
                MenuItem(Icon.SIGN_OUT, "Sign out") { open = false; signOut(everywhere = false) }
                MenuItem(Icon.DEVICES, "Sign out on all devices", Tokens.danger) { open = false; asking = SignOutQuestion.EVERYWHERE }
                HorizontalDivider(Modifier.padding(top = 4.dp), color = Tokens.border)
                Text("App version ${BuildConfig.VERSION_NAME}", Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp), color = Tokens.text2, style = Type.s12)
            }
        }
    }
    asking?.let { question ->
        ConfirmDialog(
            problem ?: question.text, question.button,
            onConfirm = { signOut(question != SignOutQuestion.UNSENT, discard = question != SignOutQuestion.EVERYWHERE) },
            onCancel = { asking = null; problem = null },
        )
    }
}

private enum class SignOutQuestion(val text: String, val button: String) {
    EVERYWHERE("Sign out on every phone and computer, this one included?", "Sign out everywhere"),
    UNSENT(UNSENT_TEXT, "Sign out and lose them"),
    UNSENT_EVERYWHERE(UNSENT_TEXT, "Sign out and lose them"),
}

private const val UNSENT_TEXT = "Some changes on this phone are not saved to your account yet. Signing out now loses them."

private enum class Tab(val label: String, val icon: Icon) {
    TODAY("Today", Icon.TODAY), UNI("Uni", Icon.UNI), WORKOUTS("Workouts", Icon.WORKOUTS), MEALS("Refeições", Icon.MEALS), NEWS("News", Icon.NEWS)
}

/** The screen without the phone's own bars and without the camera's hole, which is at the side when the phone is turned. */
val freeArea: WindowInsets @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/** Room the page keeps free at its end, so its last card can scroll clear of the bars. */
val LocalRoomBelow = compositionLocalOf { TAB_BAR_ROOM }
private val TAB_BAR_ROOM = 72.dp
private val ASK_ROOM = 56.dp

@Composable
private fun TabBar(chosen: Tab, onChoose: (Tab) -> Unit, page: GraphicsLayer) {
    val shape = RoundedCornerShape(30.dp)
    Row(
        // 12dp from the edges, or as much as the phone's own navigation needs.
        Modifier.windowInsetsPadding(freeArea.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom).union(WindowInsets(12.dp, 12.dp, 12.dp, 12.dp))).widthIn(max = 560.dp).fillMaxWidth().height(60.dp)
            .frosted(page, shape).border(1.dp, Tokens.glassBorder, shape).padding(4.dp),
        Arrangement.spacedBy(2.dp),
    ) {
        for (tab in Tab.entries) {
            val here = tab == chosen
            val color = if (here) Tokens.text1 else Tokens.text2
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(26.dp)).background(if (here) Tokens.fill3 else Color.Transparent)
                    .selectable(here, role = Role.Tab) { onChoose(tab) },
                Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Icon(tab.icon, size = 20.dp, color = color)
                Text(tab.label, color = color, style = Type.s12.medium(), maxLines = 1, softWrap = false)
            }
        }
    }
}
