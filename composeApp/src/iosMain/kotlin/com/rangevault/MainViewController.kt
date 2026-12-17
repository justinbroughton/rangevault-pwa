package com.rangevault

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/**
 * Entry point invoked by SwiftUI (`ComposeRootView`) in `iosApp/RangeVault`.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun MainViewController(): UIViewController = ComposeUIViewController(
    configure = {
        // Keep Compose headers pinned below the iOS status bar / Dynamic Island when the
        // soft keyboard opens; safeDrawingPadding() already handles IME + safe area insets.
        onFocusBehavior = OnFocusBehavior.DoNothing
    }
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .safeDrawingPadding()
    ) {
        RangeVaultApp()
    }
}
