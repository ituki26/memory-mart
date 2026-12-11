package jp.ac.memorymart.data

import android.content.Context
import java.io.File
import jp.ac.memorymart.R
import jp.ac.memorymart.data.api.MemoryApi
import jp.ac.memorymart.data.auth.AuthCurrentUserProvider
import jp.ac.memorymart.data.auth.AuthRepository
import jp.ac.memorymart.data.auth.CurrentUserProvider
import jp.ac.memorymart.data.auth.FirebaseAuthRepository
import jp.ac.memorymart.data.auth.UnavailableAuthRepository
import jp.ac.memorymart.data.dialogue.DialogueProvider
import jp.ac.memorymart.data.dialogue.RecordedDialogueProvider
import jp.ac.memorymart.data.dialogue.StaticDialogueProvider
import jp.ac.memorymart.data.memory.FirestoreUserMemoryRepository
import jp.ac.memorymart.data.memory.UnavailableUserMemoryRepository
import jp.ac.memorymart.data.memory.UserMemoryRepository
import jp.ac.memorymart.data.model.Seller
import jp.ac.memorymart.data.repository.ApiPostRepository
import jp.ac.memorymart.data.repository.CommentRepository
import jp.ac.memorymart.data.repository.InMemoryNotificationRepository
import jp.ac.memorymart.data.repository.InMemoryPostRepository
import jp.ac.memorymart.data.repository.InMemorySearchHistoryRepository
import jp.ac.memorymart.data.repository.MemoryRepository
import jp.ac.memorymart.data.repository.NotificationRepository
import jp.ac.memorymart.data.repository.PostRepository
import jp.ac.memorymart.data.repository.SampleMemoryRepository
import jp.ac.memorymart.data.sample.SamplePosts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Hilt は使わない。差し替えはここだけを見る。
 * [install] は setContent より前に、一度だけ呼ぶ。
 */
object AppGraph {
    val repository: MemoryRepository = SampleMemoryRepository

    val dialogueProvider: DialogueProvider = StaticDialogueProvider(repository)

    val recordedDialogue: DialogueProvider = RecordedDialogueProvider()

    private val marketStartedAt by lazy { System.currentTimeMillis() }
    private val marketStore by lazy {
        InMemoryPostRepository(repository, marketStartedAt, MarketSettings.SEED_MY_SAMPLE_POSTS).also { store ->
            store.updateCurrentSeller(currentUser.currentMe)
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
                currentUser.observeMe().collect(store::updateCurrentSeller)
            }
        }
    }
    private val apiPosts by lazy {
        ApiPostRepository(
            local = marketStore,
            photoCacheDir = File(appCacheDir, "api_photos"),
            communitySeller = Seller(id = "api-community", displayName = communityName, bio = ""),
            enabled = { firebaseEnabled && MemoryApi.isSignedIn() },
        ).also { repo ->
            // Load the server's memories at start and whenever the signed-in account changes.
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                auth.currentUser.map { it?.uid }.distinctUntilChanged().collect { repo.sync() }
            }
        }
    }
    val posts: PostRepository get() = apiPosts
    val comments: CommentRepository get() = marketStore.comments
    internal val notifications: NotificationRepository by lazy {
        InMemoryNotificationRepository(marketStartedAt, MarketSettings.SEED_MY_SAMPLE_POSTS)
    }
    internal val searchHistory = InMemorySearchHistoryRepository()
    val marketDialogue: DialogueProvider = RecordedDialogueProvider { id ->
        posts.getRecord(id) ?: SamplePosts.record(id)
    }

    var firebaseEnabled: Boolean = false
        private set

    var auth: AuthRepository = UnavailableAuthRepository()
        private set

    internal var currentUser: CurrentUserProvider =
        AuthCurrentUserProvider(auth, false, SamplePosts.currentSeller.displayName)
        private set

    val userMemories: UserMemoryRepository by lazy {
        if (firebaseEnabled) FirestoreUserMemoryRepository() else UnavailableUserMemoryRepository()
    }

    private var installed = false
    private var appCacheDir = File(System.getProperty("java.io.tmpdir") ?: ".")
    private var communityName = ""

    fun install(context: Context) {
        if (installed) return
        firebaseEnabled = CloudConfig.isFirebaseReady(context)
        if (firebaseEnabled) {
            auth = FirebaseAuthRepository()
        }
        currentUser = AuthCurrentUserProvider(auth, firebaseEnabled, context.getString(R.string.market_comment_me))
        appCacheDir = context.cacheDir
        communityName = context.getString(R.string.market_api_community_seller)
        installed = true
    }
}
