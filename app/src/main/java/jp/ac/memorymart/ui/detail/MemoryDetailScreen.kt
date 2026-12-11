package jp.ac.memorymart.ui.detail

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import jp.ac.memorymart.R
import jp.ac.memorymart.data.model.DeliveryInfo
import jp.ac.memorymart.data.model.DeliveryStatus
import jp.ac.memorymart.data.model.MarketPost
import jp.ac.memorymart.data.model.Memory
import jp.ac.memorymart.data.repository.SampleMemoryRepository
import jp.ac.memorymart.data.sample.SampleMemories
import jp.ac.memorymart.data.sample.SamplePosts
import jp.ac.memorymart.ui.components.AccentQuote
import jp.ac.memorymart.ui.components.AudioPlaceholder
import jp.ac.memorymart.ui.components.IngredientLabel
import jp.ac.memorymart.ui.components.MartButton
import jp.ac.memorymart.ui.components.MarketPostPhotoGallery
import jp.ac.memorymart.ui.components.MartTextButton
import jp.ac.memorymart.ui.components.PhotoGallery
import jp.ac.memorymart.ui.components.dashedRoundBorder
import jp.ac.memorymart.ui.components.illustration.IllustrationState
import jp.ac.memorymart.ui.components.illustration.PackageIllustration
import jp.ac.memorymart.ui.market.MarketPageBar
import jp.ac.memorymart.ui.theme.MartDimens
import jp.ac.memorymart.ui.theme.MemoryMartTheme

@Composable
fun MemoryDetailScreen(
    memory: Memory,
    categoryLabel: String,
    onAsk: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
    backLabel: String = stringResource(R.string.back_to_shelf),
    topBar: @Composable () -> Unit = {},
    bottomBar: (@Composable () -> Unit)? = null,
    belowTitle: @Composable () -> Unit = {},
    afterIngredients: @Composable () -> Unit = {},
    marketPost: MarketPost? = null,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(text = stringResource(R.string.memory_delete_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) {
                    Text(text = stringResource(R.string.memory_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(text = stringResource(R.string.memory_delete_cancel))
                }
            },
        )
    }
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = topBar,
        bottomBar = bottomBar ?: {
            Column(
                modifier = Modifier.padding(horizontal = MartDimens.screenHorizontal, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MartTextButton(
                    text = backLabel,
                    onClick = onBack,
                )
                if (memory.dialogue.isNotEmpty()) {
                    MartButton(
                        text = stringResource(R.string.detail_ask),
                        onClick = onAsk,
                    )
                }
                if (onDelete != null) {
                    MartTextButton(
                        text = stringResource(R.string.memory_delete),
                        onClick = { confirmDelete = true },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MartDimens.screenHorizontal)
                .padding(top = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (marketPost == null) {
                DetailIllustration(memory)
            } else {
                MarketPostPhotoGallery(marketPost) { DetailIllustration(memory) }
            }
            Text(
                text = categoryLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 0.4.sp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = memory.title,
                    style = MaterialTheme.typography.headlineMedium,
                )
                belowTitle()
                Text(
                    text = stringResource(
                        R.string.detail_record_meta,
                        memory.recordNo,
                        memory.recordedAt,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.detail_recorder, memory.recorderProfile),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (memory.place.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.detail_place, memory.place),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (memory.tags.isNotEmpty()) {
                    TagRow(tags = memory.tags)
                }
            }
            Text(
                text = memory.summary,
                style = MaterialTheme.typography.bodyLarge,
            )
            memory.delivery?.let { info ->
                DeliverySlip(info = info)
            }
            memory.letterBody?.let { letter ->
                LetterCard(text = letter)
            }
            if (marketPost == null) PhotoGallery(photos = memory.photos)
            if (memory.audioCaption != null) {
                AudioPlaceholder(
                    caption = memory.audioCaption,
                    enabled = true,
                    showDemoLabel = memory.audioUri == null,
                    audioUri = memory.audioUri,
                )
            }
            if (memory.background.isNotBlank()) {
                AccentQuote(
                    text = memory.background,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            IngredientLabel(
                memory = memory,
                modifier = Modifier.padding(top = 8.dp),
            )
            afterIngredients()
        }
    }
}

@Composable
private fun DetailIllustration(memory: Memory) {
    PackageIllustration(
        category = memory.category,
        motif = memory.motif,
        state = IllustrationState.STOCKED,
        modifier = Modifier.fillMaxWidth().height(220.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagRow(tags: List<String>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        tags.forEach { tag ->
            Text(
                text = tag,
                modifier = Modifier
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(8.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeliverySlip(info: DeliveryInfo) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(8.dp),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SlipRow(label = stringResource(R.string.delivery_to_label)) {
            Text(
                text = info.to,
                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        SlipRow(label = stringResource(R.string.delivery_status_label)) {
            DeliveryStatusMark(status = info.status)
        }
    }
}

@Composable
private fun SlipRow(
    label: String,
    value: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            modifier = Modifier.width(64.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(modifier = Modifier.weight(1f)) {
            value()
        }
    }
}

@Composable
private fun DeliveryStatusMark(status: DeliveryStatus) {
    val inTransit = status == DeliveryStatus.IN_TRANSIT
    val shape = RoundedCornerShape(4.dp)
    val label = stringResource(
        if (inTransit) R.string.delivery_status_in_transit else R.string.delivery_status_not_shipped,
    )
    val frame = if (inTransit) {
        Modifier.border(
            width = 1.dp,
            color = MaterialTheme.colorScheme.secondary,
            shape = shape,
        )
    } else {
        Modifier.dashedRoundBorder(
            color = MaterialTheme.colorScheme.outline,
            cornerRadius = 4.dp,
        )
    }
    Text(
        text = label,
        modifier = frame.padding(horizontal = 6.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        color = if (inTransit) {
            MaterialTheme.colorScheme.secondary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
}

@Composable
private fun LetterCard(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(MartDimens.corner),
            )
            .padding(horizontal = 24.dp, vertical = 28.dp),
        style = MaterialTheme.typography.titleLarge.copy(lineHeight = 34.sp),
    )
}

@Composable
fun MissingMemoryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backLabel: String = stringResource(R.string.auth_back),
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            MarketPageBar(
                title = stringResource(R.string.market_missing_title),
                onBack = onBack,
                backDescription = backLabel,
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = MartDimens.screenHorizontal),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.memory_missing),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "記憶詳細")
@Composable
private fun MemoryDetailPreview() {
    MemoryMartTheme {
        val post = SamplePosts.create(SampleMemoryRepository, 0).first()
        MemoryDetailScreen(
            memory = post.memory,
            marketPost = post,
            categoryLabel = stringResource(R.string.category_drink),
            onAsk = {},
            onBack = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "お届け物・配送中")
@Composable
private fun DeliveryDetailPreview() {
    MemoryMartTheme {
        MemoryDetailScreen(
            memory = SampleMemories.all.first { it.id == SampleMemories.ID_TO_FUTURE },
            categoryLabel = stringResource(R.string.category_delivery),
            onAsk = {},
            onBack = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "お届け物・未発送")
@Composable
private fun UnsentDeliveryDetailPreview() {
    MemoryMartTheme {
        MemoryDetailScreen(
            memory = SampleMemories.all.first { it.id == SampleMemories.ID_UNSENT },
            categoryLabel = stringResource(R.string.category_delivery),
            onAsk = {},
            onBack = {},
        )
    }
}
