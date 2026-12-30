package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/** The whole app: sign-in, or the page between the top bar and the tab bar. */
@Composable
fun DayScreen(dashboard: Dashboard, clock: () -> LocalDateTime = LocalDateTime::now) {
    val state by dashboard.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(dashboard) {
        dashboard.start()
        onStopOrDispose { dashboard.stop() }
    }
    if (!state.opened) return
    if (!state.signedIn) return SignInScreen(dashboard, state.username)

    val openWebsite = rememberWebsite()
    val page = rememberGraphicsLayer()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().recordedIn(page), Alignment.Center) {
            if (state.loaded) TodayPage(state, rememberNow(clock), dashboard::edit, openWebsite) else FirstLoad(state.sync)
        }
        TopBar(dashboard, state, openWebsite, Modifier.frosted(page))
        Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            state.notice?.let { Notice(it, dashboard::noticeShown) }
            FontScaleAtMost(1f) { TabBar(openWebsite, page) }
        }
    }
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
private fun rememberNow(clock: () -> LocalDateTime): LocalDateTime {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(clock(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = clock()
                delay((60 - value.second) * 1000L)
            }
        }
    }
    return now
}

/** Opens a page of the website: "uni", "meals" and so on. */
@Composable
private fun rememberWebsite(): (String) -> Unit {
    val links = LocalUriHandler.current
    return remember(links) {
        { page -> try { links.openUri("${BuildConfig.SERVER}/#$page") } catch (_: IllegalArgumentException) { /* a phone without a browser */ } }
    }
}

@Composable
private fun TopBar(dashboard: Dashboard, state: DashboardState, openWebsite: (String) -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth()
            .drawBehind { drawLine(Tokens.glassBorder, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
            .windowInsetsPadding(freeArea.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Brand(Modifier.weight(1f))
        SyncDot(state.sync, Modifier.semantics { contentDescription = state.sync.label; liveRegion = LiveRegionMode.Polite })
        AccountMenu(dashboard, state, openWebsite)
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
private fun AccountMenu(dashboard: Dashboard, state: DashboardState, openWebsite: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<SignOutQuestion?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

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
                MenuItem(Icon.WEBSITE, "Open the website") { open = false; openWebsite("today") }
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

@Composable
private fun MenuItem(icon: Icon, text: String, color: Color = Tokens.text1, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(Tokens.radiusSm).clickable(role = Role.Button, onClick = onClick).heightIn(min = TOUCH).padding(horizontal = 8.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Icon(icon, color = if (color == Tokens.text1) Tokens.text3 else color)
        Text(text, color = color, style = Type.s13)
    }
}

@Composable
private fun ConfirmDialog(text: String, button: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    CardDialog(onCancel) {
        Column(Modifier.padding(24.dp), Arrangement.spacedBy(20.dp)) {
            Text(text)
            SharedRow {
                PillButton("Cancel", onCancel)
                PillButton(button, onConfirm, kind = ButtonKind.DANGER_SOLID)
            }
        }
    }
}

@Composable
private fun Notice(text: String, onShown: () -> Unit) {
    LaunchedEffect(text) {
        delay(8_000)
        onShown()
    }
    Text(
        text,
        Modifier.padding(horizontal = 16.dp).background(Tokens.surface3, Tokens.radiusSm).border(1.dp, Tokens.borderStrong, Tokens.radiusSm)
            .padding(horizontal = 14.dp, vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = Type.s13,
    )
}

/** Only Today is in the app so far; the other sections open on the website. */
private enum class Section(val label: String, val icon: Icon, val page: String?) {
    TODAY("Today", Icon.TODAY, null),
    UNI("Uni", Icon.UNI, "uni"),
    WORKOUTS("Workouts", Icon.WORKOUTS, "workouts"),
    MEALS("Refeições", Icon.MEALS, "meals"),
    NEWS("News", Icon.NEWS, "news"),
}

/** The screen without the phone's own bars and without the camera's hole, which is at the side when the phone is turned. */
val freeArea: WindowInsets @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/** Room the page keeps free at its end, so its last card can scroll clear of the bar. */
val TAB_BAR_ROOM = 72.dp

@Composable
private fun TabBar(openWebsite: (String) -> Unit, page: GraphicsLayer) {
    val shape = RoundedCornerShape(30.dp)
    Row(
        // 12dp from the edges, or as much as the phone's own navigation needs.
        Modifier.windowInsetsPadding(freeArea.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom).union(WindowInsets(12.dp, 12.dp, 12.dp, 12.dp))).widthIn(max = 560.dp).fillMaxWidth().height(60.dp)
            .frosted(page, shape).border(1.dp, Tokens.glassBorder, shape).padding(4.dp),
        Arrangement.spacedBy(2.dp),
    ) {
        for (section in Section.entries) {
            val here = section.page == null
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(26.dp)).background(if (here) Tokens.fill3 else Color.Transparent)
                    .clickable(enabled = !here, role = Role.Tab) { section.page?.let(openWebsite) }
                    .semantics(mergeDescendants = true) {
                        selected = here
                        if (!here) contentDescription = "${section.label}, opens the website"
                    },
                Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                val color = if (here) Tokens.text1 else Tokens.text2
                Box {
                    Icon(section.icon, size = 20.dp, color = color)
                    if (!here) Icon(Icon.WEBSITE, Modifier.align(Alignment.TopEnd).offset(x = 11.dp, y = (-1).dp), 9.dp, Tokens.iconMuted, 1.dp)
                }
                Text(section.label, color = color, style = Type.s12.medium(), maxLines = 1, softWrap = false)
            }
        }
    }
}
