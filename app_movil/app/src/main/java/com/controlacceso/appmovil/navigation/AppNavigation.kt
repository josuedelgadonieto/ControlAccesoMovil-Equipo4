package com.controlacceso.appmovil.navigation

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.controlacceso.appmovil.R
import com.controlacceso.appmovil.data.AccessRequestCreate
import com.controlacceso.appmovil.data.ApiClient
import com.controlacceso.appmovil.ui.IdentificationScreen
import com.controlacceso.appmovil.ui.RequestScreen
import com.controlacceso.appmovil.ui.ResultScreen
import com.controlacceso.appmovil.ui.UiText
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.delay
import android.util.Log
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

private const val REQUEST_TIMEOUT_MS = 20_000L
object Routes {
    const val IDENTIFICATION = "identification"
    const val REQUEST = "request"
    const val RESULT = "result"
}

@Composable
fun AppNavigation(navController: NavHostController = rememberNavController()) {
    var sessionToken by remember { mutableStateOf<String?>(null) }
    var requestId by remember { mutableStateOf<String?>(null) }
    var submissionAttempted by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val newSession: (String) -> Unit = { token ->
        sessionToken = token
        requestId = null
        submissionAttempted = false
        navController.navigate(Routes.REQUEST) {
            popUpTo(Routes.IDENTIFICATION)
            launchSingleTop = true
        }
    }

    fun returnToStart() {
        val token = sessionToken

        sessionToken = null
        requestId = null
        submissionAttempted = false
        navController.popBackStack(Routes.IDENTIFICATION, inclusive = false)

        if (token != null) {
            scope.launch {
                try {
                    val response = ApiClient.service.logout("Bearer $token")
                    Log.i("ControlAccesoSesion", "Logout HTTP ${response.code()}")
                } catch (_: IOException) {
                    Log.w("ControlAccesoSesion", "The Raspberry Pi did not confirm the logout")
                }
            }
        }
    }
    NavHost(
        navController = navController,
        startDestination = Routes.IDENTIFICATION
    ) {
        composable(Routes.IDENTIFICATION) {
            IdentificationScreen(onLoggedIn = newSession)
        }

        composable(Routes.REQUEST) {
            val token = sessionToken
            if (token == null) {
                LaunchedEffect(Unit) {
                    navController.popBackStack(Routes.IDENTIFICATION, inclusive = false)
                }
                return@composable
            }
            BackHandler { returnToStart() }
            

            var presenceDetected by remember(token) { mutableStateOf(false) }
            var presenceMessage by remember(token) { mutableStateOf<UiText?>(null) }

            LaunchedEffect(token) {
                while (true) {
                    var waitMs = 1_000L

                    try {
                        val response = ApiClient.service.getPresence("Bearer $token")

                        when (response.code()) {
                            200 -> {
                                presenceDetected = response.body()?.present == true
                                presenceMessage = null
                            }
                            401 -> {
                                sessionToken = null
                                return@LaunchedEffect
                            }
                            429 -> {
                                presenceDetected = false
                                presenceMessage = UiText.of(R.string.presence_waiting_retry)
                                val seconds = response.headers()["Retry-After"]
                                    ?.toLongOrNull()
                                    ?.coerceAtLeast(1L) ?: 1L
                                waitMs = seconds * 1_000L
                            }
                            503 -> {
                                presenceDetected = false
                                presenceMessage = UiText.of(R.string.presence_sensor_not_ready)
                            }
                            else -> {
                                presenceDetected = false
                                presenceMessage = UiText.of(R.string.presence_query_failed)
                            }
                        }
                    } catch (_: IOException) {
                        presenceDetected = false
                        presenceMessage = UiText.of(R.string.error_raspberry_unreachable)
                    }

                    delay(waitMs)
                }
            }

            RequestScreen(
                presenceDetected = presenceDetected,
                presenceMessage = presenceMessage,
                onRequestAccess = {
                    if (presenceDetected && requestId == null) {
                        requestId = UUID.randomUUID().toString()
                        submissionAttempted = false
                        navController.navigate(Routes.RESULT) {
                            launchSingleTop = true
                        }
                    }
                }
            )
        }

        composable(Routes.RESULT) {
            val token = sessionToken
            val id = requestId
            if (token == null || id == null) {
                LaunchedEffect(Unit) {
                    navController.popBackStack(Routes.IDENTIFICATION, inclusive = false)
                }
                return@composable
            }

            var result by remember(id) { mutableStateOf("pending") }
            var message by remember(id) { mutableStateOf<UiText?>(null) }
            var isProcessing by remember(id) { mutableStateOf(true) }
            var canCheckStatus by remember(id) { mutableStateOf(false) }
            var revision by remember(id) { mutableStateOf(0) }

            val bearer = "Bearer $token"



            BackHandler {
                if (!isProcessing) {
                    returnToStart()
                }
            }

            LaunchedEffect(token, id, revision) {
                isProcessing = true
                canCheckStatus = false
                result = "pending"
                message = null

                try {
                    if (!submissionAttempted) {
                        submissionAttempted = true
                        val submission = try {
                            ApiClient.service.createAccessRequest(
                                bearer,
                                AccessRequestCreate(id)
                            )
                        } catch (_: IOException) {
                            null
                        }

                        when (submission?.code()) {
                            null, 202, 409 -> Unit
                            401 -> {
                                result = "error_sistema"
                                message = UiText.of(R.string.session_expired)
                                return@LaunchedEffect
                            }
                            403 -> {
                                result = "error_sistema"
                                message = UiText.of(R.string.request_rejected)
                                return@LaunchedEffect
                            }
                            429 -> {
                                result = "error_sistema"
                                val seconds = submission?.headers()?.get("Retry-After")?.toLongOrNull()
                                message = if (seconds != null) {
                                    UiText.of(R.string.request_too_many_seconds, seconds)
                                } else {
                                    UiText.of(R.string.request_too_many)
                                }
                                return@LaunchedEffect
                            }
                            503 -> {
                                result = "error_sistema"
                                message = UiText.of(R.string.request_controller_unavailable)
                                return@LaunchedEffect
                            }
                            else -> {
                                result = "error_sistema"
                                message = UiText.of(R.string.request_submission_unconfirmed)
                                canCheckStatus = true
                                return@LaunchedEffect
                            }
                        }
                    }

                    val limit = SystemClock.elapsedRealtime() + REQUEST_TIMEOUT_MS
                    while (SystemClock.elapsedRealtime() < limit) {
                        var waitMs = 1_000L
                        val response = try {
                            ApiClient.service.getAccessRequestStatus(bearer, id)
                        } catch (_: IOException) {
                            null
                        }

                        when (response?.code()) {
                            200 -> {
                                val status = response?.body()
                                when (status?.state) {
                                    "complete" -> {
                                        result = status?.result ?: "error_sistema"
                                        message = null
                                        return@LaunchedEffect
                                    }
                                    "expired" -> {
                                        result = "expired"
                                        message = null
                                        return@LaunchedEffect
                                    }
                                    "busy" -> {
                                        message = UiText.of(R.string.request_controller_busy)
                                    }
                                    else -> message = UiText.of(R.string.request_processing)
                                }
                            }
                            401 -> {
                                result = "error_sistema"
                                message = UiText.of(R.string.session_expired)
                                return@LaunchedEffect
                            }
                            403 -> {
                                result = "error_sistema"
                                message = UiText.of(R.string.request_status_forbidden)
                                return@LaunchedEffect
                            }
                            429 -> {
                                val seconds = response?.headers()?.get("Retry-After")
                                    ?.toLongOrNull()
                                    ?.coerceIn(1L, 60L) ?: 1L
                                waitMs = seconds * 1_000L
                                message = UiText.of(R.string.request_status_waiting_retry)
                            }
                            503 -> {
                                result = "error_sistema"
                                message = UiText.of(R.string.request_controller_unavailable)
                                canCheckStatus = true
                                return@LaunchedEffect
                            }

                        }


                        val remainingMs = limit - SystemClock.elapsedRealtime()
                        if (remainingMs > 0) {
                            delay(minOf(waitMs, remainingMs))
                        }
                    }

                    result = "error_sistema"
                    message = UiText.of(R.string.request_result_unconfirmed)
                    canCheckStatus = true
                } finally {
                    isProcessing = false
                }
            }

            ResultScreen(
                result = result,
                statusMessage = message,
                isProcessing = isProcessing,
                onCheckStatus = if (canCheckStatus) {
                    {
                        isProcessing = true
                        revision += 1
                    }
                } else {
                    null
                },
                onReturnToStandby = ::returnToStart
            )
        }
    }
}