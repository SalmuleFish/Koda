package com.ivor.ivormusic

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.ivor.ivormusic.data.CrashReporter
import com.ivor.ivormusic.data.EnhancedPrivacyPreferences
import com.ivor.ivormusic.data.LocalVideoThumbnail
import com.ivor.ivormusic.data.LocalVideoThumbnailFetcher
import com.ivor.ivormusic.data.VpnNetworkSupport
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

class IvorMusicApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        // Installed before anything else can crash, so the bug reporter has a
        // file to offer on the next launch. It wraps - never replaces - the
        // platform handler.
        CrashReporter.install(this)
        // Seed VPN/privacy flags and register the single process-wide network
        // callback here so Activity recreations never leak callbacks and
        // background audio playback also tracks VPN transitions.
        EnhancedPrivacyPreferences.init(this)
        VpnNetworkSupport.start(this)
        // Reconcile the persisted periodic job with the user's current opt-in.
        // The setting handler does the same immediately when the value changes.
        com.ivor.ivormusic.work.UploadCheckWorker.sync(this)
        com.ivor.ivormusic.work.ScheduledBackupWorker.sync(this)
        // Discord package visibility queries were removed in this hardened personal build.
    }

    /**
     * The one Coil loader for the whole process. AsyncImage and every direct
     * ImageRequest (artwork color extraction, notification artwork, downloads)
     * resolve to this instance through Context.imageLoader, so they share one
     * memory cache, one disk cache and one connection pool instead of each
     * call site building its own loader.
     *
     * The only component added is the device-video frame fetcher, which is
     * keyed on its own [LocalVideoThumbnail] model and so cannot affect any
     * other image: every existing request still resolves exactly as it did.
     */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient {
                VpnNetworkSupport.applyTo(
                    OkHttpClient.Builder()
                        .connectTimeout(15, TimeUnit.SECONDS)
                        .readTimeout(20, TimeUnit.SECONDS)
                ).build()
            }
            .components {
                add(LocalVideoThumbnailFetcher.Factory(this@IvorMusicApplication))
                add(LocalVideoThumbnailFetcher.ThumbnailKeyer())
            }
            .build()
}
