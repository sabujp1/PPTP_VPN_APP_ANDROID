package com.example.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.VpnDatabase
import com.example.data.VpnProfile
import com.example.data.VpnProfileRepository
import com.example.service.LogEntry
import com.example.service.LogLevel
import com.example.service.VpnConnectionManager
import com.example.service.VpnState
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class VpnViewModel(private val repository: VpnProfileRepository) : ViewModel() {

    // Profiles List
    val profiles: StateFlow<List<VpnProfile>> = repository.allProfiles
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Current VPN Connection states
    val connectionState: StateFlow<VpnState> = VpnConnectionManager.connectionState
    val selectedProfile: StateFlow<VpnProfile?> = VpnConnectionManager.selectedProfile
    val logs: StateFlow<List<LogEntry>> = VpnConnectionManager.logs
    val autoReconnect: StateFlow<Boolean> = VpnConnectionManager.autoReconnect
    val bytesReceived: StateFlow<Long> = VpnConnectionManager.bytesReceived
    val bytesTransmitted: StateFlow<Long> = VpnConnectionManager.bytesTransmitted
    val uptimeSeconds: StateFlow<Long> = VpnConnectionManager.uptimeSeconds

    init {
        // Automatically select the first/last used profile on startup
        viewModelScope.launch {
            profiles.collectLatest { list ->
                if (list.isNotEmpty() && selectedProfile.value == null) {
                    VpnConnectionManager.selectProfile(list.first())
                }
            }
        }
    }

    fun selectProfile(profile: VpnProfile) {
        viewModelScope.launch {
            repository.updateLastUsed(profile.id)
            VpnConnectionManager.selectProfile(profile)
        }
    }

    fun saveProfile(profile: VpnProfile) {
        viewModelScope.launch {
            val id = repository.insert(profile)
            VpnConnectionManager.log(LogLevel.INFO, "DB", "Profile '${profile.name}' saved status code ID: $id")
            val p = repository.getProfileById(id.toInt() ?: id.toInt())
            if (p != null) {
                VpnConnectionManager.selectProfile(p)
            }
        }
    }

    fun deleteProfile(profile: VpnProfile) {
        viewModelScope.launch {
            repository.delete(profile)
            VpnConnectionManager.log(LogLevel.INFO, "DB", "Profile '${profile.name}' removed from storage")
            if (selectedProfile.value?.id == profile.id) {
                val nextProfile = profiles.value.firstOrNull { it.id != profile.id }
                if (nextProfile != null) {
                    VpnConnectionManager.selectProfile(nextProfile)
                }
            }
        }
    }

    fun toggleConnection(context: Context) {
        if (connectionState.value == VpnState.DISCONNECTED) {
            VpnConnectionManager.initConnection(context)
        } else {
            VpnConnectionManager.disconnect(context)
        }
    }

    fun setAutoReconnect(enabled: Boolean) {
        VpnConnectionManager.setAutoReconnect(enabled)
    }

    fun clearLogs() {
        VpnConnectionManager.clearLogs()
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val database = VpnDatabase.getDatabase(context)
            val repository = VpnProfileRepository(database.vpnProfileDao())
            return VpnViewModel(repository) as T
        }
    }
}
