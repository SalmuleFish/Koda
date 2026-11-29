package com.ivor.ivormusic.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.ivor.ivormusic.R
import com.ivor.ivormusic.data.EnhancedPrivacyPreferences
import com.ivor.ivormusic.data.VpnNetworkSupport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun EnhancedPrivacySettingsPage(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val config by EnhancedPrivacyPreferences.config(context).collectAsState()
    val scope = rememberCoroutineScope()
    var diagRunning by remember { mutableStateOf(false) }
    var diagResult by remember { mutableStateOf<String?>(null) }

    SettingsDetailScaffold(
        title = stringResource(R.string.ep_title),
        onBack = onBack,
    ) {
        item {
            SettingsNotice(
                icon = Icons.Rounded.Shield,
                text = stringResource(R.string.ep_notice),
                tint = MaterialTheme.colorScheme.primary,
            )
        }

        item {
            SettingsSection(title = stringResource(R.string.ep_section_network)) {
                SettingsCard {
                    SettingsToggleRow(
                        icon = Icons.Rounded.VpnKey,
                        title = stringResource(R.string.ep_vpn_compat_title),
                        subtitle = stringResource(R.string.ep_vpn_compat_sub),
                        enabled = config.vpnCompatibility,
                        onToggle = { EnhancedPrivacyPreferences.setVpnCompatibility(context, it) },
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.Public,
                        title = stringResource(R.string.ep_force_http11_title),
                        subtitle = stringResource(R.string.ep_force_http11_sub),
                        enabled = config.forceHttp11,
                        onToggle = { EnhancedPrivacyPreferences.setForceHttp11(context, it) },
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.Wifi,
                        title = stringResource(R.string.ep_wifi_only_title),
                        subtitle = stringResource(R.string.ep_wifi_only_sub),
                        enabled = config.wifiOnly,
                        onToggle = { EnhancedPrivacyPreferences.setWifiOnly(context, it) },
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.SwapHoriz,
                        title = stringResource(R.string.ep_reset_net_title),
                        subtitle = stringResource(R.string.ep_reset_net_sub),
                        enabled = config.resetIdentityOnNetworkChange,
                        onToggle = { EnhancedPrivacyPreferences.setResetOnNetworkChange(context, it) },
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Rounded.Refresh,
                        title = stringResource(R.string.ep_reset_now_title),
                        subtitle = stringResource(R.string.ep_reset_now_sub),
                        onClick = {
                            EnhancedPrivacyPreferences.resetNetworkAndIdentity(context)
                            Toast.makeText(
                                context,
                                context.getString(R.string.ep_reset_now_done),
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Rounded.BugReport,
                        title = stringResource(R.string.ep_diag_title),
                        subtitle = if (diagRunning) {
                            stringResource(R.string.ep_diag_running)
                        } else {
                            stringResource(R.string.ep_diag_sub)
                        },
                        onClick = {
                            if (diagRunning) return@SettingsRow
                            diagRunning = true
                            scope.launch {
                                try {
                                    diagResult = VpnNetworkSupport.runConnectionDiagnostic(context)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    diagResult = "${e.javaClass.simpleName}: ${e.message}"
                                } finally {
                                    diagRunning = false
                                }
                            }
                        },
                    )
                }
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.ep_section_device)) {
                SettingsCard {
                    SettingsToggleRow(
                        icon = Icons.Rounded.Screenshot,
                        title = stringResource(R.string.ep_screen_privacy_title),
                        subtitle = stringResource(R.string.ep_screen_privacy_sub),
                        enabled = config.screenPrivacy,
                        onToggle = { EnhancedPrivacyPreferences.setScreenPrivacy(context, it) },
                    )
                }
            }
        }
    }

    diagResult?.let { report ->
        AlertDialog(
            onDismissRequest = { diagResult = null },
            title = { Text(text = stringResource(R.string.ep_diag_dialog_title)) },
            text = {
                Box(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = report,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { diagResult = null }) {
                    Text(text = stringResource(R.string.ep_diag_close))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText("Koda VPN Diagnostic", report))
                        Toast.makeText(
                            context,
                            context.getString(R.string.ep_diag_copied),
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                ) {
                    Text(text = stringResource(R.string.ep_diag_copy))
                }
            },
        )
    }
}
