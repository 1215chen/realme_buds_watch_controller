package com.cyhao.realmebuds.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.cyhao.realmebuds.R
import com.cyhao.realmebuds.ui.components.CrownScrollEffect
import com.cyhao.realmebuds.ui.components.DisclaimerDocument
import com.cyhao.realmebuds.ui.components.LegalDocument
import com.cyhao.realmebuds.ui.components.LegalDocumentList
import com.cyhao.realmebuds.ui.components.PrivacyDocument
import com.cyhao.realmebuds.ui.components.QqGroupCard
import com.cyhao.realmebuds.ui.components.WearNavRow

/**
 * 首次启动/政策版本更新时的同意门。
 * 未同意前不会创建 BudsViewModel，因此不会连接耳机、读取更新缓存或联网检查更新。
 */
@Composable
fun ConsentScreen(
    onAgree: () -> Unit,
    onDecline: () -> Unit,
) {
    var document by remember { mutableStateOf<LegalDocument?>(null) }
    BackHandler(enabled = document != null) { document = null }

    key(document) {
        val listState = rememberScalingLazyListState()
        CrownScrollEffect(listState)
        ScreenScaffold(scrollState = listState) { padding ->
            val current = document
            if (current == null) {
                ConsentOverview(
                    listState = listState,
                    contentPadding = PaddingValues(
                        start = 18.dp,
                        end = 18.dp,
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + 32.dp,
                    ),
                    onOpenPrivacy = { document = PrivacyDocument },
                    onOpenDisclaimer = { document = DisclaimerDocument },
                    onAgree = onAgree,
                    onDecline = onDecline,
                )
            } else {
                LegalDocumentList(
                    document = current,
                    listState = listState,
                    contentPadding = padding,
                    header = {
                        Button(
                            onClick = { document = null },
                            modifier = Modifier.fillMaxWidth(),
                            label = {
                                Text(
                                    text = stringResource(R.string.consent_back),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ConsentOverview(
    listState: ScalingLazyListState,
    contentPadding: PaddingValues,
    onOpenPrivacy: () -> Unit,
    onOpenDisclaimer: () -> Unit,
    onAgree: () -> Unit,
    onDecline: () -> Unit,
) {
    ScalingLazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            ListHeader {
                Text(
                    text = stringResource(R.string.consent_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item {
            Text(
                text = stringResource(R.string.consent_intro),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        text = stringResource(R.string.consent_points),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item { QqGroupCard() }
        item {
            WearNavRow(
                iconRes = R.drawable.ic_privacy,
                label = stringResource(R.string.consent_view_privacy),
                secondaryLabel = stringResource(R.string.consent_view_privacy_desc),
                onClick = onOpenPrivacy,
            )
        }
        item {
            WearNavRow(
                iconRes = R.drawable.ic_policy,
                label = stringResource(R.string.consent_view_disclaimer),
                secondaryLabel = stringResource(R.string.consent_view_disclaimer_desc),
                onClick = onOpenDisclaimer,
            )
        }
        item {
            Button(
                onClick = onAgree,
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        text = stringResource(R.string.consent_agree),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
        item {
            Button(
                onClick = onDecline,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                label = {
                    Text(
                        text = stringResource(R.string.consent_decline),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
        item {
            Text(
                text = stringResource(R.string.consent_footer),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
