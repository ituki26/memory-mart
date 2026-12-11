package jp.ac.memorymart.ui.market.post

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import jp.ac.memorymart.R
import jp.ac.memorymart.data.model.PostAudio
import jp.ac.memorymart.domain.PostDraft
import jp.ac.memorymart.ui.theme.MemoryMartTheme

/** Optional audio for 出品. Sent with the photo through MemoryApi.saveMemory. */
@Composable
internal fun PostAudioField(draft: PostDraft, onPick: () -> Unit, onRemove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(PostFormStyle.itemGap)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(PostFormStyle.itemGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.post_audio), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.post_audio_label), fontSize = 10.sp, color = colors.onSurfaceVariant)
        }
        Text(stringResource(R.string.post_audio_help), fontSize = 12.sp)
        if (draft.audio == null) {
            val pick = stringResource(R.string.post_audio_pick)
            OutlinedButton(
                onClick = onPick,
                enabled = !draft.processing,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = PostFormStyle.touch)
                    .semantics { contentDescription = pick },
            ) { Text(pick) }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.post_audio_added), style = MaterialTheme.typography.bodyMedium)
                val remove = stringResource(R.string.post_audio_remove)
                TextButton(
                    onClick = onRemove,
                    enabled = !draft.processing,
                    modifier = Modifier.heightIn(min = PostFormStyle.touch).semantics { contentDescription = remove },
                ) { Text(remove) }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun PostAudioFieldPreview() {
    MemoryMartTheme { PostAudioField(PostDraft(), {}, {}) }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun PostAudioFieldAddedPreview() {
    MemoryMartTheme { PostAudioField(PostDraft(audio = PostAudio(File("preview.m4a"), "audio/mp4")), {}, {}) }
}
