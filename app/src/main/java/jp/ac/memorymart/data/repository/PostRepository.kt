package jp.ac.memorymart.data.repository

import jp.ac.memorymart.data.memory.UserMemory
import jp.ac.memorymart.data.model.Comment
import jp.ac.memorymart.data.model.MarketPost
import jp.ac.memorymart.data.model.MemoryCategory
import jp.ac.memorymart.data.model.MemoryPhoto
import jp.ac.memorymart.data.model.PostAudio
import jp.ac.memorymart.data.model.Seller
import jp.ac.memorymart.data.sample.SamplePosts
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

data class PostFeed(
    val posts: List<MarketPost>,
    val likedIds: Set<String> = emptySet(),
    internal val refreshVersion: Long = 0,
    internal val commentsByPost: Map<String, List<Comment>> = emptyMap(),
    internal val recordsByPost: Map<String, UserMemory> = emptyMap(),
    internal val me: Seller = SamplePosts.currentSeller,
)

interface PostRepository {
    val currentSeller: Seller
    val feed: StateFlow<PostFeed>

    fun observePosts(): Flow<List<MarketPost>> = feed.map { it.posts }
    fun getPost(id: String): MarketPost?
    fun getRecord(id: String): UserMemory? = feed.value.recordsByPost[id]
    fun addPost(post: MarketPost, record: UserMemory): Boolean
    fun addPost(post: MarketPost, record: UserMemory, thumbnail: MemoryPhoto? = post.thumbnail): Boolean =
        addPost(post.copy(thumbnail = thumbnail), record)
    /** Adds a post with an attached audio file. Repositories without audio storage ignore it. */
    fun addPostWithAudio(post: MarketPost, record: UserMemory, audio: PostAudio?): Boolean = addPost(post, record)
    suspend fun deletePost(id: String): Boolean
    fun getSeller(id: String): Seller? =
        currentSeller.takeIf { it.id == id } ?: feed.value.posts.firstNotNullOfOrNull { post ->
            post.seller.takeIf { it.id == id }
        }
    fun observeLikedIds(): Flow<Set<String>> = feed.map { it.likedIds }
    fun toggleLike(postId: String)
    suspend fun refresh()

    /**
     * Ids of the server's posts that match [query], or null when there is no server
     * (the search screen then matches every post on the device).
     */
    suspend fun searchServer(query: String, category: MemoryCategory?): Set<String>? = null

    /** True for posts whose search results come from [searchServer]. */
    fun isServerPost(id: String): Boolean = false
}
