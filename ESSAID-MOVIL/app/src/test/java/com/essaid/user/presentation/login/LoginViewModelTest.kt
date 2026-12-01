package com.essaid.user.presentation.login

import com.essaid.user.data.repository.UserLoginRepository
import com.essaid.user.domain.model.AuthenticatedUser
import com.essaid.user.domain.model.AuthSession
import com.essaid.user.domain.model.LoginField
import com.essaid.user.domain.model.LoginOutcome
import com.essaid.user.domain.model.MedicalPasswordChangeRequest
import com.essaid.user.domain.model.PasswordChangeField
import com.essaid.user.domain.model.TemporaryPasswordChangeOutcome
import com.essaid.user.domain.model.UserLoginRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `shows local validation errors without calling repository`() {
        val repository = RecordingRepository(LoginOutcome.Success(AuthSession("t", AuthenticatedUser(email = "e"))))
        val viewModel = LoginViewModel(repository)

        viewModel.submit("paciente")

        assertEquals(LoginStatus.ValidationError, viewModel.uiState.value.status)
        assertFalse(repository.called)
        assertEquals(
            "Ingresa tu correo electrónico.",
            viewModel.uiState.value.errorFor(LoginField.Email),
        )
    }

    @Test
    fun `emits loading and success while clearing password`() = runTest {
        val repository = RecordingRepository(
            LoginOutcome.Success(AuthSession("token-abc", AuthenticatedUser(email = "test@tecsup.edu.pe")))
        )
        val viewModel = LoginViewModel(repository)
        viewModel.onEmailChanged("test@tecsup.edu.pe")
        viewModel.onPasswordChanged("ClaveSegura2026!")

        viewModel.submit("paciente")

        assertEquals(LoginStatus.Loading, viewModel.uiState.value.status)
        advanceUntilIdle()

        assertEquals(LoginStatus.Success, viewModel.uiState.value.status)
        assertEquals("", viewModel.uiState.value.form.password)
        assertEquals("test@tecsup.edu.pe", repository.received?.email)
        assertEquals("ClaveSegura2026!", repository.received?.password)
    }

    @Test
    fun `handles invalid credentials outcome`() = runTest {
        val repository = RecordingRepository(LoginOutcome.InvalidCredentials())
        val viewModel = LoginViewModel(repository)
        viewModel.onEmailChanged("test@tecsup.edu.pe")
        viewModel.onPasswordChanged("WrongPassword")

        viewModel.submit("paciente")
        advanceUntilIdle()

        assertEquals(LoginStatus.InvalidCredentials, viewModel.uiState.value.status)
    }

    @Test
    fun `handles inactive account outcome`() = runTest {
        val repository = RecordingRepository(LoginOutcome.InactiveAccount())
        val viewModel = LoginViewModel(repository)
        viewModel.onEmailChanged("test@tecsup.edu.pe")
        viewModel.onPasswordChanged("Inactivo123!")

        viewModel.submit("paciente")
        advanceUntilIdle()

        assertEquals(LoginStatus.InactiveAccount, viewModel.uiState.value.status)
    }

    @Test
    fun `mandatory rotation is surfaced instead of a generic login error`() = runTest {
        val repository = RecordingRepository(
            LoginOutcome.PasswordChangeRequired(
                email = "medico.temporal@tecsup.edu.pe",
                temporaryPassword = "Temporal-2026!",
            )
        )
        val viewModel = LoginViewModel(repository)
        viewModel.onEmailChanged("medico.temporal@tecsup.edu.pe")
        viewModel.onPasswordChanged("Temporal-2026!")

        viewModel.submit("paciente")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(LoginStatus.PasswordChangeRequired, state.status)
        assertNull(state.message)
        assertEquals("", state.form.password)
        assertNotNull(state.passwordChange)
        assertEquals("medico.temporal@tecsup.edu.pe", state.passwordChange?.form?.email)
        assertEquals("Temporal-2026!", state.passwordChange?.form?.temporaryPassword)
    }

    @Test
    fun `rejects mismatched confirmation without calling the backend`() = runTest {
        val repository = RecordingRepository(passwordChange = TemporaryPasswordChangeOutcome.Changed("ok"))
        val viewModel = LoginViewModel(repository)
        openRotationDialog(viewModel, repository)

        viewModel.onNewPasswordChanged("NuevaClave-2026!")
        viewModel.onConfirmPasswordChanged("OtraClave-2026!")
        viewModel.submitTemporaryPasswordChange()
        advanceUntilIdle()

        assertEquals(
            "Las contraseñas no coinciden.",
            viewModel.uiState.value.passwordChange?.errorFor(PasswordChangeField.ConfirmPassword),
        )
        assertEquals(0, repository.changeCalls)
    }

    @Test
    fun `successful rotation closes the dialog and keeps the new session`() = runTest {
        val session = AuthSession(
            token = "fresh-token",
            refreshToken = "fresh-refresh",
            user = AuthenticatedUser(email = "medico.temporal@tecsup.edu.pe", role = "medico"),
        )
        val repository = RecordingRepository(
            passwordChange = TemporaryPasswordChangeOutcome.Success(session),
        )
        val viewModel = LoginViewModel(repository)
        openRotationDialog(viewModel, repository)

        viewModel.onNewPasswordChanged("NuevaClave-2026!")
        viewModel.onConfirmPasswordChanged("NuevaClave-2026!")
        viewModel.submitTemporaryPasswordChange()
        advanceUntilIdle()

        assertEquals(LoginStatus.Success, viewModel.uiState.value.status)
        assertNull(viewModel.uiState.value.passwordChange)
        assertEquals(session, repository.currentSession.value)
        assertEquals("NuevaClave-2026!", repository.lastChange?.newPassword)
        assertEquals("medico.temporal@tecsup.edu.pe", repository.lastChange?.email)
    }

    private fun TestScope.openRotationDialog(
        viewModel: LoginViewModel,
        repository: RecordingRepository,
    ) {
        repository.loginOutcome = LoginOutcome.PasswordChangeRequired(
            email = "medico.temporal@tecsup.edu.pe",
            temporaryPassword = "Temporal-2026!",
        )
        viewModel.onEmailChanged("medico.temporal@tecsup.edu.pe")
        viewModel.onPasswordChanged("Temporal-2026!")
        viewModel.submit("paciente")
        advanceUntilIdle()
    }

    private class RecordingRepository(
        var loginOutcome: LoginOutcome = LoginOutcome.InvalidCredentials(),
        private val passwordChange: TemporaryPasswordChangeOutcome =
            TemporaryPasswordChangeOutcome.ServerError("sin backend"),
    ) : UserLoginRepository {
        private val _session = MutableStateFlow<AuthSession?>(null)
        override val currentSession: StateFlow<AuthSession?> = _session.asStateFlow()

        var called: Boolean = false
        var received: UserLoginRequest? = null
        var changeCalls: Int = 0
        var lastChange: MedicalPasswordChangeRequest? = null

        override suspend fun login(request: UserLoginRequest, expectedRole: String?): LoginOutcome {
            called = true
            received = request
            if (loginOutcome is LoginOutcome.Success) {
                _session.value = (loginOutcome as LoginOutcome.Success).session
            }
            return loginOutcome
        }

        override suspend fun changeTemporaryPassword(
            request: MedicalPasswordChangeRequest,
        ): TemporaryPasswordChangeOutcome {
            changeCalls += 1
            lastChange = request
            if (passwordChange is TemporaryPasswordChangeOutcome.Success) {
                _session.value = passwordChange.session
            }
            return passwordChange
        }

        override suspend fun logout() {
            _session.value = null
        }
    }
}
