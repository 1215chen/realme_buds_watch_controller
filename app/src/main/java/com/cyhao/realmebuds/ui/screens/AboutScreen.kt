package com.cyhao.realmebuds.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.os.Build
import android.widget.Toast
import androidx.navigation.NavHostController
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.cyhao.realmebuds.AppInfo
import com.cyhao.realmebuds.BudsRoutes
import com.cyhao.realmebuds.R
import com.cyhao.realmebuds.data.BudsViewModel
import com.cyhao.realmebuds.ui.components.WearNavRow
import com.cyhao.realmebuds.ui.components.WearSwitchRow
import com.cyhao.realmebuds.ui.components.QqGroupCard
import com.cyhao.realmebuds.util.DiagLog
import com.cyhao.realmebuds.util.Haptics
import com.cyhao.realmebuds.ui.components.CrownScrollEffect

/**
 * 设置/关于页：应用图标 + 名称/版本 + 手表型号 + 耳机型号 + 演示模式 + 声明。
 * 设计来源：用户提供的第 3 页设计稿；配色为 Material Design 3 蓝色系。
 */
@Composable
fun AboutScreen(vm: BudsViewModel, navController: NavHostController) {
    val demo by vm.demoMode.collectAsState()
    val state by vm.state.collectAsState()
    val update by vm.updateState.collectAsState()
    val context = LocalContext.current
    val listState = rememberScalingLazyListState()
    CrownScrollEffect(listState)
    val watchModel = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Wear OS"
    val earbudModel = when {
        state.model.isNotBlank() -> state.model
        state.name.isNotBlank() -> state.name
        else -> null
    }
    val updateInfo = update.info
    val updateSummary = when {
        update.loading -> stringResource(R.string.update_summary_checking)
        update.error -> stringResource(R.string.update_summary_error)
        updateInfo?.hasUpdate == true -> stringResource(
            R.string.update_summary_available,
            updateInfo.tagName,
        )

        updateInfo != null -> stringResource(R.string.update_summary_latest)
        else -> stringResource(R.string.update_summary_idle)
    }

    ScreenScaffold(scrollState = listState) { padding ->
        ScalingLazyColumn(state = listState, contentPadding = padding) {
            item {
                ListHeader {
                    Text(
                        text = stringResource(R.string.about_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            item {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_buds),
                            contentDescription = null,
                            modifier = Modifier.size(44.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.about_version) + " " + AppInfo.VERSION,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.about_device_model, watchModel),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = if (earbudModel != null) {
                            stringResource(R.string.about_earbud_model, earbudModel)
                        } else {
                            stringResource(R.string.about_earbud_none)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            item {
                QqGroupCard()
            }
            item {
                WearNavRow(
                    iconRes = R.drawable.ic_refresh,
                    label = stringResource(R.string.update_check_entry),
                    secondaryLabel = updateSummary,
                    onClick = { navController.navigate(BudsRoutes.UPDATE) },
                )
            }
            item {
                WearNavRow(
                    iconRes = R.drawable.ic_support,
                    label = stringResource(R.string.about_support_entry),
                    secondaryLabel = stringResource(R.string.about_support_entry_desc),
                    onClick = { navController.navigate(BudsRoutes.SUPPORT) },
                )
            }
            item {
                WearNavRow(
                    iconRes = R.drawable.ic_privacy,
                    label = stringResource(R.string.about_privacy_entry),
                    secondaryLabel = stringResource(R.string.about_privacy_entry_desc),
                    onClick = { navController.navigate(BudsRoutes.PRIVACY) },
                )
            }
            item {
                WearNavRow(
                    iconRes = R.drawable.ic_policy,
                    label = stringResource(R.string.about_disclaimer_entry),
                    secondaryLabel = stringResource(R.string.about_disclaimer_entry_desc),
                    onClick = { navController.navigate(BudsRoutes.DISCLAIMER) },
                )
            }
            item {
                WearNavRow(
                    iconRes = R.drawable.ic_more,
                    label = stringResource(R.string.about_export_log),
                    secondaryLabel = stringResource(R.string.about_export_log_desc),
                    showChevron = false,
                    onClick = {
                        val msg = when (val result = DiagLog.exportAndShare(context)) {
                            is DiagLog.ExportResult.Shared -> if (result.downloadsName != null) {
                                context.getString(R.string.about_export_log_shared_dl, result.lineCount)
                            } else {
                                context.getString(R.string.about_export_log_shared, result.lineCount)
                            }

                            is DiagLog.ExportResult.SavedOnly -> context.getString(
                                R.string.about_export_log_saved_only,
                                result.lineCount,
                                result.path,
                            )

                            DiagLog.ExportResult.Failed -> context.getString(
                                R.string.about_export_log_failed,
                            )
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    },
                )
            }
            item {
                WearSwitchRow(
                    checked = demo,
                    onCheckedChange = { if (!Haptics.isSystemHapticsPlatform) Haptics.tick(context); vm.setDemoMode(it) },
                    label = stringResource(R.string.about_demo_mode),
                    secondaryLabel = stringResource(R.string.about_demo_desc),
                )
            }
        }
    }
}
