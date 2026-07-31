package com.moonvpn.freedom

import android.os.Bundle
import android.content.Context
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

        enableEdgeToEdge()

        setContent {
            MoonVPNFreedomTheme {
                Navigation()
            }
        }
    }
}
