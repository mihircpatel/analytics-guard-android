package com.privacyvpn.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.privacyvpn.PrivacyVpnApp
import com.privacyvpn.core.database.entity.AuditLogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class VpnUiState(
    val isRunning: Boolean = false,
    val requestsProcessed: Int = 0,
    val piiStripped: Int = 0,
    val statusMessage: String = "VPN not started",
    val error: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(VpnUiState())
    val state: StateFlow<VpnUiState> = _state.asStateFlow()

    private val db = (application as PrivacyVpnApp).database
    private val auditLogDao = db.auditLogDao()

    init {
        startAuditPolling()
    }

    fun updateRunningState(isRunning: Boolean) {
        _state.update { it.copy(isRunning = isRunning) }
    }

    fun incrementRequests() {
        _state.update { it.copy(requestsProcessed = it.requestsProcessed + 1) }
    }

    fun incrementPiiStripped() {
        _state.update { it.copy(piiStripped = it.piiStripped + 1) }
    }

    fun setStatusMessage(message: String) {
        _state.update { it.copy(statusMessage = message) }
    }

    fun setError(error: String) {
        _state.update {
            it.copy(
                error = error,
                statusMessage = "Error: $error"
            )
        }
    }

    private fun startAuditPolling() {
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    val recentLogs = auditLogDao.getRecentLogsSync(50)
                    val interceptions = recentLogs.size
                    val stripped = recentLogs.sumOf {
                        it.fieldsTransformed ?: 0
                    }
                    _state.update {
                        it.copy(
                            requestsProcessed = interceptions,
                            piiStripped = stripped
                        )
                    }
                } catch (_: Exception) {
                    // silently retry on next poll
                }
                delay(3000L)
            }
        }
    }
}
