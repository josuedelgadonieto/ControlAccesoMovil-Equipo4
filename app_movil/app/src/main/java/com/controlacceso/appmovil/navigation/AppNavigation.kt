package com.controlacceso.appmovil.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.controlacceso.appmovil.data.ApiClient
import com.controlacceso.appmovil.data.DeviceBiometrics
import com.controlacceso.appmovil.data.NewBiometricKey
import com.controlacceso.appmovil.ui.AccessScreen
import com.controlacceso.appmovil.ui.AccessViewModel
import com.controlacceso.appmovil.ui.IdentificationScreen
import com.controlacceso.appmovil.ui.RequestScreen
import com.controlacceso.appmovil.ui.ResultScreen

object Routes {
    const val IDENTIFICATION = "identification"
    const val REQUEST = "request"
    const val RESULT = "result"
}

/**
 * Navigation driven only by AccessViewModel (#4): the route always follows
 * [com.controlacceso.appmovil.ui.AccessUiState.screen], and every screen only reads the state
 * and calls the ViewModel. The network lives behind AccessRepository (#8).
 */
@Composable
fun AppNavigation(navController: NavHostController = rememberNavController()) {
    val repository = remember { ApiClient.createRepository() }
    val viewModel: AccessViewModel = viewModel(factory = AccessViewModel.factory(repository))
    val uiState by viewModel.uiState.collectAsState()

    val context = LocalContext.current
    val biometrics = remember(context) { DeviceBiometrics(context.applicationContext) }
    // Key created for "Enable biometrics"; linked only if the server confirms the session.
    var pendingKey by remember { mutableStateOf<NewBiometricKey?>(null) }

    LaunchedEffect(pendingKey, uiState.session, uiState.isProcessing) {
        val key = pendingKey ?: return@LaunchedEffect
        // Reads the live value: the collected state can lag one frame behind logIn().
        val current = viewModel.uiState.value
        val credentialId = current.session?.biometricCredentialId
        when {
            credentialId != null -> {
                runCatching { biometrics.save(credentialId, key.alias) }
                    .onFailure { biometrics.discard(key.alias) }
                pendingKey = null
            }
            current.session != null || !current.isProcessing -> {
                biometrics.discard(key.alias)
                pendingKey = null
            }
        }
    }

    LaunchedEffect(uiState.screen) {
        val route = uiState.screen.route()
        if (navController.currentDestination?.route != route) {
            navController.navigate(route) {
                popUpTo(Routes.IDENTIFICATION)
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.IDENTIFICATION
    ) {
        composable(Routes.IDENTIFICATION) {
            IdentificationScreen(
                isProcessing = uiState.isProcessing,
                message = uiState.message,
                biometrics = biometrics,
                onLogIn = { identifier, password, newKey ->
                    pendingKey = newKey
                    viewModel.logIn(identifier, password, newKey?.publicKey)
                },
                onLogInBiometrically = viewModel::logInBiometrically
            )
        }

        composable(Routes.REQUEST) {
            BackHandler { viewModel.returnToIdle() }
            RequestScreen(
                selectedDoor = uiState.selectedDoor,
                presence = uiState.presence,
                message = uiState.message,
                canRequestAccess = uiState.canRequestAccess,
                isProcessing = uiState.isProcessing,
                onSelectDoor = viewModel::selectDoor,
                onRequestAccess = viewModel::requestAccess,
                onReturnToIdle = viewModel::returnToIdle
            )
        }

        composable(Routes.RESULT) {
            // While the system is processing, Back does nothing: the request is already sent.
            BackHandler { if (!uiState.isProcessing) viewModel.returnToIdle() }
            ResultScreen(
                finalResult = uiState.finalResult,
                message = uiState.message,
                isProcessing = uiState.isProcessing,
                canRetryStatus = uiState.canRetryStatus,
                onCheckStatus = viewModel::retryRequestStatus,
                onReturnToIdle = viewModel::returnToIdle
            )
        }
    }
}

private fun AccessScreen.route(): String = when (this) {
    AccessScreen.IDENTIFICATION -> Routes.IDENTIFICATION
    AccessScreen.REQUEST -> Routes.REQUEST
    AccessScreen.RESULT -> Routes.RESULT
}
