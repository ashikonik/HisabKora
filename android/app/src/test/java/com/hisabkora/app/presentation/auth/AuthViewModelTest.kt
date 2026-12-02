package com.hisabkora.app.presentation.auth

import com.hisabkora.app.domain.repo.AuthState
import com.hisabkora.app.domain.repo.SyncError
import com.hisabkora.app.domain.repo.SyncRepository
import com.hisabkora.app.domain.sync.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private lateinit var repo: FakeSyncRepository
    private lateinit var viewModel: AuthViewModel
    private val testDispatcher: TestDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        // ViewModel scope launches on Dispatchers.Main; swap it for the test
        // dispatcher so viewModelScope work is deterministic and advances
        // only under advanceUntilIdle().
        Dispatchers.setMain(testDispatcher)
        repo = FakeSyncRepository()
        viewModel = AuthViewModel(repo)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a successful sign-in emits SignedIn and calls login with a trimmed lowercased email`() = runTest {
        viewModel.onEmailChange("  User@Example.COM  ")
        viewModel.onPasswordChange("supersecret")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals("user@example.com", repo.lastLoginEmail)
        assertEquals("supersecret", repo.lastLoginPassword)
        assertEquals(AuthEvent.SignedIn, viewModel.events.value)
        assertTrue(viewModel.state.value.errors == AuthUiState.Errors.none())
    }

    @Test
    fun `a successful registration calls register with the display name and emits SignedIn`() = runTest {
        viewModel.toggleMode()
        viewModel.onEmailChange("new@example.com")
        viewModel.onPasswordChange("supersecret")
        viewModel.onDisplayNameChange("  Amina  ")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals("new@example.com", repo.lastRegisterEmail)
        assertEquals("Amina", repo.lastRegisterDisplayName)
        assertEquals(AuthEvent.SignedIn, viewModel.events.value)
    }

    @Test
    fun `a blank display name is sent as null rather than an empty string`() = runTest {
        viewModel.toggleMode()
        viewModel.onEmailChange("new@example.com")
        viewModel.onPasswordChange("supersecret")
        viewModel.onDisplayNameChange("   ")
        viewModel.submit()
        advanceUntilIdle()

        assertNull(repo.lastRegisterDisplayName)
    }

    @Test
    fun `EmailTaken surfaces the typed error message`() = runTest {
        repo.failNext = SyncError.EmailTaken()

        viewModel.onEmailChange("taken@example.com")
        viewModel.onPasswordChange("supersecret")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals("That email is already in use", viewModel.state.value.errorMessage)
        assertTrue(
            AuthUiState.Errors.isActive(
                viewModel.state.value.errors,
                AuthUiState.Errors.SUBMIT_FAILED,
            ),
        )
        // A failure is not a sign-in.
        assertNull(viewModel.events.value)
    }

    @Test
    fun `InvalidCredentials surfaces the typed error message`() = runTest {
        repo.failNext = SyncError.InvalidCredentials()

        viewModel.onEmailChange("a@b.com")
        viewModel.onPasswordChange("wrongpassword")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals("Wrong email or password", viewModel.state.value.errorMessage)
    }

    @Test
    fun `an empty email triggers EMAIL_REQUIRED and does not call the repo`() = runTest {
        viewModel.onEmailChange("")
        viewModel.onPasswordChange("supersecret")
        viewModel.submit()

        assertTrue(
            AuthUiState.Errors.isActive(
                viewModel.state.value.errors,
                AuthUiState.Errors.EMAIL_REQUIRED,
            ),
        )
        assertEquals(0, repo.loginCallCount)
        assertEquals(0, repo.registerCallCount)
    }

    @Test
    fun `a malformed email triggers EMAIL_INVALID`() = runTest {
        viewModel.onEmailChange("not-an-email")
        viewModel.onPasswordChange("supersecret")
        viewModel.submit()

        assertTrue(
            AuthUiState.Errors.isActive(
                viewModel.state.value.errors,
                AuthUiState.Errors.EMAIL_INVALID,
            ),
        )
        assertEquals(0, repo.loginCallCount)
    }

    @Test
    fun `an empty password triggers PASSWORD_REQUIRED`() = runTest {
        viewModel.onEmailChange("a@b.com")
        viewModel.onPasswordChange("")
        viewModel.submit()

        assertTrue(
            AuthUiState.Errors.isActive(
                viewModel.state.value.errors,
                AuthUiState.Errors.PASSWORD_REQUIRED,
            ),
        )
        assertEquals(0, repo.loginCallCount)
    }

    @Test
    fun `a short password triggers PASSWORD_TOO_SHORT`() = runTest {
        viewModel.onEmailChange("a@b.com")
        viewModel.onPasswordChange("short")
        viewModel.submit()

        assertTrue(
            AuthUiState.Errors.isActive(
                viewModel.state.value.errors,
                AuthUiState.Errors.PASSWORD_TOO_SHORT,
            ),
        )
        assertEquals(0, repo.loginCallCount)
    }

    @Test
    fun `toggling the mode keeps what the user has typed`() = runTest {
        viewModel.onEmailChange("a@b.com")

        viewModel.toggleMode()
        assertEquals(AuthUiState.Mode.REGISTER, viewModel.state.value.mode)
        assertEquals("a@b.com", viewModel.state.value.email)

        viewModel.toggleMode()
        assertEquals(AuthUiState.Mode.SIGN_IN, viewModel.state.value.mode)
        assertEquals("a@b.com", viewModel.state.value.email)
    }

    @Test
    fun `typing clears the previous error message`() = runTest {
        repo.failNext = SyncError.InvalidCredentials()
        viewModel.onEmailChange("a@b.com")
        viewModel.onPasswordChange("supersecret")
        viewModel.submit()
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.errorMessage)

        viewModel.onEmailChange("a@b.co")
        assertNull(viewModel.state.value.errorMessage)
    }
}

/**
 * A hand-written fake rather than a mocking framework: the interface is
 * small enough that the fake reads more clearly than a mock, and the
 * project's convention is to avoid MockK in unit tests.
 */
private class FakeSyncRepository : SyncRepository {
    var loginCallCount = 0
        private set
    var registerCallCount = 0
        private set
    var lastLoginEmail: String? = null
        private set
    var lastLoginPassword: String? = null
        private set
    var lastRegisterEmail: String? = null
        private set
    var lastRegisterDisplayName: String? = null
        private set

    /** When set, the next login or register fails with this error. */
    var failNext: SyncError? = null

    private val authState = MutableStateFlow<AuthState>(AuthState.SignedOut)

    override suspend fun register(
        email: String,
        password: String,
        displayName: String?,
    ): Result<Unit> {
        registerCallCount++
        lastRegisterEmail = email
        lastRegisterDisplayName = displayName
        val error = failNext
        if (error != null) {
            failNext = null
            return Result.failure(error)
        }
        authState.value = AuthState.SignedIn("u-1", email)
        return Result.success(Unit)
    }

    override suspend fun login(email: String, password: String): Result<Unit> {
        loginCallCount++
        lastLoginEmail = email
        lastLoginPassword = password
        val error = failNext
        if (error != null) {
            failNext = null
            return Result.failure(error)
        }
        authState.value = AuthState.SignedIn("u-1", email)
        return Result.success(Unit)
    }

    override suspend fun signOut(): Result<Unit> {
        authState.value = AuthState.SignedOut
        return Result.success(Unit)
    }

    override fun observeAuthState(): Flow<AuthState> = authState

    override fun observeSyncState(): Flow<SyncState> = flowOf(SyncState())
}
