package com.moonvpn.freedom.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.moonvpn.freedom.localization.localText

@Composable
internal fun SetupField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    example: String,
    password: Boolean = false,
    numeric: Boolean = false,
    email: Boolean = false
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(example) },
        singleLine = true,
        visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (password) {
            {
                TextButton(onClick = { visible = !visible }) {
                    Text(if (visible) localText("مخفی", "Hide") else localText("نمایش", "Show"))
                }
            }
        } else null,
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                password && !visible -> KeyboardType.Password
                numeric -> KeyboardType.Number
                email -> KeyboardType.Email
                else -> KeyboardType.Text
            }
        ),
        modifier = Modifier.fillMaxWidth()
    )
}
