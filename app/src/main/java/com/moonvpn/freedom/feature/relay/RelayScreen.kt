package com.moonvpn.freedom.feature.relay

import com.moonvpn.freedom.data.repository.ServerRepository
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.navigation.Routes

@Composable
fun RelayScreen(
    navController: NavController
) {
    var relayIp by remember { mutableStateOf("") }
    var relayUsername by remember { mutableStateOf("") }
    var relayPassword by remember { mutableStateOf("") }
    var relayPort by remember { mutableStateOf("22") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {

        Text(
            text = "Relay Server"
        )

        Text(
            text = "اطلاعات سرور ریلی را وارد کنید.",
            modifier = Modifier.padding(top = 8.dp)
        )

        OutlinedTextField(
            value = relayIp,
            onValueChange = { relayIp = it },
            label = { Text("Relay IP") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp)
        )

        OutlinedTextField(
            value = relayUsername,
            onValueChange = { relayUsername = it },
            label = { Text("Relay SSH Username") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
        )

        OutlinedTextField(
            value = relayPassword,
            onValueChange = { relayPassword = it },
            label = { Text("Relay SSH Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
        )

        OutlinedTextField(
            value = relayPort,
            onValueChange = { relayPort = it },
            label = { Text("SSH Port") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
        )

        Button(
            onClick = {
                val port = relayPort.toIntOrNull() ?: 22

ServerRepository.updateRelay(
    relayIp = relayIp.trim(),
    relayUsername = relayUsername.trim(),
    relayPassword = relayPassword,
    relayPort = port
)

navController.navigate(Routes.ConnectionCheck)
            },
            enabled = relayIp.isNotBlank() &&
                    relayUsername.isNotBlank() &&
                    relayPassword.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp)
        ) {
            Text("Continue")
        }
    }
}