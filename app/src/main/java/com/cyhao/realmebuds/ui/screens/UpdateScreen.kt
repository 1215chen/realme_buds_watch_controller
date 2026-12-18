package com.cyhao.realmebuds.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.core.net.toUri
import com.cyhao.realmebuds.AppInfo
import com.cyhao.realmebuds.R
import com.cyhao.realmebuds.data.BudsViewModel
import com.cyhao.realmebuds.data.ReleaseInfo
import com.cyhao.realmebuds.data.UpdateRepository
import com.cyhao.realmebuds.ui.components.CrownScrollEffect
import com.cyhao.realmebuds.ui.components.RoundToast
import com.cyhao.realmebuds.util.Haptics
import kotlinx.coroutines.delay

private const val STORE_URL = "https://apk.wysteam.cn/app/?id=2939"

private data class ToastEvent(val id: Long, val text: String)

/**
 * 更新界面：读取 GitHub Releases 的正式版本；只提示、不静默下载安装。
 * 进入页面会强制刷新一次，启动时的自动检查由 ViewModel 负责。
 */
@Composable
fun UpdateScreen(vm: BudsViewModel, navController: NavHostController) {
    val listState = rememberScalingLazyListState()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val update by vm.updateState.collectAsState()
    val info = update.info
    val releaseUrl = info?.releaseUrl?.takeIf { it.isNotBlank() }
        ?: UpdateRepository.GITHUB_RELEASE_URL
    CrownScrollEffect(listState)
    var toastEvent by remember { mutableStateOf<ToastEvent?>(null) }
    var toastVisible by remember { mutableStateOf(false) }
    var toastCounter by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        vm.refreshUpdate(force = true)
    }

    LaunchedEffect(toastEvent?.id) {
        val event = toastEvent ?: return@LaunchedEffect
        toastVisible = true
        delay(2_300)
        toastVisible = false
        delay(220)
        if (toastEvent?.id == event.id) toastEvent = null
    }

    val toastAlpha by animateFloatAsState(
        targetValue = if (toastVisible) 1f else 0f,
        animationSpec = tween(durationMillis = if (toastVisible) 160 else 180),
        label = "roundToastAlpha",
    )
    val toastOffset by animateDpAsState(
        targetValue = if (toastVisible) 0.dp else 16.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "roundToastOffset",
    )
    val toastScale by animateFloatAsState(
        targetValue = if (toastVisible) 1f else 0.93f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "roundToastScale",
    )
    val toastOffsetPx = with(density) { toastOffset.toPx() }

    fun feedback() {
        if (Haptics.isSystemHapticsPlatform) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } else {
            Haptics.tick(context)
        }
    }

    fun showToast(message: String) {
        toastCounter += 1
        toastEvent = ToastEvent(toastCounter, message)
    }

    fun copyLink(url: String, message: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("link", url))
        feedback()
        showToast(message)
    }

    val copiedStore = stringResource(R.string.update_copied_store)
    val copiedRelease = stringResource(R.string.update_copied_release)
    val noBrowser = stringResource(R.string.update_no_browser)
    val titleRes = when {
        update.loading -> R.string.update_title_checking
        info?.hasUpdate == true -> R.string.update_title
        update.error -> R.string.update_title_error
        info != null -> R.string.update_title_latest
        else -> R.string.update_title_error
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ScreenScaffold(scrollState = listState) { padding ->
            ScalingLazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = padding.calculateTopPadding(),
                    // Toast 出现时仍能把最后一个按钮滚到其上方。
                    bottom = padding.calculateBottomPadding() + 56.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item {
                    ListHeader {
                        Text(
                            text = stringResource(titleRes),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 18.sp,
                                lineHeight = 22.sp,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                item { UpdateHeroCard(info = info, loading = update.loading, error = update.error) }
                if (update.error) {
                    item {
                        Button(
                            onClick = { vm.refreshUpdate(force = true) },
                            modifier = Modifier.fillMaxWidth(),
                            label = {
                                Text(
                                    text = stringResource(R.string.update_retry),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
                item {
                    UpdatePathRow(
                        iconRes = R.drawable.ic_store,
                        title = stringResource(R.string.update_store_title),
                        subtitle = stringResource(R.string.update_store_desc),
                        onClick = { copyLink(STORE_URL, copiedStore) },
                    )
                }
                item {
                    UpdatePathRow(
                        iconRes = R.drawable.ic_github,
                        title = stringResource(R.string.update_github_title),
                        subtitle = stringResource(R.string.update_github_desc),
                        onClick = {
                            val opened = runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, releaseUrl.toUri()),
                                )
                            }.isSuccess
                            if (!opened) {
                                copyLink(releaseUrl, noBrowser)
                            }
                        },
                        onLongClick = { copyLink(releaseUrl, copiedRelease) },
                    )
                }
                item {
                    Text(
                        text = stringResource(R.string.update_github_hint),
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        toastEvent?.let { event ->
            RoundToast(
                text = event.text,
                modifier = Modifier.graphicsLayer {
                    alpha = toastAlpha
                    translationY = toastOffsetPx
                    scaleX = toastScale
                    scaleY = toastScale
                    transformOrigin = TransformOrigin(0.5f, 0.88f)
                },
            )
        }
    }
}

@Composable
private fun UpdateHeroCard(info: ReleaseInfo?, loading: Boolean, error: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        if (info == null) {
            Text(
                text = stringResource(
                    if (loading) R.string.update_checking else R.string.update_check_failed,
                ),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 15.sp),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = stringResource(
                            if (info.hasUpdate) R.string.update_new_label else R.string.update_current_label,
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 7.5.sp,
                            lineHeight = 10.sp,
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        maxLines = 1,
                    )
                    Text(
                        text = if (info.hasUpdate) info.tagName else "v" + AppInfo.VERSION,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 21.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                    )
                }
                Box(
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (info.hasUpdate) R.string.update_badge else R.string.update_latest_badge,
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, lineHeight = 9.sp),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = if (info.hasUpdate) {
                    if (info.publishedDate.isBlank()) {
                        stringResource(R.string.update_current_no_date, AppInfo.VERSION)
                    } else {
                        stringResource(R.string.update_current, AppInfo.VERSION, info.publishedDate)
                    }
                } else {
                    if (info.publishedDate.isBlank()) {
                        stringResource(R.string.update_latest_line_no_date, info.tagName)
                    } else {
                        stringResource(R.string.update_latest_line, info.tagName, info.publishedDate)
                    }
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    lineHeight = 12.sp,
                ),
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f)),
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = if (info.hasUpdate) {
                    if (info.notes.isBlank()) {
                        stringResource(R.string.update_no_notes)
                    } else {
                        stringResource(R.string.update_notes, info.notes)
                    }
                } else {
                    stringResource(R.string.update_latest_note)
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    lineHeight = 12.sp,
                ),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (loading || error) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        if (loading) R.string.update_checking else R.string.update_check_failed_cached,
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.5.sp,
                        lineHeight = 11.sp,
                    ),
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UpdatePathRow(
    iconRes: Int,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = if (onLongClick != null) "复制发布页链接" else null,
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(17.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                ),
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            modifier = Modifier.size(13.dp),
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}
