package com.moonvpn.freedom.feature.support

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.auth.AuthSessionRepository
import com.moonvpn.freedom.data.model.Constants
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch

@Composable
fun SupportChatScreen(navController: NavController) {
    val session = AuthSessionRepository.current()
    val owner = session?.role == "admin"
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var threads by remember { mutableStateOf<List<SupportThread>>(emptyList()) }
    var selectedUserId by remember { mutableStateOf<String?>(null) }
    var messages by remember { mutableStateOf<List<SupportMessage>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var authenticationRequired by remember { mutableStateOf(false) }

    suspend fun refresh() {
        val messageResult = SupportChatService.messages(if (owner) selectedUserId else null)
        when (messageResult) {
            is SupportResult.Ok -> { messages = messageResult.value; error = null }
            is SupportResult.Error -> error = messageResult.message
            SupportResult.AuthenticationRequired -> authenticationRequired = true
        }
        if (owner) when (val result = SupportChatService.threads()) {
            is SupportResult.Ok -> threads = result.value
            is SupportResult.Error -> error = result.message
            SupportResult.AuthenticationRequired -> authenticationRequired = true
        }
    }

    suspend fun refreshThreads() {
        refreshing = true
        try {
            when (val result = SupportChatService.threads()) {
                is SupportResult.Ok -> { threads = result.value; error = null }
                is SupportResult.Error -> error = result.message
                SupportResult.AuthenticationRequired -> authenticationRequired = true
            }
        } finally {
            refreshing = false
        }
    }

    LaunchedEffect(session?.userId, selectedUserId) {
        if (session != null && (!owner || selectedUserId != null)) refresh()
        else if (owner) refreshThreads()
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()
        .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        WizardBackButton(navController::popBackStack)
        Text(localText("گفت‌وگو با پشتیبانی", "Support conversation"),
            style = MaterialTheme.typography.headlineSmall)
        if (session == null) {
            Text(localText("برای گفت‌وگوی خصوصی وارد حساب شوید.", "Sign in for a private conversation."))
            Button(onClick = { navController.navigate(Routes.AccountLogin) }) {
                Text(localText("ورود به حساب", "Sign in"))
            }
        } else {
            if (owner) {
                Text(localText("صندوق پیام کاربران", "User inbox"), style = MaterialTheme.typography.titleMedium)
                if (refreshing) {
                    CircularProgressIndicator()
                } else if (threads.isEmpty()) {
                    Text(localText(
                        "هنوز هیچ کاربری پیامی ارسال نکرده است.",
                        "No user has sent a message yet."
                    ))
                    OutlinedButton(
                        onClick = { scope.launch { refreshThreads() } },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(localText("تازه‌سازی صندوق پیام", "Refresh inbox"))
                    }
                }
                threads.forEach { thread ->
                    OutlinedButton(
                        onClick = { selectedUserId = thread.userId; messages = emptyList() },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("${thread.username} (${thread.email})\n${thread.lastText.take(80)}") }
                }
            }
            if (!owner || selectedUserId != null) {
                Text(localText("رمز عبور، توکن یا کد تأیید را در پیام نفرستید.",
                    "Do not send passwords, tokens or verification codes in messages."))
                messages.forEach { message ->
                    Text(
                        text = "${if (message.sender == "owner") localText("پشتیبانی", "Support") else localText("کاربر", "User")}: ${message.text}",
                        color = if (message.sender == "owner") MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface
                    )
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(1000); error = null },
                    label = { Text(localText("پیام شما", "Your message")) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5
                )
                Button(
                    onClick = {
                        busy = true
                        scope.launch {
                            when (val result = SupportChatService.send(draft, if (owner) selectedUserId else null)) {
                                is SupportResult.Ok -> { draft = ""; refresh() }
                                is SupportResult.Error -> error = result.message
                                SupportResult.AuthenticationRequired -> authenticationRequired = true
                            }
                            busy = false
                        }
                    },
                    enabled = !busy && draft.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(localText("ارسال پیام", "Send message")) }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (authenticationRequired) {
                Text(
                    localText(
                        "نشست حساب منقضی شده است. دوباره وارد حساب شوید؛ پیام شما پاک نشده است.",
                        "Your account session expired. Sign in again; your draft has been kept."
                    ),
                    color = MaterialTheme.colorScheme.error
                )
                Button(
                    onClick = { navController.navigate(Routes.AccountLogin) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(localText("ورود دوباره", "Sign in again")) }
            }
        }
        if (session == null || error != null || authenticationRequired) {
            OutlinedButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO,
                    Uri.parse("mailto:${Constants.SUPPORT_EMAIL}"))) }
            }, modifier = Modifier.fillMaxWidth()) {
                Text(localText("اگر به حساب دسترسی ندارید، ایمیل بزنید", "Email if you cannot access your account"))
            }
        }
    }
}
