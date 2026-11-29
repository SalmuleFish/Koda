package com.ivor.ivormusic.data

import android.content.Context
import com.ivor.ivormusic.data.stream.VisitorIdentity
import com.ivor.ivormusic.data.youtube.YouTubeHttp
import com.ivor.ivormusic.util.KLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Experimental privacy & VPN/WARP compatibility toggles.
 *
 * Stored in `ivor_music_theme_prefs` so backups carry them automatically and
 * every surface (network stack, MainActivity, Settings) reads the same state.
 */
data class EnhancedPrivacyConfig(
    val vpnCompatibility: Boolean = false,
    val screenPrivacy: Boolean = true,
    val resetIdentityOnNetworkChange: Boolean = false,
) {
    val activeCount: Int
        get() = listOf(vpnCompatibility, screenPrivacy, resetIdentityOnNetworkChange).count { it }
}

object EnhancedPrivacyPreferences {

    private const val TAG = "EnhancedPrivacy"
    private const val PREFS_NAME = "ivor_music_theme_prefs"
    private const val KEY_VPN_COMPAT = "ep_vpn_compatibility"
    private const val KEY_SCREEN_PRIVACY = "ep_screen_privacy"
    private const val KEY_RESET_ON_NET_CHANGE = "ep_reset_on_network_change"

    private val lock = Any()

    @Volatile
    private var sharedFlow: MutableStateFlow<EnhancedPrivacyConfig>? = null

    fun config(context: Context): StateFlow<EnhancedPrivacyConfig> {
        sharedFlow?.let { return it.asStateFlow() }
        return synchronized(lock) {
            sharedFlow ?: MutableStateFlow(read(context)).also { sharedFlow = it }
        }.asStateFlow()
    }

    fun read(context: Context): EnhancedPrivacyConfig {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return EnhancedPrivacyConfig(
            vpnCompatibility = prefs.getBoolean(KEY_VPN_COMPAT, false),
            screenPrivacy = prefs.getBoolean(KEY_SCREEN_PRIVACY, true),
            resetIdentityOnNetworkChange = prefs.getBoolean(KEY_RESET_ON_NET_CHANGE, false),
        )
    }

    fun setVpnCompatibility(context: Context, enabled: Boolean) {
        update(context, KEY_VPN_COMPAT, enabled) { it.copy(vpnCompatibility = enabled) }
    }

    fun setScreenPrivacy(context: Context, enabled: Boolean) {
        update(context, KEY_SCREEN_PRIVACY, enabled) { it.copy(screenPrivacy = enabled) }
    }

    fun setResetOnNetworkChange(context: Context, enabled: Boolean) {
        update(context, KEY_RESET_ON_NET_CHANGE, enabled) {
            it.copy(resetIdentityOnNetworkChange = enabled)
        }
    }

    /**
     * Evict pooled HTTP sockets and drop the anonymous `visitorData` token so
     * the next request opens fresh connections over the current network/VPN.
     */
    fun resetNetworkAndIdentity(context: Context) {
        val app = context.applicationContext
        runCatching { YouTubeHttp.evictConnections() }
        runCatching {
            VisitorIdentity.forget(app)
            VisitorIdentity.resetReplacementBudget()
        }
        KLog.i(TAG, "Evicted HTTP connection pool and reset visitorData identity")
    }

    private fun update(
        context: Context,
        key: String,
        value: Boolean,
        transform: (EnhancedPrivacyConfig) -> EnhancedPrivacyConfig,
    ) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(key, value)
            .apply()
        val current = sharedFlow?.value ?: read(app)
        val updated = transform(current)
        synchronized(lock) {
            val flow = sharedFlow ?: MutableStateFlow(updated).also { sharedFlow = it }
            flow.value = updated
        }
    }
}
