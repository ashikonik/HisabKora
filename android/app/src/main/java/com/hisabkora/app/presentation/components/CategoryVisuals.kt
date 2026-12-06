package com.hisabkora.app.presentation.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hisabkora.app.R
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.presentation.util.BitmapLoader

data class CategoryVisual(
    val icon: ImageVector,
    val tint: Color,
    val container: Color,
)

fun categoryVisual(category: TransactionCategory): CategoryVisual = when (category) {
    TransactionCategory.FOOD -> CategoryVisual(
        Icons.Filled.Restaurant,
        Color(0xFFC2410C),
        Color(0xFFFFEDD5),
    )
    TransactionCategory.TRANSPORT -> CategoryVisual(
        Icons.Filled.DirectionsBus,
        Color(0xFF0369A1),
        Color(0xFFE0F2FE),
    )
    TransactionCategory.UTILITIES -> CategoryVisual(
        Icons.Filled.ElectricBolt,
        Color(0xFFB45309),
        Color(0xFFFEF3C7),
    )
    TransactionCategory.SHOPPING -> CategoryVisual(
        Icons.Filled.ShoppingBag,
        Color(0xFFBE185D),
        Color(0xFFFCE7F3),
    )
    TransactionCategory.MOBILE_RECHARGE -> CategoryVisual(
        Icons.Filled.PhoneAndroid,
        Color(0xFF0F766E),
        Color(0xFFCCFBF1),
    )
    TransactionCategory.HEALTH -> CategoryVisual(
        Icons.Filled.LocalHospital,
        Color(0xFFDC2626),
        Color(0xFFFEE2E2),
    )
    TransactionCategory.EDUCATION -> CategoryVisual(
        Icons.Filled.School,
        Color(0xFF7C3AED),
        Color(0xFFEDE9FE),
    )
    TransactionCategory.RECEIVED_MONEY -> CategoryVisual(
        Icons.Filled.AccountBalanceWallet,
        Color(0xFF1D4ED8),
        Color(0xFFDBEAFE),
    )
    TransactionCategory.SALARY -> CategoryVisual(
        Icons.Filled.Payments,
        Color(0xFF15803D),
        Color(0xFFDCFCE7),
    )
    TransactionCategory.OTHER -> CategoryVisual(
        Icons.Filled.Category,
        Color(0xFF475569),
        Color(0xFFE2E8F0),
    )
    TransactionCategory.UNCATEGORISED -> CategoryVisual(
        Icons.AutoMirrored.Filled.HelpOutline,
        Color(0xFFB45309),
        Color(0xFFFEF3C7),
    )
}

fun accountAccentColor(tag: AccountTag): Color = when (tag) {
    AccountTag.BKASH -> Color(0xFFD12053)
    AccountTag.NAGAD -> Color(0xFFEC6A2C)
    AccountTag.ROCKET -> Color(0xFF8C3494)
    AccountTag.UPAY -> Color(0xFF0057A8)
    AccountTag.BANK -> Color(0xFF0F766E)
    AccountTag.CASH -> Color(0xFF1F6F3F)
    AccountTag.OTHER -> Color(0xFF475569)
}

@Composable
fun CategoryAvatar(
    category: TransactionCategory,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    val visual = remember(category) { categoryVisual(category) }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(visual.container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = visual.icon,
            contentDescription = category.label,
            tint = visual.tint,
            modifier = Modifier.size(size * 0.52f),
        )
    }
}

@Composable
fun ZoomableReceiptCard(
    path: String,
    title: String = stringResource(R.string.label_saved_receipt),
    maxPreviewHeight: Dp = 200.dp,
    modifier: Modifier = Modifier,
) {
    var showFullscreen by remember { mutableStateOf(false) }
    val previewBitmap by produceState<Bitmap?>(initialValue = null, path) {
        value = BitmapLoader.loadSampled(path, maxDimensionPx = 1024)
    }

    val bmp = previewBitmap ?: return
    Card(
        onClick = { showFullscreen = true },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.AttachFile,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Icon(
                    imageVector = Icons.Filled.ZoomIn,
                    contentDescription = "Zoom receipt",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxPreviewHeight)
                    .clip(RoundedCornerShape(12.dp)),
            )
        }
    }

    if (showFullscreen) {
        val fullBitmap by produceState<Bitmap?>(initialValue = bmp, path) {
            value = BitmapLoader.loadSampled(path, maxDimensionPx = 2400) ?: bmp
        }
        Dialog(
            onDismissRequest = { showFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { showFullscreen = false },
                color = Color.Black.copy(alpha = 0.94f),
            ) {
                Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    fullBitmap?.let { zoomBmp ->
                        Image(
                            bitmap = zoomBmp.asImageBitmap(),
                            contentDescription = title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    IconButton(
                        onClick = { showFullscreen = false },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f)),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.action_back),
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}
