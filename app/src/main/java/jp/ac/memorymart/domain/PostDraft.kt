package jp.ac.memorymart.domain

import java.time.YearMonth
import java.util.UUID
import jp.ac.memorymart.data.memory.UserMemory
import jp.ac.memorymart.data.memory.toMemory
import jp.ac.memorymart.data.model.MarketPost
import jp.ac.memorymart.data.model.MemoryCategory
import jp.ac.memorymart.data.model.MemoryPhoto
import jp.ac.memorymart.data.model.PackageMotif
import jp.ac.memorymart.data.model.PostAudio
import jp.ac.memorymart.data.model.Seller

internal enum class DraftField(val limit: Int, val multiline: Boolean = false) {
    TITLE(20), SUMMARY(200, true), BACKGROUND(140, true), DESTINATION(20),
    LETTER(300, true), PLACE(30), COMPANIONS(30), FEELING(10), KEYWORD(12),
}

internal enum class RequiredDraftItem { SHELF, TITLE, SUMMARY, DESTINATION }

internal const val MAX_POST_PHOTOS = 3
internal const val MAX_POST_KEYWORDS = 4
internal const val FIRST_RECORD_YEAR = 2000

internal enum class PostPhotoTarget { THUMBNAIL, OTHER_PHOTOS }

internal data class PostDraft(
    val currentMonth: YearMonth = YearMonth.now(),
    val recordedMonth: YearMonth = currentMonth,
    val category: MemoryCategory? = null,
    val motif: PackageMotif? = null,
    val fields: Map<DraftField, String> = emptyMap(),
    val keywords: List<String> = emptyList(),
    val handedOver: Boolean = false,
    val photos: List<MemoryPhoto> = emptyList(),
    val processing: Boolean = false,
    val thumbnail: MemoryPhoto? = null,
    /** Sent with the photo through MemoryApi.saveMemory. */
    val audio: PostAudio? = null,
) {
    val missingItem: RequiredDraftItem?
        get() = when {
            category == null -> RequiredDraftItem.SHELF
            value(DraftField.TITLE).isBlank() -> RequiredDraftItem.TITLE
            value(DraftField.SUMMARY).isBlank() -> RequiredDraftItem.SUMMARY
            category == MemoryCategory.DELIVERY && value(DraftField.DESTINATION).isBlank() ->
                RequiredDraftItem.DESTINATION
            else -> null
        }

    val canSubmit: Boolean get() = missingItem == null && !processing && photos.size <= MAX_POST_PHOTOS
    val hasInput: Boolean get() = category != null || fields.values.any { it.isNotEmpty() } ||
        keywords.isNotEmpty() || thumbnail != null || photos.isNotEmpty() || audio != null || handedOver ||
        recordedMonth != currentMonth || processing

    val remainingPhotos: Int get() = (MAX_POST_PHOTOS - photos.size).coerceAtLeast(0)
    val showThumbnailNotice: Boolean get() = thumbnail == null && photos.isNotEmpty()

    fun remainingPhotos(target: PostPhotoTarget): Int = when (target) {
        PostPhotoTarget.THUMBNAIL -> 1
        PostPhotoTarget.OTHER_PHOTOS -> remainingPhotos
    }

    fun value(field: DraftField): String = fields[field].orEmpty()

    fun edit(field: DraftField, value: String): PostDraft {
        val text = if (field.multiline) value else value.replace(Regex("[\\r\\n]+"), " ")
        val end = text.offsetByCodePoints(0, text.codePointCount(0, text.length).coerceAtMost(field.limit))
        return copy(fields = fields + (field to text.substring(0, end)))
    }

    fun addKeyword(): PostDraft {
        val keyword = value(DraftField.KEYWORD).trim()
        if (keyword.isEmpty() || keyword in keywords || keywords.size >= MAX_POST_KEYWORDS) return this
        return copy(fields = fields - DraftField.KEYWORD, keywords = keywords + keyword)
    }

    fun selectCategory(category: MemoryCategory): PostDraft =
        if (category == this.category) this else copy(category = category, motif = ShelfMotifs.of(category).first().motif)

    fun toPost(seller: Seller, now: Long = System.currentTimeMillis()): Pair<MarketPost, UserMemory>? {
        if (!canSubmit) return null
        val category = category ?: return null
        val motif = motif ?: return null
        val id = UUID.randomUUID().toString()
        val delivery = category == MemoryCategory.DELIVERY
        val record = UserMemory(
            id = id, ownerUid = seller.id, category = category, motif = motif,
            title = value(DraftField.TITLE).trim(), summary = value(DraftField.SUMMARY).trim(),
            background = optional(DraftField.BACKGROUND),
            recordedYear = recordedMonth.year, recordedMonth = recordedMonth.monthValue,
            place = optional(DraftField.PLACE), companions = optional(DraftField.COMPANIONS),
            feeling = optional(DraftField.FEELING), keywords = keywords,
            deliveryTo = optional(DraftField.DESTINATION).takeIf { delivery },
            handedOver = handedOver.takeIf { delivery },
            recordNo = RecordNumbers.from(recordedMonth.year, id), createdAtMillis = now,
        )
        val memory = record.toMemory().copy(
            recorderProfile = seller.displayName,
            photos = photos,
            letterBody = optional(DraftField.LETTER).takeIf { delivery },
        )
        return MarketPost(
            id, seller, memory, likeCount = 0, commentCount = 0, postedAtMillis = now,
            thumbnail = thumbnail,
        ) to record
    }

    private fun optional(field: DraftField): String? = value(field).trim().takeIf { it.isNotEmpty() }
}
