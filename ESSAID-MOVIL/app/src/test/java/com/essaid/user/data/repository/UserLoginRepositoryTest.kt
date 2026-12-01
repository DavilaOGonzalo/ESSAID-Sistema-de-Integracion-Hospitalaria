package com.essaid.user.data.repository

import com.essaid.user.data.remote.MedicalPasswordDataSource
import com.essaid.user.data.remote.UserLoginDataSource
import com.essaid.user.domain.model.AuthenticatedUser
import com.essaid.user.domain.model.AuthSession
import com.essaid.user.domain.model.LoginOutcome
import com.essaid.user.domain.model.MedicalPasswordChangeRequest
import com.essaid.user.domain.model.MedicalPasswordOutcome
import com.essaid.user.domain.model.TemporaryPasswordChangeOutcome
import com.essaid.user.domain.model.UserLoginRequest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class UserLoginRepositoryTest {
    @Test
    fun `stores session on successful login`() = runTest {
        val session = AuthSession(
            token = "token-123",
            user = AuthenticatedUser(email = "test@tecsup.edu.pe")
        )
        val dataSource = FakeDataSource(LoginOutcome.Success(session))
        val repository = DefaultUserLoginRepository(dataSource)

        assertNull(repository.currentSession.value)

        val result = repository.login(UserLoginRequest("test@tecsup.edu.pe", "password123"))

        assert(result is LoginOutcome.Success)
        assertNotNull(repository.currentSession.value)
        assertEquals("token-123", repository.currentSession.value?.token)

        repository.logout()
        assertNull(repository.currentSession.value)
    }

    @Test
    fun `catches IOException and returns NetworkError`() = runTest {
        val dataSource = FakeDataSource(null, throwIo = true)
        val repository = DefaultUserLoginRepository(dataSource)

        val result = repository.login(UserLoginRequest("test@tecsup.edu.pe", "password123"))

        assert(result is LoginOutcome.NetworkError)
    }

    @Test
    fun `rejects doctor account when patient space is selected and does not store session`() = runTest {
        val session = AuthSession("doctor-token", AuthenticatedUser(email = "doctor@example.test", role = "medico"))
        val repository = DefaultUserLoginRepository(FakeDataSource(LoginOutcome.Success(session)))

        val result = repository.login(UserLoginRequest("doctor@example.test", "password"), expectedRole = "paciente")

        assert(result is LoginOutcome.RoleMismatch)
        assertNull(repository.currentSession.value)
    }

    @Test
    fun `rejects patient account when doctor space is selected and does not store session`() = runTest {
        val session = AuthSession("patient-token", AuthenticatedUser(email = "patient@example.test", role = "paciente"))
        val repository = DefaultUserLoginRepository(FakeDataSource(LoginOutcome.Success(session)))

        val result = repository.login(UserLoginRequest("patient@example.test", "password"), expectedRole = "medico")

        assert(result is LoginOutcome.RoleMismatch)
        assertNull(repository.currentSession.value)
    }

    @Test
    fun `successful rotation signs in with the new password and stores the session`() = runTest {
        val session = AuthSession(
            token = "new-access",
            refreshToken = "new-refresh",
            user = AuthenticatedUser(email = "doctor@example.test", role = "medico"),
        )
        val login = FakeDataSource(LoginOutcome.Success(session))
        val password = FakeMedicalDataSource(MedicalPasswordOutcome.Success)
        val repository = DefaultUserLoginRepository(
            dataSource = login,
            medicalPasswordDataSource = password,
        )

        val outcome = repository.changeTemporaryPassword(
            MedicalPasswordChangeRequest("doctor@example.test", "Temporal-2026!", "NuevaClave-2026!"),
        )

        assert(outcome is TemporaryPasswordChangeOutcome.Success)
        assertEquals("new-access", repository.currentSession.value?.token)
        assertEquals("doctor@example.test", login.lastRequest?.email)
        assertEquals("NuevaClave-2026!", login.lastRequest?.password)
        assertEquals("Temporal-2026!", password.lastRequest?.temporaryPassword)
    }

    @Test
    fun `rotation without automatic login asks the user to sign in manually`() = runTest {
        val login = FakeDataSource(LoginOutcome.InvalidCredentials())
        val password = FakeMedicalDataSource(MedicalPasswordOutcome.Success)
        val repository = DefaultUserLoginRepository(
            dataSource = login,
            medicalPasswordDataSource = password,
        )

        val outcome = repository.changeTemporaryPassword(
            MedicalPasswordChangeRequest("doctor@example.test", "Temporal-2026!", "NuevaClave-2026!"),
        )

        assert(outcome is TemporaryPasswordChangeOutcome.Changed)
        assertNull(repository.currentSession.value)
    }

    @Test
    fun `invalid temporary password is not treated as a network error`() = runTest {
        val repository = DefaultUserLoginRepository(
            dataSource = FakeDataSource(LoginOutcome.Success(AuthSession("t", AuthenticatedUser(email = "e")))),
            medicalPasswordDataSource = FakeMedicalDataSource(MedicalPasswordOutcome.InvalidCredentials),
        )

        val outcome = repository.changeTemporaryPassword(
            MedicalPasswordChangeRequest("doctor@example.test", "incorrecta", "NuevaClave-2026!"),
        )

        assert(outcome is TemporaryPasswordChangeOutcome.InvalidCredentials)
        assertNull(repository.currentSession.value)
    }

    private class FakeMedicalDataSource(
        private val outcome: MedicalPasswordOutcome,
    ) : MedicalPasswordDataSource {
        var lastRequest: MedicalPasswordChangeRequest? = null

        override suspend fun changePassword(request: MedicalPasswordChangeRequest): MedicalPasswordOutcome {
            lastRequest = request
            return outcome
        }
    }

    private class FakeDataSource(
        private val outcome: LoginOutcome?,
        private val throwIo: Boolean = false,
    ) : UserLoginDataSource {
        var lastRequest: UserLoginRequest? = null

        override suspend fun login(request: UserLoginRequest): LoginOutcome {
            if (throwIo) throw IOException("Network down")
            lastRequest = request
            return outcome ?: LoginOutcome.ServerError()
        }
    }
}
