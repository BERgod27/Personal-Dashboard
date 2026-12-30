package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.Dashboard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SignInScreen(dashboard: Dashboard, knownUser: String?) {
    val username = rememberTextFieldState(knownUser.orEmpty())
    val password = remember { TextFieldState() }   // unlike the username, never written to the phone's saved state
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val autofill = LocalAutofillManager.current

    fun signIn() {
        if (busy) return
        if (username.text.isBlank() || password.text.isEmpty()) { error = "Type your username and password."; return }
        busy = true
        error = null
        scope.launch {
            error = dashboard.signIn(username.text.toString(), password.text.toString())
            if (error == null) autofill?.commit()   // offers to save the password
            busy = false
        }
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 24.dp).widthIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Brand()
            Column(Modifier.fillMaxWidth().glass().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Sign in", Modifier.semantics { heading() }, style = Type.h28)
                TextInput(
                    username, "Username", Modifier.semantics { contentType = ContentType.Username }, enabled = !busy,
                    keyboard = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Next),
                )
                TextInput(
                    password, "Password", Modifier.semantics { contentType = ContentType.Password }, enabled = !busy,
                    keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                    onAction = { signIn() }, secret = true,
                )
                error?.let {
                    Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icon.ALERT, Modifier.padding(top = 2.dp), color = Tokens.danger)
                        Text(it, color = Tokens.danger, style = Type.s13)
                    }
                }
                if (busy) SlowServerNote()
                PillButton(if (busy) "Signing in…" else "Sign in", { signIn() }, Modifier.fillMaxWidth(), ButtonKind.PRIMARY, enabled = !busy)
            }
            Text("The same account as on the website.", color = Tokens.textOnPage, style = Type.s12)
        }
    }
}

/** The free host sleeps when nobody uses it, so a long wait gets an explanation. */
@Composable
fun SlowServerNote() {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(4_000)
        slow = true
    }
    if (slow) Text("The server is waking up. This can take a minute.", color = Tokens.text2, style = Type.s13)
}

@Composable
fun Brand(modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).background(Tokens.fill2, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { Icon(Icon.CALENDAR) }
        Text("Bernardo's Day", style = Type.h16, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
