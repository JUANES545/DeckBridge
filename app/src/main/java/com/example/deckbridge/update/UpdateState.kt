package com.example.deckbridge.update

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class UpdateProblem { DOWNLOAD, NETWORK, STALLED, CANCELLED, INTEGRITY }

sealed class UpdateState {
    object Idle : UpdateState()
    object Checking : UpdateState()
    object Current : UpdateState()
    object CheckFailed : UpdateState()
    data class Available(val info: UpdateInfo, val problem: UpdateProblem? = null) : UpdateState()
    data class NeedsPermission(val info: UpdateInfo, val apkUri: Uri? = null, val settingsFailed: Boolean = false) : UpdateState()
    /** [progress] in 0..1, or -1f while size is unknown. */
    data class Downloading(val info: UpdateInfo, val progress: Float, val attempt: Long) : UpdateState()
    data class ReadyToInstall(val info: UpdateInfo, val apkUri: Uri, val installFailed: Boolean = false) : UpdateState()
    object Dismissed : UpdateState()
}

internal val UpdateState.infoOrNull: UpdateInfo? get() = when (this) {
    is UpdateState.Available -> info
    is UpdateState.NeedsPermission -> info
    is UpdateState.Downloading -> info
    is UpdateState.ReadyToInstall -> info
    else -> null
}

/** Returning from Settings changes the CTA, never starts a download or launches an installer. */
internal fun UpdateState.afterPermissionCheck(granted: Boolean): UpdateState = when (this) {
    is UpdateState.NeedsPermission -> if (!granted) this
        else if (apkUri == null) UpdateState.Available(info) else UpdateState.ReadyToInstall(info, apkUri)
    is UpdateState.ReadyToInstall -> if (granted) this else UpdateState.NeedsPermission(info, apkUri)
    else -> this
}

internal class UpdateSession {
    private val mutable = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = mutable
    private var externalScreenOpen = false
    private var manualCheck = false
    private var attempt = 0L

    fun beginCheck(manual: Boolean): Boolean {
        if (mutable.value.infoOrNull != null) return false
        if (manual) manualCheck = true
        if (mutable.value == UpdateState.Checking) return false
        mutable.value = UpdateState.Checking
        return true
    }

    fun finishCheck(info: UpdateInfo?, dismissed: String) {
        if (mutable.value != UpdateState.Checking) return
        mutable.value = when {
            info == null -> UpdateState.Current
            !manualCheck && info.latestVersion == dismissed -> UpdateState.Dismissed
            else -> UpdateState.Available(info)
        }
        manualCheck = false
    }

    fun checkFailed() {
        if (mutable.value == UpdateState.Checking) mutable.value = UpdateState.CheckFailed
        manualCheck = false
    }

    fun restore(info: UpdateInfo, granted: Boolean, problem: UpdateProblem? = null) {
        mutable.value = when {
            granted -> UpdateState.Available(info, problem)
            else -> UpdateState.NeedsPermission(info)
        }
    }

    fun cancelDownload(expected: UpdateState.Downloading): Boolean {
        val current = mutable.value as? UpdateState.Downloading ?: return false
        if (expected.attempt != current.attempt) return false
        mutable.value = UpdateState.Available(current.info, UpdateProblem.CANCELLED)
        return true
    }

    fun dismiss() {
        mutable.value = UpdateState.Dismissed
    }

    fun resume(granted: Boolean) {
        externalScreenOpen = false
        mutable.value = mutable.value.afterPermissionCheck(granted)
    }

    fun requestDownload(granted: Boolean): UpdateInfo? {
        val current = mutable.value as? UpdateState.Available ?: return null
        if (!granted) {
            mutable.value = UpdateState.NeedsPermission(current.info)
            return null
        }
        mutable.value = UpdateState.Downloading(current.info, -1f, ++attempt)
        return current.info
    }

    fun launchOnce(expected: UpdateState): Boolean {
        if (externalScreenOpen || mutable.value != expected ||
            (expected !is UpdateState.NeedsPermission && expected !is UpdateState.ReadyToInstall)
        ) return false
        externalScreenOpen = true
        return true
    }

    fun downloadChanged(expected: UpdateState.Downloading, next: UpdateState) {
        val current = mutable.value as? UpdateState.Downloading ?: return
        if (current.attempt == expected.attempt) mutable.value = next
    }

    fun launchFailed() {
        externalScreenOpen = false
        mutable.value = when (val current = mutable.value) {
            is UpdateState.NeedsPermission -> current.copy(settingsFailed = true)
            is UpdateState.ReadyToInstall -> current.copy(installFailed = true)
            else -> current
        }
    }
}
