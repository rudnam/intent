package com.rudnam.morning.update

import android.app.Activity
import android.content.Context
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.android.play.core.ktx.requestAppUpdateInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Updates from the Play Store, as in SamFran: Google's in-app updates library says
 * whether Play has a newer build for this phone's track, and Play's own full-screen
 * update downloads it, installs it and opens the app again. A release shows up here
 * a few minutes after CI's Play upload, once Play has processed it. A copy that
 * didn't come from Play (a debug build, an APK from a GitHub release) never sees one.
 */
class Updates(context: Context, private val clock: () -> Long = System::currentTimeMillis) {
    private val play: AppUpdateManager by lazy { AppUpdateManagerFactory.create(context) }
    private var lastCheck: Long? = null
    private val _available = MutableStateFlow<Int?>(null)

    /** The versionCode Play can install now, or null. */
    val available: StateFlow<Int?> = _available.asStateFlow()

    /** Asks Play, at most hourly: the app comes into view often, and Play doesn't change that fast. */
    suspend fun check() {
        lastCheck?.let { if (clock() - it < HOUR) return }
        lastCheck = clock()
        val info = try {
            play.requestAppUpdateInfo()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return // offline, no Play, or not installed from Play: the next check will tell
        }
        _available.value = when (info.updateAvailability()) {
            // An update that was started and interrupted: offer to finish it.
            UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS -> info.availableVersionCode()
            UpdateAvailability.UPDATE_AVAILABLE ->
                info.availableVersionCode().takeIf { info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) }
            else -> null
        }
    }

    /** Opens Play's update screen over [activity]; false if Play has nothing to install after all. */
    suspend fun start(activity: Activity): Boolean {
        val info = try {
            play.requestAppUpdateInfo()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return false
        }
        val ready = info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ||
            (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE))
        if (!ready) return false
        play.startUpdateFlow(info, activity, AppUpdateOptions.defaultOptions(AppUpdateType.IMMEDIATE))
        return true
    }

    companion object {
        private const val HOUR = 60 * 60 * 1000L

        /** The name a versionCode is released as (release.yml): versionCode 5 is 1.4. */
        fun name(versionCode: Int) = "1.${versionCode - 1}"
    }
}
