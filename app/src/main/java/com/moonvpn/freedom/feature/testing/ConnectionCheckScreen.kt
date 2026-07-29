package com.moonvpn.freedom.feature.testing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.model.ServerInfo
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.data.ssh.SshClient
import com.moonvpn.freedom.data.ssh.SshConnectionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ConnectionCheckScreen(
    navController: NavController
) {
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }

    
    val sshClient = remember {
        SshClient()
    }

    LaunchedEffect(checking) {
        if (!checking) return@LaunchedEffect

        val server = ServerRepository.getServer()

        if (server == null) {
            result = "اطلاعات سرور پیدا نشد."
            checking = false
            return@LaunchedEffect
        }

        val connectionResult = withContext(Dispatchers.IO) {
            sshClient.testConnection(server)
        }

        result = when (connectionResult) {
            is SshConnectionResult.Success ->
                "اتصال SSH با موفقیت برقرار شد."

            is SshConnectionResult.Failed ->
                "اتصال برقرار نشد:\n${connectionResult.message}"
        }

        checking = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {

        Text(
            text = "بررسی اتصال سرور",
            style = MaterialTheme.typography.headlineSmall
        )

        Text(
            text = "برنامه ابتدا دسترسی SSH سرور را بررسی می‌کند.",
            modifier = Modifier.padding(top = 8.dp)
        )

        if (checking) {

            CircularProgressIndicator(
                modifier = Modifier.padding(top = 24.dp)
            )

            Text(
                text = "در حال بررسی...",
                modifier = Modifier.padding(top = 16.dp)
            )

        } else {

            Button(
                onClick = {
                    result = null
                    checking = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp)
            ) {
                Text("بررسی اتصال")
            }
        }

        result?.let {
            Text(
                text = it,
                modifier = Modifier.padding(top = 24.dp)
            )
        }
    }
}