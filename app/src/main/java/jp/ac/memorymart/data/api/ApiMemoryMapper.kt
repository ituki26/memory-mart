package jp.ac.memorymart.data.api

import java.io.File
import java.time.Instant
import java.time.ZoneId
import jp.ac.memorymart.data.memory.UserMemory
import jp.ac.memorymart.data.memory.toMemory
import jp.ac.memorymart.data.model.MarketPost
import jp.ac.memorymart.data.model.MemoryCategory
import jp.ac.memorymart.data.model.MemoryPhoto
import jp.ac.memorymart.data.model.Seller
import jp.ac.memorymart.domain.ShelfMotifs
import com.example.memorymart.Category as ApiCategory
import com.example.memorymart.Memory as ApiMemory

/** Market post ids for memories that came from MemoryApi. */
internal object ApiPostIds {
    private const val PREFIX = "api-"
    fun of(memoryId: String) = PREFIX + memoryId
    fun memoryIdOf(postId: String): String? = postId.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)
}

/**
 * Matches the backend's categories (ids such as "cat1") to the four shelves.
 * By name first, then by list order (1st = DRINK … 4th = DELIVERY).
 */
internal class ApiCategoryMap(categories: List<ApiCategory>) {
    private val byId: Map<String, MemoryCategory> = buildMap {
        categories.forEachIndexed { index, category ->
            val shelf = shelfByName(category.name) ?: MemoryCategory.entries.getOrNull(index)
            if (shelf != null) put(category.categoryId, shelf)
        }
    }
    private val firstId = categories.firstOrNull()?.categoryId

    fun shelfOf(categoryId: String?, categoryName: String?): MemoryCategory =
        categoryId?.let(byId::get) ?: shelfByName(categoryName) ?: MemoryCategory.SNACK

    fun idOf(shelf: MemoryCategory): String? =
        byId.entries.firstOrNull { it.value == shelf }?.key ?: firstId

    private fun shelfByName(name: String?): MemoryCategory? {
        val text = name?.trim()?.lowercase().orEmpty()
        if (text.isEmpty()) return null
        return when {
            "飲み物" in text || "drink" in text -> MemoryCategory.DRINK
            "スナック" in text || "snack" in text -> MemoryCategory.SNACK
            "缶詰" in text || "can" in text -> MemoryCategory.CAN
            "お届け" in text || "delivery" in text -> MemoryCategory.DELIVERY
            else -> null
        }
    }
}

internal object ApiMemoryMapper {
    fun toPost(
        memory: ApiMemory,
        categories: ApiCategoryMap,
        me: Seller,
        community: Seller,
        photo: File?,
        audio: File?,
        nowMillis: Long,
    ): Pair<MarketPost, UserMemory> {
        val id = ApiPostIds.of(memory.memoryId)
        val postedAt = memory.createdAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
        val postedAtMillis = postedAt?.toEpochMilli() ?: nowMillis
        val date = Instant.ofEpochMilli(postedAtMillis).atZone(ZoneId.systemDefault())
        val shelf = categories.shelfOf(memory.categoryId, memory.categoryName)
        val motifs = ShelfMotifs.of(shelf)
        val motif = motifs[Math.floorMod(memory.memoryId.hashCode(), motifs.size)].motif
        val seller = if (memory.isMine) me else community
        val year = memory.recordedYear ?: date.year
        val record = UserMemory(
            id = id,
            ownerUid = seller.id,
            category = shelf,
            motif = motif,
            title = memory.title,
            summary = memory.content,
            background = null,
            recordedYear = year,
            recordedMonth = if (memory.recordedYear == null || memory.recordedYear == date.year) date.monthValue else 1,
            place = null,
            companions = null,
            feeling = memory.emotionContext.trim().takeIf { it.isNotEmpty() },
            keywords = emptyList(),
            deliveryTo = null,
            handedOver = null,
            recordNo = "MM-$year-A${memory.memoryId.take(8).uppercase()}",
            createdAtMillis = postedAtMillis,
        )
        val image = photo?.takeIf { it.isFile }?.let { MemoryPhoto(resName = "", caption = memory.title, localFile = it) }
        val post = MarketPost(
            id = id,
            seller = seller,
            memory = record.toMemory().copy(
                recorderProfile = seller.displayName,
                audioCaption = audio?.takeIf { it.isFile }?.let { "" },
                audioUri = audio?.takeIf { it.isFile }?.path,
            ),
            likeCount = 0,
            commentCount = 0,
            postedAtMillis = postedAtMillis,
            thumbnail = image,
        )
        return post to record
    }
}
