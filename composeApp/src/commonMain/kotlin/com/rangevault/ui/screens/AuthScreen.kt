package com.rangevault.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rangevault.i18n.AppLanguage
import com.rangevault.i18n.LanguageSelectorRow
import com.rangevault.i18n.tr
import com.rangevault.platform.PlatformBridge
import com.rangevault.state.RangeVaultUiState
import com.rangevault.ui.TestTags
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors

@Composable
fun AuthScreen(
    state: RangeVaultUiState,
    onGoogleSignIn: () -> Unit,
    onAppleSignIn: () -> Unit = {},
    onEnterDemoMode: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit = {},
    onOpenUrl: (String) -> Unit = { PlatformBridge.openExternalUrl(it) }
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = RangeIcons.Target,
                            contentDescription = "RangeVault",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                Text(
                    text = "RangeVault",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = tr(
                        "Offline-first live-fire, dry-fire, maintenance & CSV vault",
                        "Registro sin conexión de fuego real, tiro en seco, mantenimiento y CSV"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                LanguageSelectorRow(
                    selected = state.appLanguage,
                    onSelect = onSelectLanguage
                )

                if (!state.isFirebaseConfigured) {
                    Surface(
                        color = RangeColors.TacticalAmber.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = tr("Firebase config not detected", "Configuración de Firebase no detectada"),
                                style = MaterialTheme.typography.labelLarge,
                                color = RangeColors.TacticalAmber
                            )
                            Text(
                                text = tr(
                                    "Copy firebase-config.example.js to firebase-config.js with your Firebase Web App keys to sign in with Google, or launch Offline Demo Mode right now.",
                                    "Copia firebase-config.example.js a firebase-config.js con tus claves de Firebase para iniciar sesión con Google, o inicia el Modo Demo sin conexión ahora."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = onEnterDemoMode,
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag(TestTags.AUTH_DEMO_BTN),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            tr("Launch Offline Demo Mode", "Iniciar modo demo sin conexión"),
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    if (PlatformBridge.isAppleSignInSupported()) {
                        Button(
                            onClick = onAppleSignIn,
                            enabled = !state.authBusy,
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag(TestTags.AUTH_APPLE_BTN),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.isDarkMode) Color.White else Color.Black,
                                contentColor = if (state.isDarkMode) Color.Black else Color.White
                            )
                        ) {
                            Text(
                                text = tr("  Continue with Apple", "  Continuar con Apple"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Button(
                        onClick = onGoogleSignIn,
                        enabled = !state.authBusy,
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag(TestTags.AUTH_GOOGLE_BTN),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (state.authBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(
                                tr("Continue with Google", "Continuar con Google"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    HorizontalDivider()

                    OutlinedButton(
                        onClick = onEnterDemoMode,
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.AUTH_DEMO_BTN),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(tr("Try Offline Demo Mode", "Probar modo demo sin conexión"))
                    }
                }

                state.authError?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                state.authInfo?.let { info ->
                    Surface(
                        color = RangeColors.SyncEmerald.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = info,
                            color = RangeColors.SyncEmerald,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tr(
                        "Cloud sync + persistent offline cache • Works offline inside concrete indoor ranges",
                        "Sincronización en la nube + caché local • Funciona sin señal dentro de campos cerrados"
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { onOpenUrl("https://range-vault.web.app/privacy") },
                        modifier = Modifier.testTag(TestTags.AUTH_PRIVACY_BTN)
                    ) {
                        Text(tr("Privacy Policy", "Política de privacidad"), style = MaterialTheme.typography.labelSmall)
                    }
                    Text("•", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(
                        onClick = { onOpenUrl("https://range-vault.web.app/support") },
                        modifier = Modifier.testTag(TestTags.AUTH_SUPPORT_BTN)
                    ) {
                        Text(tr("Support", "Soporte"), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
