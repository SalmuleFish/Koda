package com.ivor.ivormusic.ui.settings

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.ivor.ivormusic.R
import com.ivor.ivormusic.data.EnhancedPrivacyPreferences

@Composable
internal fun EnhancedPrivacySettingsPage(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val config by EnhancedPrivacyPreferences.config(context).collectAsState()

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
}
