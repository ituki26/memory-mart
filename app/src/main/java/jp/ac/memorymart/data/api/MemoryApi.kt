package jp.ac.memorymart.data.api

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

// One memory
data class Memory(
    val memoryId: String,
    val title: String,
    val content: String,
    val categoryId: String?,
    val categoryName: String?,
    val emotionContext: String,
    val recordedYear: Int?,
    val visibility: String,    // "public" or "private"
    val hasPhoto: Boolean,
    val hasAudio: Boolean,
    val isMine: Boolean,       // true if the signed-in user created it
    val createdAt: String?     // ISO date text, e.g. 2026-12-09T01:50:00.493Z
)

// A category choice (for the upload form and for filtering a search)
data class Category(val categoryId: String, val name: String)

// Short-lived links for viewing one memory (valid about 10 minutes)
data class MemoryLinks(
    val photoUrl: String?,
    val audioUrl: String?
)

// Thrown when the backend or Blob Storage answers with an error
class MemoryApiException(val statusCode: Int, message: String) : Exception(message)

object MemoryApi {

    // Live API on Azure (always use https)
    private const val BASE_URL =
        "https://memorymartapi-ebgkc0htc5a0chbj.japaneast-01.azurewebsites.net/api"

    private val JSON_TYPE = "application/json".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    // ------------------------------------------------------------------
    // Public functions (call these from a coroutine, e.g. lifecycleScope)
    // ------------------------------------------------------------------

    /**
     * Runs the whole save flow: create record -> get upload links ->
     * upload photo and audio -> confirm. Returns the new memoryId.
     * categoryId must be one of the ids from listCategories() (e.g. "cat1").
     * visibility is "public" or "private".
     * Pass the real audio content type if you do not record mp3
     * (for example "audio/mp4" for .m4a files).
     */
    suspend fun saveMemory(
        title: String,
        content: String,
        categoryId: String,
        photo: File,
        audio: File,
        emotionContext: String = "",
        recordedYear: Int? = null,
        visibility: String = "public",
        photoContentType: String = "image/jpeg",
        audioContentType: String = "audio/mpeg"
    ): String {
        val memoryId = createMemory(title, content, categoryId, emotionContext, recordedYear, visibility)
        val (photoUrl, audioUrl) = requestUploadUrls(memoryId)
        upload(photoUrl, photo, photoContentType)
        upload(audioUrl, audio, audioContentType)
        if (!verifyMemory(memoryId)) {
            throw MemoryApiException(409, "Upload incomplete: files were not found in storage")
        }
        return memoryId
    }

    /** Memories the user may see (public ones plus their own), newest first. */
    suspend fun listMemories(): List<Memory> =
        parseMemories(call("GET", "/memories").getJSONArray("memories"))

    /**
     * Search. Words are matched against title, content, feeling and category name.
     * Several words separated by a space must all match.
     * Pass categoryId to limit the search to one category.
     */
    suspend fun searchMemories(query: String, categoryId: String? = null): List<Memory> {
        var path = "/search?q=" + URLEncoder.encode(query, "UTF-8")
        if (categoryId != null) {
            path += "&categoryId=" + URLEncoder.encode(categoryId, "UTF-8")
        }
        return parseMemories(call("GET", path).getJSONArray("memories"))
    }

    /** Delete one of the user's own memories (files and record). */
    suspend fun deleteMemory(memoryId: String) {
        call("DELETE", "/memories/$memoryId")
    }

    /** All categories, for the upload form and the search filter. */
    suspend fun listCategories(): List<Category> {
        val array = call("GET", "/categories").getJSONArray("categories")
        return List(array.length()) { i ->
            val o = array.getJSONObject(i)
            Category(o.getString("categoryId"), o.optString("name", ""))
        }
    }

    /** Fresh photo and audio links for one memory. Do not store them. */
    suspend fun getDownloadLinks(memoryId: String): MemoryLinks {
        val json = call("GET", "/memories/$memoryId/download-urls")
        return MemoryLinks(
            photoUrl = if (json.isNull("photoDownloadUrl")) null else json.getString("photoDownloadUrl"),
            audioUrl = if (json.isNull("audioDownloadUrl")) null else json.getString("audioDownloadUrl")
        )
    }

    // ------------------------------------------------------------------
    // Individual steps (saveMemory uses these; call them directly if needed)
    // ------------------------------------------------------------------

