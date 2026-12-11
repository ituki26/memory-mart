package jp.ac.memorymart.data.model

import java.io.File

/** An audio file attached to a new post (copied into the app's own storage). */
data class PostAudio(
    val file: File,
    val contentType: String,
)
