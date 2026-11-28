package com.eclipsevault.ficshelf.update

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

internal sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Current : UpdateState
    data class Available(val release: GitHubRelease, val error: String? = null) : UpdateState
    data class Downloading(val release: GitHubRelease, val percent: Int = 0) : UpdateState
    data class Ready(val release: GitHubRelease, val apk: File, val error: String? = null) : UpdateState
    data class Failed(val message: String) : UpdateState
}

internal class UpdatesViewModel(application: Application) : AndroidViewModel(application) {
    private val updates = GitHubUpdates(application)
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = mutableState.asStateFlow()

    fun check() {
        val previous = state.value
        if (previous is UpdateState.Checking || previous is UpdateState.Downloading) return
        mutableState.value = UpdateState.Checking
        viewModelScope.launch {
            mutableState.value = try {
                val release = updates.latest()
                if (release == null) UpdateState.Current else UpdateState.Available(release)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                UpdateState.Failed(error.updateMessage("Could not check for updates. Try again."))
            }
        }
    }

    fun download() {
        val available = state.value as? UpdateState.Available ?: return
        val release = available.release
        mutableState.value = UpdateState.Downloading(release)
        viewModelScope.launch {
            mutableState.value = try {
                val apk = updates.download(release) { percent ->
                    mutableState.value = UpdateState.Downloading(release, percent)
                }
                UpdateState.Ready(release, apk)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                available.copy(error = error.updateMessage("Could not download the update. Try again."))
            }
        }
    }

    fun installFailed() {
        val ready = state.value as? UpdateState.Ready ?: return
        mutableState.value = if (ready.apk.isFile) {
            ready.copy(error = "Android could not open the installer.")
        } else {
            UpdateState.Available(ready.release, "The downloaded update expired. Download it again.")
        }
    }

    private fun Exception.updateMessage(fallback: String): String =
        if (this is UpdateProblem) message ?: fallback else fallback
}
