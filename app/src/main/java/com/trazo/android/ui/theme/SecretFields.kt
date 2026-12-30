package com.trazo.android.ui.theme

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.trazo.android.R

/** The keyboard must know it is a password: otherwise it suggests it, and may learn it. */
val PasswordKeyboard = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)

/** One-time codes of digits only. */
val DigitCodeKeyboard = KeyboardOptions(keyboardType = KeyboardType.Number, autoCorrectEnabled = false)

/** Recovery codes have letters; no autocorrect, no learning. */
val RecoveryCodeKeyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false)

@Composable
fun TrazoPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isNewPassword: Boolean = false
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    TrazoField(
        value, onValueChange,
        modifier.semantics { contentType = if (isNewPassword) ContentType.NewPassword else ContentType.Password },
        { Text(label) }, PasswordKeyboard,
        if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    painterResource(if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                    contentDescription = stringResource(if (visible) R.string.password_hide else R.string.password_show)
                )
            }
        }
    )
}
