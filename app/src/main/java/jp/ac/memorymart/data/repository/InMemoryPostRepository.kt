package jp.ac.memorymart.data.repository

import java.io.File
import jp.ac.memorymart.data.memory.UserMemory
import jp.ac.memorymart.data.model.MarketPost
import jp.ac.memorymart.data.model.Seller
import jp.ac.memorymart.data.sample.SampleComments
import jp.ac.memorymart.data.sample.SamplePosts
import jp.ac.memorymart.domain.MAX_POST_PHOTOS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

class InMemoryPostRepository(
    memoryRepository: MemoryRepository = SampleMemoryRepository,
    nowMillis: Long = System.currentTimeMillis(),
    seedMyPosts: Boolean = false,
) : PostRepository {
    override val currentSeller get() = state.value.me

    private val state = MutableStateFlow(createFeed(memoryRepository, nowMillis, seedMyPosts))
    private val photoOwnership = Any()
    override val feed = state.asStateFlow()
    internal val comments: CommentRepository = InMemoryCommentRepository(state)

    internal fun updateCurrentSeller(seller: Seller) {
        state.update { current ->
            if (current.me == seller) return@update current
            current.copy(
                me = seller,
                posts = current.posts.map { it.withCurrentSeller(seller) },
                commentsByPost = current.commentsByPost.mapValues { (_, comments) ->
                    comments.map { if (it.author.id == seller.id) it.copy(author = seller) else it }
                },
            )
        }
    }

    /**
     * Replaces every post that came from the server (ids from [isRemote]) with [remote].
     * Likes and comments made in this session stay with posts that are still on the server.
     */
    internal fun replaceRemotePosts(remote: List<Pair<MarketPost, UserMemory>>, isRemote: (String) -> Boolean) {
        synchronized(photoOwnership) {
            val previous = state.getAndUpdate { current ->
                val incoming = remote.filter { (post, _) -> current.posts.none { it.id == post.id && !isRemote(it.id) } }
                val ids = incoming.map { it.first.id }.toSet()
                val gone = current.posts.map { it.id }.filter { isRemote(it) && it !in ids }.toSet()
                val added = incoming.map { (post, _) ->
                    val old = current.posts.firstOrNull { it.id == post.id }
                    post.withCurrentSeller(current.me).copy(
                        likeCount = old?.likeCount ?: post.likeCount,
                        commentCount = current.commentsByPost[post.id].orEmpty().size,
                        thumbnail = post.thumbnail ?: old?.thumbnail,
                    )
                }
                current.copy(
                    posts = (current.posts.filterNot { isRemote(it.id) } + added).sortedByDescending { it.postedAtMillis },
                    likedIds = current.likedIds - gone,
                    commentsByPost = current.commentsByPost - gone,
                    recordsByPost = current.recordsByPost.filterKeys { !isRemote(it) } +
                        incoming.associate { (post, record) -> post.id to record },
                    refreshVersion = current.refreshVersion + 1,
                )
            }
            val retained = state.value.posts.flatMap { it.localPhotoFiles() }.toSet()
            previous.posts.filter { isRemote(it.id) }.flatMap { it.localPhotoFiles() }
                .filterNot { it in retained }.forEach { it.delete() }
        }
    }

    /** Adds server posts that are not in the feed yet (for example, found by searchMemories). */
    internal fun addRemotePosts(remote: List<Pair<MarketPost, UserMemory>>) {
        state.update { current ->
            val fresh = remote.filter { (post, _) -> current.posts.none { it.id == post.id } }
            if (fresh.isEmpty()) return@update current
            current.copy(
                posts = (current.posts + fresh.map { it.first.withCurrentSeller(current.me) })
                    .sortedByDescending { it.postedAtMillis },
                recordsByPost = current.recordsByPost + fresh.associate { (post, record) -> post.id to record },
            )
        }
    }

    override fun getPost(id: String): MarketPost? = state.value.posts.firstOrNull { it.id == id }

    override fun addPost(post: MarketPost, record: UserMemory): Boolean = synchronized(photoOwnership) {
        if (post.seller.id != currentSeller.id || post.id != record.id || post.isSoldOut ||
            post.memory.photos.size > MAX_POST_PHOTOS
        ) return@synchronized false
        val previous = state.getAndUpdate { current ->
            if (current.posts.any { it.id == post.id }) current
            else current.copy(
                posts = (listOf(post.withCurrentSeller(current.me)) + current.posts).sortedByDescending { it.postedAtMillis },
                recordsByPost = current.recordsByPost + (post.id to record),
            )
        }
        previous.posts.none { it.id == post.id }
    }

    override suspend fun deletePost(id: String): Boolean = withContext(Dispatchers.IO + NonCancellable) {
        synchronized(photoOwnership) {
            val previous = state.getAndUpdate { current ->
                if (current.posts.none { it.id == id && it.seller.id == current.me.id }) current
                else current.copy(
                    posts = current.posts.filterNot { it.id == id },
                    likedIds = current.likedIds - id,
                    commentsByPost = current.commentsByPost - id,
                    recordsByPost = current.recordsByPost - id,
                )
            }
            val deleted = previous.posts.firstOrNull { it.id == id && it.seller.id == previous.me.id }
                ?: return@synchronized false
            val retained = state.value.posts.flatMap { it.localPhotoFiles() }.toSet()
            deleted.localPhotoFiles().filterNot { it in retained }.forEach { it.delete() }
            true
        }
    }

    private fun MarketPost.localPhotoFiles(): Set<File> =
        (memory.photos + listOfNotNull(thumbnail)).mapNotNull { it.localFile }.toSet()

    override fun toggleLike(postId: String) {
        state.update { current ->
            if (current.posts.none { it.id == postId }) return@update current
            val wasLiked = postId in current.likedIds
            current.copy(
                posts = current.posts.map { post ->
                    if (post.id == postId) {
                        post.copy(likeCount = post.likeCount + if (wasLiked) -1 else 1)
                    } else {
                        post
                    }
                },
                likedIds = if (wasLiked) current.likedIds - postId else current.likedIds + postId,
            )
        }
    }

    override suspend fun refresh() {
        delay(600)
        state.update { it.copy(refreshVersion = it.refreshVersion + 1) }
    }

    private fun createFeed(memoryRepository: MemoryRepository, nowMillis: Long, seedMyPosts: Boolean): PostFeed {
        val posts = SamplePosts.create(memoryRepository, nowMillis).sortedByDescending { it.postedAtMillis }
        val demos = if (seedMyPosts) SamplePosts.createMine(nowMillis) else emptyList()
        val demoPosts = demos.map { it.first }
        val comments = SampleComments.create(posts, nowMillis) + SampleComments.createForMine(demoPosts, nowMillis)
        return PostFeed(
            posts = (posts + demoPosts).sortedByDescending { it.postedAtMillis }
                .map { it.copy(commentCount = comments[it.id].orEmpty().size) },
            commentsByPost = comments,
            recordsByPost = demos.associate { (post, record) -> post.id to record },
        )
    }

    private fun MarketPost.withCurrentSeller(seller: Seller): MarketPost =
        if (this.seller.id == seller.id) {
            copy(seller = seller, memory = memory.copy(recorderProfile = seller.displayName))
        } else {
            this
        }
}
