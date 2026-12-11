package jp.ac.memorymart.data.auth

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import jp.ac.memorymart.data.memory.FirestoreUserDirectory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * メールとパスワードで Firebase Authentication に接続する。
 * 登録に成功すると、その場でログイン状態になる。
 * トークン、メールアドレス、パスワードはログに出さない。
 */
class FirebaseAuthRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val users: FirestoreUserDirectory = FirestoreUserDirectory(),
) : AuthRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _currentUser = MutableStateFlow(auth.currentUser.toAuthUserOrGuest())
    override val currentUser: StateFlow<AuthUser?> = _currentUser.asStateFlow()

    private val listener = FirebaseAuth.AuthStateListener { firebase ->
        _currentUser.value = firebase.currentUser.toAuthUserOrGuest()
    }

    init {
        auth.addAuthStateListener(listener)
        auth.currentUser?.takeUnless { it.isAnonymous }?.let(::rememberUser)
    }

    override suspend fun signUp(email: String, password: String, displayName: String): AuthCall {
        AuthInput.checkSignUp(email, password, displayName)?.let { return AuthCall.Failure(it) }
        return runAuth {
            auth.createUserWithEmailAndPassword(email.trim(), password).await()
            val name = displayName.trim()
            if (name.isNotEmpty()) {
                val current = auth.currentUser ?: error("signed in user missing")
                val request = UserProfileChangeRequest.Builder().setDisplayName(name).build()
                current.updateProfile(request).await()
            }
            publish()
            auth.currentUser?.takeUnless { it.isAnonymous }?.let(::rememberUser)
        }
    }

    override suspend fun signIn(email: String, password: String): AuthCall {
        AuthInput.checkSignIn(email, password)?.let { return AuthCall.Failure(it) }
        return runAuth {
            auth.signInWithEmailAndPassword(email.trim(), password).await()
            publish()
            auth.currentUser?.takeUnless { it.isAnonymous }?.let(::rememberUser)
        }
    }

    override suspend fun signOut() {
        auth.signOut()
        publish()
    }

    override suspend fun sendPasswordReset(email: String): AuthCall {
        AuthInput.checkEmail(email)?.let { return AuthCall.Failure(it) }
        return try {
            auth.sendPasswordResetEmail(email.trim()).await()
            AuthCall.Success
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // 未登録かどうかを知らせない。届かなければ、利用者がアドレスを確かめる。
            if (error.authCode() == "ERROR_USER_NOT_FOUND") {
                AuthCall.Success
            } else {
                AuthCall.Failure(AuthMessages.fromCode(error.authCode()))
            }
        }
    }

    private fun publish() {
        _currentUser.value = auth.currentUser.toAuthUserOrGuest()
    }

    private fun rememberUser(user: FirebaseUser) {
        val name = user.displayName?.trim().orEmpty()
        scope.launch {
            runCatching { users.upsert(user.uid, name) }
        }
    }

    private suspend fun runAuth(block: suspend () -> Unit): AuthCall {
        return try {
            block()
            AuthCall.Success
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            AuthCall.Failure(AuthMessages.fromCode(error.authCode()))
        }
    }
}

/** MemoryApi signs guests in anonymously for its token; the app still shows them as guests. */
private fun FirebaseUser?.toAuthUserOrGuest(): AuthUser? = this?.takeUnless { it.isAnonymous }?.toAuthUser()

private fun FirebaseUser.toAuthUser(): AuthUser {
    return AuthUser(
        uid = uid,
        email = email,
        displayName = displayName?.takeIf { it.isNotBlank() },
    )
}

private fun Throwable.authCode(): String? = (this as? FirebaseAuthException)?.errorCode
