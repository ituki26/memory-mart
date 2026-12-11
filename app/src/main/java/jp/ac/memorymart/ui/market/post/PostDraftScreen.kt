package jp.ac.memorymart.ui.market.post

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import jp.ac.memorymart.R
import jp.ac.memorymart.data.model.MarketPost
import jp.ac.memorymart.data.model.MemoryCategory
import jp.ac.memorymart.data.model.MemoryPhoto
import jp.ac.memorymart.data.model.PackageMotif
import jp.ac.memorymart.domain.DraftField
import jp.ac.memorymart.domain.MAX_POST_PHOTOS
import jp.ac.memorymart.domain.PostDraft
import jp.ac.memorymart.domain.PostPhotoTarget
import jp.ac.memorymart.domain.RequiredDraftItem
import jp.ac.memorymart.ui.market.MarketPageBar
import jp.ac.memorymart.ui.theme.MemoryMartTheme

@Composable
internal fun PostDraftRoute(
    model: PostDraftViewModel,
    onClose: () -> Unit,
    onPosted: (MarketPost) -> Unit,
) {
    val draft by model.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val caption = stringResource(R.string.post_photo_caption)
    var photoSheet by rememberSaveable { mutableStateOf<PostPhotoTarget?>(null) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }

    val capture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) {
        model.onCaptureResult(it, caption)
    }
    val singlePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        model.onPickerResult(listOfNotNull(it), caption)
    }
    val multiplePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_POST_PHOTOS)) {
        model.onPickerResult(it, caption)
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
        model.onAudioPicked(it)
    }
    LaunchedEffect(model, context) {
        model.messages.collect { notice ->
            val message = notice.remaining?.let { context.getString(notice.message, it) }
                ?: context.getString(notice.message)
            snackbar.showSnackbar(message)
        }
    }

    val close: () -> Unit = {
        if (draft.hasInput) confirmDiscard = true else onClose()
    }
    BackHandler(onBack = close)
    PostDraftScreen(
        draft = draft,
        snackbar = snackbar,
        onClose = close,
        onOpenPhotos = { photoSheet = it },
        onRemoveThumbnail = model::removeThumbnail,
        onRemovePhoto = model::removePhoto,
        onPickAudio = { audioPicker.launch("audio/*") },
        onRemoveAudio = model::removeAudio,
        onCategory = model::selectCategory,
        onMotif = model::selectMotif,
        onEdit = model::edit,
        onHandedOver = model::setHandedOver,
        onYear = model::selectYear,
        onMonth = model::selectMonth,
        onAddKeyword = model::addKeyword,
        onRemoveKeyword = model::removeKeyword,
        onSubmit = {
            model.submit()?.let {
                focus.clearFocus()
                onPosted(it)
            }
        },
    )

    photoSheet?.let { target ->
        PhotoSourceSheet(
            onDismiss = { photoSheet = null },
            onCamera = {
                photoSheet = null
                model.startCapture(target) { capture.launch(it) }
            },
            onLibrary = {
                photoSheet = null
                model.startPicker(target) { remaining ->
                    val images = ActivityResultContracts.PickVisualMedia.ImageOnly
                    if (remaining == 1) {
                        singlePicker.launch(PickVisualMediaRequest(images))
                    } else {
                        multiplePicker.launch(PickVisualMediaRequest(images, maxItems = remaining))
                    }
                }
            },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            containerColor = MaterialTheme.colorScheme.surface,
            text = { Text(stringResource(R.string.post_discard_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    model.discard()
                    onClose()
                }) { Text(stringResource(R.string.post_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.post_continue)) }
            },
        )
    }
}

@Composable
private fun PostDraftScreen(
    draft: PostDraft,
    snackbar: SnackbarHostState,
    onClose: () -> Unit,
    onOpenPhotos: (PostPhotoTarget) -> Unit,
    onRemoveThumbnail: () -> Unit,
    onRemovePhoto: (MemoryPhoto) -> Unit,
    onPickAudio: () -> Unit,
    onRemoveAudio: () -> Unit,
    onCategory: (MemoryCategory) -> Unit,
    onMotif: (PackageMotif) -> Unit,
    onEdit: (DraftField, String) -> Unit,
    onHandedOver: (Boolean) -> Unit,
    onYear: (Int) -> Unit,
    onMonth: (Int) -> Unit,
    onAddKeyword: () -> Unit,
    onRemoveKeyword: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Scaffold(
        containerColor = colors.surface,
        topBar = { MarketPageBar(stringResource(R.string.post_submit), onClose, centered = true) },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Surface(color = colors.surface, modifier = Modifier.navigationBarsPadding().imePadding()) {
                SubmitBar(draft, onSubmit)
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = PostFormStyle.edge, vertical = PostFormStyle.gap),
            verticalArrangement = Arrangement.spacedBy(PostFormStyle.gap),
        ) {
            PostPhotos(draft, onOpenPhotos, onRemoveThumbnail, onRemovePhoto)
            HorizontalDivider()
            PostAudioField(draft, onPickAudio, onRemoveAudio)
            HorizontalDivider()
            PostShelves(draft.category, draft.motif, onCategory, onMotif)
            HorizontalDivider()
            DraftTextField(DraftField.TITLE, draft.value(DraftField.TITLE), onEdit, required = true)
            DraftTextField(DraftField.SUMMARY, draft.value(DraftField.SUMMARY), onEdit, required = true)
            DraftTextField(DraftField.BACKGROUND, draft.value(DraftField.BACKGROUND), onEdit)
            if (draft.category == MemoryCategory.DELIVERY) {
                HorizontalDivider()
                DeliveryFields(draft, onEdit, onHandedOver)
            }
            HorizontalDivider()
            PostDetails(draft, onEdit, onYear, onMonth, onAddKeyword, onRemoveKeyword)
            HorizontalDivider()
            PriceRow()
            Text(
                stringResource(R.string.post_mock_note),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SubmitBar(draft: PostDraft, onSubmit: () -> Unit) {
    val missing = when (draft.missingItem) {
        RequiredDraftItem.SHELF -> R.string.post_missing_shelf
        RequiredDraftItem.TITLE -> R.string.post_missing_title
        RequiredDraftItem.SUMMARY -> R.string.post_missing_summary
        RequiredDraftItem.DESTINATION -> R.string.post_missing_destination
        null -> if (draft.processing) R.string.post_processing else null
    }
    val submit = stringResource(R.string.post_submit)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = PostFormStyle.edge, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (missing != null) {
            Text(
                stringResource(missing),
                modifier = Modifier.padding(bottom = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Button(
            onClick = onSubmit,
            enabled = draft.canSubmit,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
            ),
            modifier = Modifier.fillMaxWidth().heightIn(min = PostFormStyle.touch)
                .semantics { contentDescription = submit },
        ) { Text(submit) }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun PostDraftPreview() {
    MemoryMartTheme {
        PostDraftScreen(
            draft = PostDraft(),
            snackbar = remember { SnackbarHostState() },
            onClose = {},
            onOpenPhotos = {},
            onRemoveThumbnail = {},
            onRemovePhoto = {},
            onPickAudio = {},
            onRemoveAudio = {},
            onCategory = {},
            onMotif = {},
            onEdit = { _, _ -> },
            onHandedOver = {},
            onYear = {},
            onMonth = {},
            onAddKeyword = {},
            onRemoveKeyword = {},
            onSubmit = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun SubmitBarPreview() {
    MemoryMartTheme { SubmitBar(PostDraft()) {} }
}
