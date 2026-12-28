package app.gameport.feature.auth

import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.lifecycle.ViewModelStore
import app.gameport.core.model.AuthState
import app.gameport.core.model.SignInProblem
import app.gameport.core.model.SteamAccount
import app.gameport.core.settings.UserSettings
import app.gameport.core.steam.SteamAuthRepository
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {
    private val state = MutableStateFlow<AuthState>(AuthState.SignedOut)
    private val calls = mutableListOf<String>()
    private lateinit var settings: UserSettings
    private lateinit var model: AuthViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val repository = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SteamAuthRepository::class.java)) { _, method, args ->
            if (method.name == "getAuthState") state else Unit.also { calls += method.name + args.orEmpty().filterIsInstance<String>() }
        } as SteamAuthRepository
        settings = UserSettings(object : ContextWrapper(null) {
            override fun getSharedPreferences(name: String?, mode: Int) = preferences()
        })
        model = AuthViewModel(repository, settings)
        model.form.open = true
        model.form.name = "account"
        model.form.password = "password"
    }

    /** Preferences with nothing in them, that forget what they are given. */
    private fun preferences(): SharedPreferences {
        lateinit var editor: SharedPreferences.Editor
        editor = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { _, method, _ -> if (method.name == "apply") null else editor } as SharedPreferences.Editor
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args -> if (method.name == "edit") editor else args[1] } as SharedPreferences
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `what was typed is sent, and is still there after an ordinary failure`() {
        model.onPasswordSignIn()
        assertEquals(listOf("beginCredentialsSignIn[account, password]"), calls)
        for (problem in SignInProblem.entries - SignInProblem.TOO_MANY_ATTEMPTS + null) state.value = AuthState.Failed(null, problem)
        assertEquals("password", model.form.password)
    }

    @Test
    fun `going on without an account asks nothing of Steam`() {
        model.onContinueWithoutAccount()
        assertTrue(settings.useWithoutSteam.value)
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun `the password is forgotten on cancel, and the name is not`() {
        model.onCancelClicked()
        assertEquals("", model.form.password)
        assertEquals("account", model.form.name)
        assertTrue(model.form.open)
        assertEquals(listOf("cancelSignIn[]"), calls)
    }

    @Test
    fun `the password is forgotten after too many attempts`() {
        state.value = AuthState.Failed(null, SignInProblem.TOO_MANY_ATTEMPTS)
        assertEquals("", model.form.password)
    }

    @Test
    fun `the password is forgotten once signed in`() {
        state.value = AuthState.SignedIn(SteamAccount(1, "name"))
        assertEquals("", model.form.password)
    }

    @Test
    fun `the password is forgotten when the page is left, by Back, by the QR code or for good`() {
        model.form.close()
        assertEquals("", model.form.password)
        model.form.password = "password"
        model.onSignInClicked()
        assertEquals("", model.form.password)
        model.form.password = "password"
        ViewModelStore().apply { put("auth", model) }.clear()
        assertEquals("", model.form.password)
    }
}