    /** Step 1: save the memory details. Returns the memoryId. */
    suspend fun createMemory(
        title: String,
        content: String,
        categoryId: String,
        emotionContext: String = "",
        recordedYear: Int? = null,
        visibility: String = "public"
    ): String {
        val json = JSONObject()
            .put("title", title)
            .put("content", content)
            .put("categoryId", categoryId)
            .put("emotionContext", emotionContext)
            .put("visibility", visibility)
        if (recordedYear != null) json.put("recordedYear", recordedYear)

        val body = json.toString().toRequestBody(JSON_TYPE)
        return call("POST", "/memories", body).getString("memoryId")
    }

    /** Step 2: ask for temporary upload links. Returns (photoUrl, audioUrl). */
    suspend fun requestUploadUrls(memoryId: String): Pair<String, String> {
        val json = call("POST", "/memories/$memoryId/upload-urls")
        return Pair(json.getString("photoUploadUrl"), json.getString("audioUploadUrl"))
    }

    /** Step 4: ask the backend to check both files arrived. True if complete. */
    suspend fun verifyMemory(memoryId: String): Boolean {
        val json = call("POST", "/memories/$memoryId/verify")
        return json.getString("status") == "complete"
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private fun parseMemories(array: JSONArray): List<Memory> =
        List(array.length()) { i -> parseMemory(array.getJSONObject(i)) }

    private fun parseMemory(o: JSONObject) = Memory(
        memoryId = o.getString("memoryId"),
        title = o.optString("title", ""),
        content = o.optString("content", ""),
        categoryId = if (o.isNull("categoryId")) null else o.getString("categoryId"),
        categoryName = if (o.isNull("categoryName")) null else o.getString("categoryName"),
        emotionContext = o.optString("emotionContext", ""),
        recordedYear = if (o.isNull("recordedYear")) null else o.getInt("recordedYear"),
        visibility = o.optString("visibility", "private"),
        hasPhoto = o.optBoolean("hasPhoto", false),
        hasAudio = o.optBoolean("hasAudio", false),
        isMine = o.optBoolean("isMine", false),
        createdAt = if (o.isNull("createdAt")) null else o.getString("createdAt")
    )

    // Step 3: send a file straight to Azure Blob. NO Authorization header here.
    private suspend fun upload(url: String, file: File, contentType: String) {
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .header("x-ms-blob-type", "BlockBlob")
                .put(file.asRequestBody(contentType.toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code != 201) {
                    throw MemoryApiException(response.code, "Upload failed (HTTP ${response.code})")
                }
            }
        }
    }

    /**
     * Uses the account the person signed in with (AuthRepository / Firebase Authentication).
     * Does not sign in anonymously: an anonymous user would make the app show a guest as logged in.
     * Callers check [isSignedIn] first.
     */
    fun isSignedIn(): Boolean = FirebaseAuth.getInstance().currentUser != null

    private suspend fun idToken(): String {
        val user = FirebaseAuth.getInstance().currentUser
            ?: throw MemoryApiException(401, "Not signed in")
        return user.getIdToken(false).await().token
            ?: throw IllegalStateException("Could not get Firebase token")
    }

    /** Downloads a short-lived link (from [getDownloadLinks]) into [dest]. NO Authorization header here. */
    suspend fun download(url: String, dest: File) {
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw MemoryApiException(response.code, "Download failed (HTTP ${response.code})")
                }
                val body = response.body ?: throw MemoryApiException(response.code, "Empty download")
                dest.parentFile?.mkdirs()
                val partial = File(dest.path + ".part")
                partial.outputStream().use { out -> body.byteStream().copyTo(out) }
                if (!partial.renameTo(dest)) {
                    partial.delete()
                    throw MemoryApiException(0, "Could not save download")
                }
            }
        }
    }

    /** Step 3 for one file only (the market has photos but no audio). */
    suspend fun uploadFile(url: String, file: File, contentType: String) = upload(url, file, contentType)

    // Sends one request to the backend with the login token attached
    private suspend fun call(method: String, path: String, body: RequestBody? = null): JSONObject {
        val token = idToken()
        return withContext(Dispatchers.IO) {
            val requestBody = if (method == "GET") null else (body ?: "".toRequestBody())
            val request = Request.Builder()
                .url(BASE_URL + path)
                .header("Authorization", "Bearer $token")
                .method(method, requestBody)
                .build()
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw MemoryApiException(response.code, errorMessage(text))
                }
                JSONObject(text)
            }
        }
    }

    private fun errorMessage(text: String): String =
        try {
            JSONObject(text).optString("error", text)
        } catch (e: Exception) {
            text
        }
}
