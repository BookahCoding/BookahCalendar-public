package dev.bookah.calendar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.widthIn
import dev.bookah.calendar.platform.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.bookah.calendar.R
import dev.bookah.calendar.UiText

/**
 * Sign-in on Nextcloud's own page in the browser; or, for a server where that does not work, with a user name and an app password typed here.
 * The password field is always hidden and is never saved with the screen state (a plain remember, not rememberSaveable), so it cannot end up in
 * a saved-state bundle.
 */
@Composable
fun SignInScreen(
    busy: Boolean, waiting: Boolean, error: UiText?, onBrowser: (server: String) -> Unit, onCancel: () -> Unit,
    onSignIn: (server: String, user: String, password: String) -> Unit,
) {
    var server by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var typed by rememberSaveable { mutableStateOf(false) }
    var password by androidx.compose.runtime.remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.sign_in_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(if (typed) R.string.sign_in_hint else R.string.sign_in_browser_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                server, { server = it }, Modifier.fillMaxWidth(), singleLine = true, enabled = !busy,
                label = { Text(stringResource(R.string.field_server)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            if (typed) {
                OutlinedTextField(
                    user, { user = it }, Modifier.fillMaxWidth(), singleLine = true, enabled = !busy,
                    label = { Text(stringResource(R.string.field_user)) },
                )
                OutlinedTextField(
                    password, { password = it }, Modifier.fillMaxWidth(), singleLine = true, enabled = !busy,
                    label = { Text(stringResource(R.string.field_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }
            if (error != null) Text(error.resolve(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            if (waiting) Text(stringResource(R.string.sign_in_waiting), style = MaterialTheme.typography.bodyMedium)
            if (waiting) OutlinedButton(onCancel, Modifier.fillMaxWidth()) { Text(stringResource(R.string.event_cancel)) }
            else Button({ if (typed) onSignIn(server, user, password) else onBrowser(server) }, Modifier.fillMaxWidth(), enabled = !busy) {
                Text(stringResource(if (busy) R.string.status_syncing else if (typed) R.string.action_sign_in else R.string.sign_in_browser))
            }
            if (!busy) TextButton({ typed = !typed }, Modifier.fillMaxWidth()) { Text(stringResource(if (typed) R.string.sign_in_use_browser else R.string.sign_in_use_password)) }
        }
    }
}
