package com.essaid.user

import android.os.Bundle
import android.net.Uri
import android.content.Intent
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.graphics.toColorInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.essaid.user.data.remote.DjangoKeycloakIdentityHttpClient
import com.essaid.user.di.AppContainer
import com.essaid.user.domain.model.AuthSession
import com.essaid.user.presentation.home.HomeRole
import com.essaid.user.presentation.home.HomeScreen
import com.essaid.user.presentation.login.LoginScreen
import com.essaid.user.presentation.login.LoginViewModel
import com.essaid.user.presentation.registration.RegisterScreen
import com.essaid.user.presentation.registration.RegisterViewModel
import com.essaid.user.ui.theme.EssAidTheme
import kotlinx.coroutines.launch
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    private var authorizationService: AuthorizationService? = null
    private var pendingAuthorizationRequest: AuthorizationRequest? = null
    private var keycloakSessionHandler: ((AuthSession) -> Unit)? = null

    private val keycloakLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val response = AuthorizationResponse.fromIntent(result.data ?: Intent())
        val exception = AuthorizationException.fromIntent(result.data)
        if (exception != null || response == null) {
            showAuthError("No se completó el inicio de sesión centralizado.")
            return@registerForActivityResult
        }
        if (response.state.isNullOrBlank() || response.state != pendingAuthorizationRequest?.state) {
            showAuthError("La respuesta de autenticación no coincide con la solicitud.")
            return@registerForActivityResult
        }
        authorizationService?.performTokenRequest(response.createTokenExchangeRequest()) { tokenResponse, tokenException ->
            val accessToken = tokenResponse?.accessToken
            if (tokenException != null || accessToken.isNullOrBlank()) {
                showAuthError("No se pudo obtener el token de acceso de ESSAID.")
                return@performTokenRequest
            }
            lifecycleScope.launch {
                try {
                    val user = DjangoKeycloakIdentityHttpClient(BuildConfig.ESSAID_API_BASE_URL).identity(accessToken)
                    keycloakSessionHandler?.invoke(AuthSession(accessToken, user))
                } catch (_: Exception) {
                    showAuthError("La identidad no está vinculada a una cuenta ESSAID activa.")
                }
            }
        }
    }

    private val registerViewModel: RegisterViewModel by viewModels {
        RegisterViewModel.Factory(AppContainer.registrationRepository)
    }

    private val loginViewModel: LoginViewModel by viewModels {
        LoginViewModel.Factory(AppContainer.loginRepository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storedSession = com.essaid.user.data.remote.SessionVault.initialize(applicationContext)
        val repository = AppContainer.loginRepository
        storedSession?.let(repository::acceptSession)
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            while (true) {
                kotlinx.coroutines.delay(60_000)
                repository.currentSession.value?.let { com.essaid.user.data.remote.SessionVault.validToken(it.token) }
            }
        }
        authorizationService = AuthorizationService(this)
        enableEdgeToEdge()
        window.decorView.setBackgroundColor("#F8F6F2".toColorInt())
        setContent {
            EssAidTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val session by AppContainer.loginRepository.currentSession.collectAsStateWithLifecycle()
                    var currentScreen by remember { mutableStateOf("login") }
                    var selectedRole by remember { mutableStateOf(session?.let { HomeRole.from(it.user.role) } ?: HomeRole.Patient) }
                    val authenticatedRole = session?.let { HomeRole.from(it.user.role) }

                    when {
                        session != null &&
                            authenticatedRole == selectedRole && authenticatedRole != HomeRole.Unsupported -> {
                            HomeScreen(
                                session = session!!,
                                onLogout = {
                                    lifecycleScope.launch {
                                        loginViewModel.logout()
                                    }
                                    currentScreen = "login"
                                }
                            )
                        }
                        currentScreen == "register" -> {
                            RegisterScreen(
                                viewModel = registerViewModel,
                                onNavigateBack = { currentScreen = "login" },
                            )
                        }
                        else -> {
                            LoginScreen(
                                viewModel = loginViewModel,
                                selectedRole = selectedRole,
                                roleMismatch = session != null && authenticatedRole != selectedRole,
                                onRoleSelected = { role ->
                                    selectedRole = role
                                },
                                onNavigateToRegister = { currentScreen = "register" },
                                onKeycloakLogin = { expectedRole ->
                                    keycloakSessionHandler = { authSession ->
                                        if (HomeRole.from(authSession.user.role) == expectedRole) {
                                            AppContainer.loginRepository.acceptSession(authSession)
                                        } else {
                                            loginViewModel.showRoleMismatch(if (expectedRole == HomeRole.Doctor) "medico" else "paciente")
                                        }
                                    }
                                    startKeycloakLogin()
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        authorizationService?.dispose()
        authorizationService = null
        super.onDestroy()
    }

    private fun startKeycloakLogin() {
        val issuer = BuildConfig.ESSAID_KEYCLOAK_ISSUER.trim()
        val clientId = BuildConfig.ESSAID_KEYCLOAK_CLIENT_ID.trim()
        val redirectUri = BuildConfig.ESSAID_KEYCLOAK_REDIRECT_URI.trim()

        val missing = mutableListOf<String>()
        if (issuer.isBlank()) missing.add("essaid.keycloakIssuer")
        if (clientId.isBlank()) missing.add("essaid.keycloakClientId")
        if (redirectUri.isBlank()) missing.add("essaid.keycloakRedirectUri")

        if (missing.isNotEmpty()) {
            val detail = if (missing.size == 1) {
                "Falta la configuración de ${missing[0]} en Gradle"
            } else {
                "Faltan configuraciones: ${missing.joinToString(", ")} en Gradle"
            }
            showAuthError(detail)
            return
        }

        AuthorizationServiceConfiguration.fetchFromIssuer(Uri.parse(issuer)) { configuration, exception ->
            if (exception != null || configuration == null) {
                showAuthError("No se pudo conectar con el proveedor de identidad ESSAID. Verifica la red y la URL del emisor.")
                return@fetchFromIssuer
            }
            val request = AuthorizationRequest.Builder(
                configuration,
                clientId,
                ResponseTypeValues.CODE,
                Uri.parse(redirectUri),
            ).setScope("openid profile email").build()
            pendingAuthorizationRequest = request
            val service = authorizationService ?: return@fetchFromIssuer
            keycloakLauncher.launch(service.getAuthorizationRequestIntent(request))
        }
    }

    private fun showAuthError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
