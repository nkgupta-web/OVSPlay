package com.ovsplay.app

import android.app.Application
import android.os.StrictMode
import android.os.SystemClock
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.core.security.AppLockManager
import com.ovsplay.app.core.updater.GitHubUpdateManager
import com.ovsplay.app.data.local.repository.MediaRepository
import com.ovsplay.app.data.local.vault.PrivateVaultStorage
import com.ovsplay.app.playback.engine.Media3PlaybackEngine
import com.ovsplay.app.playback.repository.PlaybackRepository

class OVSPlayApplication : Application(), ImageLoaderFactory {

    @Volatile
    var appCreateStartElapsedMs: Long = 0L
        private set

    lateinit var preferencesRepository: UserPreferencesRepository
        private set

    lateinit var mediaRepository: MediaRepository
        private set

    lateinit var playbackRepository: PlaybackRepository
        private set

    lateinit var appLockManager: AppLockManager
        private set

    lateinit var updateManager: GitHubUpdateManager
        private set

    lateinit var privateVaultStorage: PrivateVaultStorage
        private set

    override fun onCreate() {
        appCreateStartElapsedMs = SystemClock.elapsedRealtime()
        super.onCreate()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectActivityLeaks()
                    .penaltyLog()
                    .build()
            )
        }
        preferencesRepository = UserPreferencesRepository(this)
        privateVaultStorage = PrivateVaultStorage(this)
        mediaRepository = MediaRepository(
            context = this,
            preferencesRepository = preferencesRepository
        )
        playbackRepository = PlaybackRepository(
            context = this,
            engine = Media3PlaybackEngine(this),
            preferencesRepository = preferencesRepository
        )
        appLockManager = AppLockManager()
        updateManager = GitHubUpdateManager(this)
    }

    override fun onTerminate() {
        mediaRepository.release()
        super.onTerminate()
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(VideoFrameDecoder.Factory())
            }
            .crossfade(true)
            .build()
    }
}
