package com.essaid.user.data.repository

import com.essaid.user.BuildConfig
import com.essaid.user.data.remote.MedicalPasswordDataSource
import com.essaid.user.data.remote.UserLoginDataSource
import com.essaid.user.domain.model.AuthSession
import com.essaid.user.domain.model.LoginOutcome
import com.essaid.user.domain.model.MedicalPasswordChangeRequest
import com.essaid.user.domain.model.MedicalPasswordOutcome
import com.essaid.user.domain.model.TemporaryPasswordChangeOutcome
import com.essaid.user.domain.model.UserLoginRequest
import java.net.URL
import java.net.URLEncoder
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import com.essaid.user.data.remote.SessionVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

interface UserLoginRepository {
    val currentSession: StateFlow<AuthSession?>
    suspend fun login(request: UserLoginRequest, expectedRole: String? = null): LoginOutcome
    suspend fun changeTemporaryPassword(request: MedicalPasswordChangeRequest): TemporaryPasswordChangeOutcome
    fun acceptSession(session: AuthSession) = Unit
    /** Cierra sesión completa: revoca en Keycloak (si está configurado), limpia SessionVault y la sesión local. */
    suspend fun logout()
}

private object UnavailableMedicalPasswordDataSource : MedicalPasswordDataSource {
    override suspend fun changePassword(request: MedicalPasswordChangeRequest): MedicalPasswordOutcome =
        MedicalPasswordOutcome.ServerError()
}

class DefaultUserLoginRepository(
    private val dataSource: UserLoginDataSource,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val medicalPasswordDataSource: MedicalPasswordDataSource = UnavailableMedicalPasswordDataSource,
) : UserLoginRepository {
    private val _currentSession = MutableStateFlow<AuthSession?>(null)
    override val currentSession: StateFlow<AuthSession?> = _currentSession.asStateFlow()
    init { SessionVault.onSessionChanged = { _currentSession.value = it } }

    override suspend fun login(request: UserLoginRequest, expectedRole: String?): LoginOutcome =
        withContext(ioDispatcher) {
            try {
                val outcome = dataSource.login(request)
                if (outcome is LoginOutcome.Success) {
                    if (expectedRole != null && normalizeRole(outcome.session.user.role) != normalizeRole(expectedRole)) {
                        return@withContext LoginOutcome.RoleMismatch()
                    }
                    acceptSession(outcome.session)
                }
                outcome
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                LoginOutcome.NetworkError()
            } catch (_: Exception) {
                LoginOutcome.ServerError()
            }
        }

    override suspend fun changeTemporaryPassword(
        request: MedicalPasswordChangeRequest,
    ): TemporaryPasswordChangeOutcome = withContext(ioDispatcher) {
        val outcome = try {
            medicalPasswordDataSource.changePassword(request)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            MedicalPasswordOutcome.NetworkError
        } catch (_: Exception) {
            MedicalPasswordOutcome.ServerError()
        }

        when (outcome) {
            MedicalPasswordOutcome.Success -> {
                // Django already cleared the rotation flag. Sign in with the new credential so the
                // doctor lands in the app with a real SimpleJWT session instead of a dead end.
                when (val login = login(UserLoginRequest(request.email.trim(), request.newPassword))) {
                    is LoginOutcome.Success -> TemporaryPasswordChangeOutcome.Success(login.session)
                    else -> TemporaryPasswordChangeOutcome.Changed(
                        "Contraseña actualizada. Inicia sesión con tu nueva contraseña.",
                    )
                }
            }
            MedicalPasswordOutcome.InvalidCredentials -> TemporaryPasswordChangeOutcome.InvalidCredentials(
                "La contraseña temporal no es válida. Verifícala con el administrador.",
            )
            MedicalPasswordOutcome.NotPending -> TemporaryPasswordChangeOutcome.NotPending(
                "No hay una contraseña temporal pendiente. Inicia sesión con tu contraseña actual.",
            )
            MedicalPasswordOutcome.TooManyAttempts -> TemporaryPasswordChangeOutcome.TooManyAttempts(
                "Demasiados intentos. Espera un minuto antes de volver a intentarlo.",
            )
            MedicalPasswordOutcome.NetworkError -> TemporaryPasswordChangeOutcome.NetworkError(
                "No se pudo conectar con EssAid. Revisa tu conexión.",
            )
            is MedicalPasswordOutcome.ValidationError -> TemporaryPasswordChangeOutcome.ValidationError(
                outcome.message,
            )
            is MedicalPasswordOutcome.ServerError -> TemporaryPasswordChangeOutcome.ServerError(
                message = "No se pudo actualizar la contraseña. Inténtalo más tarde.",
                statusCode = outcome.statusCode,
            )
        }
    }

override suspend fun logout() {
        // 1. Limpiar almacenamiento local primero (SessionVault y sesión activa)
        val current = _currentSession.value
        SessionVault.save(null)
        _currentSession.value = null

        // 2. Intentar revocar en Keycloak vía End Session Endpoint (HTTP sincrónico simple)
        val issuer = BuildConfig.ESSAID_KEYCLOAK_ISSUER
        val redirectUri = BuildConfig.ESSAID_KEYCLOAK_REDIRECT_URI
        if (issuer != null && issuer.isNotBlank() && redirectUri != null && redirectUri.isNotBlank()) {
            try {
                val encodedRedirect = URLEncoder.encode(redirectUri, java.nio.charset.StandardCharsets.UTF_8.name())
                val finalLogoutUrl = "$issuer/protocol/openid-connect/logout?redirect_uri=$encodedRedirect"
                val url = URL(finalLogoutUrl)
                val connection = url.openConnection() as java.net.HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 5_000
                connection.readTimeout = 5_000
                connection.responseCode
                connection.disconnect()
            } catch (_: Exception) {
                // Error silencioso: la limpieza local ya se completó
            }
        }
    }

    override fun acceptSession(session: AuthSession) {
        SessionVault.save(session)
        _currentSession.value = session
    }

    private fun normalizeRole(role: String?): String = when (role?.trim()?.lowercase()) {
        "paciente", "patient" -> "paciente"
        "medico", "doctor" -> "medico"
        else -> ""
    }
}
