package com.moonvpn.freedom.feature.account

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.moonvpn.freedom.localization.LanguageManager
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch

@Composable
fun AccountDeletionScreen(navController: NavController) {
    val context = LocalContext.current
    val session = AuthSessionRepository.current()
    val scope = rememberCoroutineScope()
    var request by remember { mutableStateOf<AccountDeletionRequest?>(null) }
    var ownerQueue by remember { mutableStateOf<List<AccountDeletionQueueItem>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(session?.userId) {
        if (session != null && session.role != "admin") {
            when (val result = AccountDeletionRequestService.current()) {
                is AccountDeletionResult.Ok -> request = result.value
                is AccountDeletionResult.Error -> error = result.message
            }
        } else if (session?.role == "admin") {
            when (val result = AccountDeletionRequestService.ownerQueue()) {
                is AccountDeletionResult.Ok -> ownerQueue = result.value
                is AccountDeletionResult.Error -> error = result.message
            }
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
        .padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        WizardBackButton(navController::popBackStack)
        Text(localText("حذف حساب و داده‌ها", "Account and data deletion"),
            style = MaterialTheme.typography.headlineSmall)
        Text(localText(
            "ارسال درخواست، حساب را بلافاصله حذف نمی‌کند. پشتیبانی مالکیت حساب را بررسی می‌کند و دربارهٔ حذف داده‌های مرتبط و هر موردی که نگهداری آن الزام قانونی دارد پاسخ می‌دهد.",
            "Submitting a request does not delete the account immediately. Support verifies account ownership and explains the removal of associated data and any legally required retention."
        ))
        if (session == null) {
            Text(localText("برای درخواست ثبت‌شده وارد حساب شوید؛ اگر برنامه را ندارید از لینک وب استفاده کنید.",
                "Sign in to submit a tracked request, or use the web link if you no longer have the app."))
            Button(onClick = { navController.navigate(Routes.AccountLogin) }) {
                Text(localText("ورود به حساب", "Sign in"))
            }
        } else if (session.role == "admin") {
            Text(localText("درخواست‌های کاربران", "User requests"),
                style = MaterialTheme.typography.titleMedium)
            ownerQueue.forEach { item ->
                Text("${item.email} — ${item.createdAt}")
            }
        } else if (request != null) {
            Text(localText("درخواست شما ثبت شده و در انتظار بررسی است.",
                "Your request is recorded and awaiting review."))
            Text(request!!.createdAt)
        } else {
            Button(
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        when (val result = AccountDeletionRequestService.submit()) {
                            is AccountDeletionResult.Ok -> request = result.value
                            is AccountDeletionResult.Error -> error = result.message
                        }
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(localText("ثبت درخواست حذف", "Submit deletion request")) }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val webPath = if (LanguageManager.selectedLanguage(context) == "en")
            "/en/delete-account" else "/delete-account"
        OutlinedButton(onClick = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,
                Uri.parse("https://moongate.digshop.org$webPath"))) }
        }, modifier = Modifier.fillMaxWidth()) {
            Text(localText("درخواست حذف از وب", "Request deletion on the web"))
        }
        OutlinedButton(onClick = {
            runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO,
                Uri.parse("mailto:${Constants.SUPPORT_EMAIL}?subject=${Uri.encode("MoonGate account deletion request")}"))) }
        }, modifier = Modifier.fillMaxWidth()) {
            Text(localText("ایمیل پشتیبانی در صورت نبود دسترسی", "Email support if access is unavailable"))
        }
    }
}
