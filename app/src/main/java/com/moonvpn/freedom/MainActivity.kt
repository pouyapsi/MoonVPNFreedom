package com.moonvpn.freedom

import android.os.Bundle
import android.content.Context
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.moonvpn.freedom.navigation.Navigation
import com.moonvpn.freedom.ui.theme.MoonVPNFreedomTheme

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(
            com.moonvpn.freedom.localization.LanguageManager.wrap(newBase)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Provisioning and Relay operations use long-lived SSH sessions. Keep
        // the display awake while this activity is visible so Android does not
        // suspend the workflow in the middle of a server transaction.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        enableEdgeToEdge()

        setContent {
            MoonVPNFreedomTheme {
                Navigation()
            }
        }
    }
}
