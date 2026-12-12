package com.rangevault.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import com.google.firebase.FirebaseApp
import com.rangevault.RangeVaultApp
import com.rangevault.platform.AndroidHostBridge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        // Initialize Firebase if google-services.json is bundled; otherwise app starts cleanly in Demo Mode
        runCatching { FirebaseApp.initializeApp(applicationContext) }
        AndroidHostBridge.registerActivity(this)

        setContent {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ComposeColor(0xFF121212))
                    .safeDrawingPadding()
            ) {
                RangeVaultApp()
            }
        }
    }

    override fun onDestroy() {
        AndroidHostBridge.unregisterActivity(this)
        super.onDestroy()
    }
}
