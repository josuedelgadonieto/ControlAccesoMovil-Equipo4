package com.controlacceso.appmovil.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.controlacceso.appmovil.R
import com.controlacceso.appmovil.domain.PresenceState
import com.controlacceso.appmovil.domain.RequestStatus
import com.controlacceso.appmovil.domain.AccessDoor
import com.controlacceso.appmovil.domain.AccessRepository
import com.controlacceso.appmovil.domain.AccessResult
import com.controlacceso.appmovil.domain.OperationResult
import com.controlacceso.appmovil.domain.MobileSession
import com.controlacceso.appmovil.domain.AccessRequest
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Screen the navigation must show (C2: identification → request → result). */
enum class AccessScreen { IDENTIFICATION, REQUEST, RESULT }

/**
 * Immutable state observed by the UI. The app only shows what the system decides:
 * [finalResult] always comes from the system (server decision or node physical result,
 * such as the interlock), except [AccessResult.SYSTEM_ERROR], which the app uses for technical
 * failures and never as "access denied". [AccessResult.messageRes] gives the text to show and
 * [message] is a [UiText] so the screen resolves it from strings.xml (#21).
 */
data class AccessUiState(
    val screen: AccessScreen = AccessScreen.IDENTIFICATION,
    val session: MobileSession? = null,
    val selectedDoor: AccessDoor = AccessDoor.EXTERIOR,
    val presence: PresenceState? = null,
    val isProcessing: Boolean = false,
    val request: AccessRequest? = null,
    val finalResult: AccessResult? = null,
    val message: UiText? = null,
    val canRetryStatus: Boolean = false
) {
    /** The request button is enabled only with active PIR presence at the selected door (C3). */
    val canRequestAccess: Boolean
        get() = screen == AccessScreen.REQUEST && !isProcessing &&
            presence?.let { it.door == selectedDoor && it.allowsAccessRequest() } == true

    val isRequestExpired: Boolean
        get() = request?.status == RequestStatus.EXPIRED
}

/**
 * Coordinates the access flow with coroutines (C2, C3, C6) over the [AccessRepository] contract.
 * It knows nothing about Retrofit or the network topology: the repository implementation does (#8).
 */
