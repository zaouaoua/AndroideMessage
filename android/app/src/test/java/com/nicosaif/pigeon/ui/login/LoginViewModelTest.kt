package com.nicosaif.pigeon.ui.login

import com.nicosaif.pigeon.MainDispatcherRule
import com.nicosaif.pigeon.data.repository.AuthError
import com.nicosaif.pigeon.data.repository.AuthRepository
import com.nicosaif.pigeon.data.repository.AuthResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private class FakeAuthRepository(
    var savedUrl: String = "http://10.0.2.2:8000",
    var result: AuthResult = AuthResult.Success,
) : AuthRepository {
    data class Call(val kind: String, val url: String, val username: String, val password: String)

    val calls = mutableListOf<Call>()
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun savedServerUrl() = savedUrl

    override suspend fun login(serverUrl: String, username: String, password: String): AuthResult {
        calls += Call("login", serverUrl, username, password)
        gate?.await()
        return result
    }

    override suspend fun register(serverUrl: String, username: String, password: String): AuthResult {
        calls += Call("register", serverUrl, username, password)
        gate?.await()
        return result
    }

    override suspend fun logout() = Unit
}

class LoginViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun viewModel(repo: FakeAuthRepository) = LoginViewModel(repo)

    @Test
    fun `l'URL mémorisée pré-remplit le champ`() = runTest {
        val vm = viewModel(FakeAuthRepository(savedUrl = "http://192.168.1.20:8000"))
        assertEquals("http://192.168.1.20:8000", vm.state.value.serverUrl)
    }

    @Test
    fun `connexion réussie`() = runTest {
        val repo = FakeAuthRepository()
        val vm = viewModel(repo)
        vm.onServerUrlChange("  192.168.1.20:8000/ ")
        vm.onUsernameChange(" alice ")
        vm.onPasswordChange("secret1")
        vm.submit()

        val state = vm.state.value
        assertTrue(state.loggedIn)
        assertFalse(state.isLoading)
        assertNull(state.error)
        assertEquals("", state.password)
        assertEquals(
            FakeAuthRepository.Call("login", "http://192.168.1.20:8000", "alice", "secret1"),
            repo.calls.single(),
        )
    }

    @Test
    fun `identifiants incorrects affichent l'erreur 401`() = runTest {
        val repo = FakeAuthRepository(result = AuthResult.Failure(AuthError.INVALID_CREDENTIALS))
        val vm = viewModel(repo)
        vm.onUsernameChange("alice")
        vm.onPasswordChange("mauvais")
        vm.submit()

        assertEquals(AuthError.INVALID_CREDENTIALS, vm.state.value.error)
        assertFalse(vm.state.value.loggedIn)
    }

    @Test
    fun `inscription avec pseudo déjà pris`() = runTest {
        val repo = FakeAuthRepository(result = AuthResult.Failure(AuthError.USERNAME_TAKEN))
        val vm = viewModel(repo)
        vm.toggleMode()
        vm.onUsernameChange("alice")
        vm.onPasswordChange("secret1")
        vm.submit()

        assertEquals("register", repo.calls.single().kind)
        assertEquals(AuthError.USERNAME_TAKEN, vm.state.value.error)
    }

    @Test
    fun `erreur réseau`() = runTest {
        val vm = viewModel(FakeAuthRepository(result = AuthResult.Failure(AuthError.NETWORK)))
        vm.onUsernameChange("alice")
        vm.onPasswordChange("secret1")
        vm.submit()
        assertEquals(AuthError.NETWORK, vm.state.value.error)
    }

    @Test
    fun `validation locale avant tout appel réseau`() = runTest {
        val repo = FakeAuthRepository()
        val vm = viewModel(repo)

        vm.onServerUrlChange("   ")
        vm.onUsernameChange("alice")
        vm.onPasswordChange("secret1")
        vm.submit()
        assertEquals(AuthError.INVALID_URL, vm.state.value.error)

        vm.onServerUrlChange("http://10.0.2.2:8000")
        vm.toggleMode()
        vm.onUsernameChange("a!")
        vm.submit()
        assertEquals(AuthError.INVALID_USERNAME, vm.state.value.error)

        vm.onUsernameChange("alice")
        vm.onPasswordChange("123")
        vm.submit()
        assertEquals(AuthError.INVALID_PASSWORD, vm.state.value.error)

        assertTrue(repo.calls.isEmpty())
    }

    @Test
    fun `pas de double envoi pendant le chargement`() = runTest {
        val repo = FakeAuthRepository().apply { gate = CompletableDeferred() }
        val vm = viewModel(repo)
        vm.onUsernameChange("alice")
        vm.onPasswordChange("secret1")
        vm.submit()
        assertTrue(vm.state.value.isLoading)
        vm.submit()
        repo.gate!!.complete(Unit)

        assertEquals(1, repo.calls.size)
        assertTrue(vm.state.value.loggedIn)
    }

    @Test
    fun `modifier un champ efface l'erreur`() = runTest {
        val vm = viewModel(FakeAuthRepository(result = AuthResult.Failure(AuthError.INVALID_CREDENTIALS)))
        vm.onUsernameChange("alice")
        vm.onPasswordChange("secret1")
        vm.submit()
        vm.onPasswordChange("secret2")
        assertNull(vm.state.value.error)
    }
}