class AccessViewModel(
    private val repository: AccessRepository,
    private val presencePollIntervalMs: Long = 1_000L,
    private val statusPollIntervalMs: Long = 1_000L,
    private val requestTimeoutMs: Long = 20_000L,
    private val generateRequestId: () -> UUID = UUID::randomUUID
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccessUiState())
    val uiState: StateFlow<AccessUiState> = _uiState.asStateFlow()

    private var presenceJob: Job? = null
    private var requestJob: Job? = null

    // ---------- Identification ----------

    fun logIn(identifier: String, password: String, biometricPublicKey: String? = null) {
        if (_uiState.value.isProcessing) return
        if (identifier.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(message = UiText.of(R.string.login_missing_fields)) }
            return
        }
        _uiState.update { it.copy(isProcessing = true, message = null) }
        viewModelScope.launch {
            handleLogInResult(
                repository.logIn(identifier.trim(), password, biometricPublicKey)
            )
        }
    }

    /**
     * [signChallenge] is provided by the UI: it shows BiometricPrompt and signs the challenge with the
     * Android Keystore key. Returns null if the user cancels. Biometrics never leave the phone.
     */
    fun logInBiometrically(credentialId: String, signChallenge: suspend (String) -> String?) {
        if (_uiState.value.isProcessing) return
        _uiState.update { it.copy(isProcessing = true, message = null) }
        viewModelScope.launch {
            when (val challenge = repository.requestBiometricChallenge(credentialId)) {
                is OperationResult.Success -> {
                    val signature = signChallenge(challenge.data)
                    if (signature == null) {
                        _uiState.update { it.copy(isProcessing = false, message = UiText.of(R.string.login_biometric_cancelled)) }
                    } else {
                        handleLogInResult(repository.logInBiometrically(challenge.data, signature))
                    }
                }
                else -> handleLogInResult(challenge.withoutData())
            }
        }
    }

    private fun handleLogInResult(result: OperationResult<MobileSession>) {
        when (result) {
            is OperationResult.Success -> {
                _uiState.update {
                    AccessUiState(
                        screen = AccessScreen.REQUEST,
                        session = result.data,
                        selectedDoor = it.selectedDoor
                    )
                }
                startPresencePolling()
            }
            is OperationResult.InvalidSession,
            is OperationResult.ControlledRejection ->
                _uiState.update { it.copy(isProcessing = false, message = UiText.of(R.string.login_invalid_credentials)) }
            is OperationResult.RateLimited ->
                _uiState.update {
                    it.copy(isProcessing = false, message = UiText.of(R.string.login_too_many_attempts_seconds, result.retryAfterSeconds))
                }
            is OperationResult.TechnicalFailure ->
                _uiState.update {
                    it.copy(isProcessing = false, message = UiText.of(R.string.login_connection_failed))
                }
        }
    }

    // ---------- Door selection and PIR presence ----------

    fun selectDoor(door: AccessDoor) {
        val current = _uiState.value
        if (current.selectedDoor == door || current.isProcessing) return
        _uiState.update { it.copy(selectedDoor = door, presence = null, message = null) }
        if (current.screen == AccessScreen.REQUEST) startPresencePolling()
    }

    private fun startPresencePolling() {
        presenceJob?.cancel()
        presenceJob = viewModelScope.launch {
            while (true) {
                val current = _uiState.value
                val session = current.session ?: return@launch
                val door = current.selectedDoor
                var waitMs = presencePollIntervalMs
                when (val r = repository.getPresence(session, door)) {
                    is OperationResult.Success ->
                        _uiState.update { if (it.selectedDoor == door) it.copy(presence = r.data, message = null) else it }
                    is OperationResult.InvalidSession -> {
                        sessionExpired()
                        return@launch
                    }
                    is OperationResult.RateLimited -> {
                        waitMs = r.retryAfterSeconds.coerceIn(1L, 60L) * 1_000L
                        _uiState.update { it.copy(message = UiText.of(R.string.presence_waiting_retry)) }
                    }
                    is OperationResult.TechnicalFailure ->
                        _uiState.update {
                            it.copy(
                                presence = PresenceState.Unknown(door, r.message),
                                message = UiText.of(door.sensorUnavailableRes())
                            )
                        }
                    is OperationResult.ControlledRejection ->
                        _uiState.update {
                            it.copy(presence = PresenceState.Unknown(door, r.message), message = UiText.Plain(r.message))
                        }
                }
                delay(waitMs)
            }
        }
    }

    // ---------- Access request ----------

    fun requestAccess() {
        val current = _uiState.value
        val session = current.session
        if (!current.canRequestAccess || session == null) return
        presenceJob?.cancel()
        val request = AccessRequest(id = generateRequestId(), door = current.selectedDoor)
        _uiState.update {
            it.copy(
                screen = AccessScreen.RESULT, isProcessing = true, request = request,
                finalResult = null, message = UiText.of(R.string.request_sending), canRetryStatus = false
            )
        }
        requestJob = viewModelScope.launch {
            when (val submission = repository.sendRequest(session, request.id, request.door)) {
                is OperationResult.Success -> {
                    _uiState.update { it.copy(request = submission.data) }
                    if (submission.data.isFinished()) finish(submission.data) else followRequest(session, submission.data)
                }
                is OperationResult.InvalidSession -> sessionExpired()
                is OperationResult.RateLimited ->
                    technicalFailure(UiText.of(R.string.request_too_many_seconds, submission.retryAfterSeconds), retry = false)
                is OperationResult.ControlledRejection ->
                    technicalFailure(UiText.of(R.string.request_not_accepted, submission.message), retry = false)
                is OperationResult.TechnicalFailure ->
                    // With the same UUID, retrying never duplicates the access (idempotency).
                    technicalFailure(UiText.of(R.string.request_controller_unavailable), retry = true)
            }
        }
    }

    /** Checks the SAME request again (same UUID) after a technical failure or a timeout. */
    fun retryRequestStatus() {
        val current = _uiState.value
        val session = current.session ?: return
        val request = current.request ?: return
        if (!current.canRetryStatus || current.isProcessing) return
        _uiState.update { it.copy(isProcessing = true, canRetryStatus = false, message = UiText.of(R.string.request_checking)) }
        requestJob = viewModelScope.launch { followRequest(session, request) }
    }

    private suspend fun followRequest(session: MobileSession, request: AccessRequest) {
        var done = false
        withTimeoutOrNull(requestTimeoutMs) {
            while (true) {
                var waitMs = statusPollIntervalMs
                when (val r = repository.getRequestStatus(session, request.id, request.door)) {
                    is OperationResult.Success -> {
                        _uiState.update { it.copy(request = r.data) }
                        if (r.data.isFinished()) {
                            finish(r.data)
                            done = true
                            return@withTimeoutOrNull
                        }
                        _uiState.update {
                            it.copy(
                                message = if (r.data.status == RequestStatus.BUSY) {
                                    UiText.of(R.string.request_controller_busy)
                                } else {
                                    UiText.of(R.string.request_processing)
                                }
                            )
                        }
                    }
                    is OperationResult.InvalidSession -> {
                        sessionExpired()
                        done = true
                        return@withTimeoutOrNull
                    }
                    is OperationResult.RateLimited -> {
                        waitMs = r.retryAfterSeconds.coerceIn(1L, 60L) * 1_000L
                        _uiState.update { it.copy(message = UiText.of(R.string.request_status_waiting_retry)) }
                    }
                    is OperationResult.ControlledRejection -> {
                        technicalFailure(UiText.of(R.string.request_status_forbidden), retry = false)
                        done = true
                        return@withTimeoutOrNull
                    }
                    is OperationResult.TechnicalFailure -> if (!r.retryable) {
                        technicalFailure(UiText.of(R.string.request_controller_unavailable), retry = true)
                        done = true
                        return@withTimeoutOrNull
                    }
                }
                delay(waitMs)
            }
        }
        if (!done) {
            technicalFailure(UiText.of(R.string.request_result_unconfirmed), retry = true)
        }
    }

    private fun finish(request: AccessRequest) {
        _uiState.update {
            it.copy(
                isProcessing = false,
                request = request,
                // "complete" without a known decision is a technical failure, never a rejection.
                finalResult = if (request.status == RequestStatus.COMPLETED) {
                    request.result ?: AccessResult.SYSTEM_ERROR
                } else {
                    null
                },
                message = if (request.status == RequestStatus.EXPIRED) {
                    UiText.of(R.string.request_expired_retry)
                } else {
                    null
                },
                canRetryStatus = false
            )
        }
    }

    private fun technicalFailure(message: UiText, retry: Boolean) {
        _uiState.update {
            it.copy(
                isProcessing = false,
                finalResult = AccessResult.SYSTEM_ERROR,
                message = message,
                canRetryStatus = retry
            )
        }
    }

    private fun sessionExpired() {
        stopJobs()
        _uiState.update {
            AccessUiState(
                selectedDoor = it.selectedDoor,
                message = UiText.of(R.string.session_expired)
            )
        }
    }

    // ---------- Return to idle ----------

    /** Returns to idle: cancels polling, clears the session and revokes it on the server. */
    fun returnToIdle() {
        val session = _uiState.value.session
        stopJobs()
        _uiState.value = AccessUiState()
        if (session != null) {
            viewModelScope.launch { repository.logOut(session) }
        }
    }

    private fun stopJobs() {
        presenceJob?.cancel()
        requestJob?.cancel()
        presenceJob = null
        requestJob = null
    }

    companion object {
        /** Factory for `viewModel(factory = AccessViewModel.factory(repository))` in Compose. */
        fun factory(repository: AccessRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { AccessViewModel(repository) }
        }
    }
}

/** Converts a non-success result to another type to reuse the same error handling. */
private fun OperationResult<*>.withoutData(): OperationResult<Nothing> = when (this) {
    is OperationResult.Success -> error("withoutData() only applies to non-success results")
    is OperationResult.InvalidSession -> this
    is OperationResult.ControlledRejection -> this
    is OperationResult.RateLimited -> this
    is OperationResult.TechnicalFailure -> this
}

/** Message shown when the PIR sensor of [this] door cannot be read. */
private fun AccessDoor.sensorUnavailableRes(): Int = when (this) {
    AccessDoor.EXTERIOR -> R.string.presence_sensor_unavailable_exterior
    AccessDoor.INTERIOR -> R.string.presence_sensor_unavailable_interior
}
