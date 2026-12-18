package com.cyhao.realmebuds.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.cyhao.realmebuds.R

internal data class LegalSection(
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int,
)

internal data class LegalDocument(
    @StringRes val titleRes: Int,
    @StringRes val introRes: Int? = null,
    val sections: List<LegalSection>,
    @StringRes val footerRes: Int? = null,
)

internal val PrivacyDocument = LegalDocument(
    titleRes = R.string.privacy_title,
    introRes = R.string.privacy_intro,
    sections = listOf(
        LegalSection(R.string.privacy_overview_title, R.string.privacy_overview_body),
        LegalSection(R.string.privacy_local_title, R.string.privacy_local_body),
        LegalSection(R.string.privacy_network_title, R.string.privacy_network_body),
        LegalSection(R.string.privacy_permissions_title, R.string.privacy_permissions_body),
        LegalSection(R.string.privacy_choice_title, R.string.privacy_choice_body),
        LegalSection(R.string.privacy_contact_title, R.string.privacy_contact_body),
    ),
    footerRes = R.string.privacy_footer,
)

internal val DisclaimerDocument = LegalDocument(
    titleRes = R.string.disclaimer_title,
    introRes = R.string.disclaimer_intro,
    sections = listOf(
        LegalSection(R.string.disclaimer_unofficial_title, R.string.disclaimer_unofficial_body),
        LegalSection(R.string.disclaimer_protocol_title, R.string.disclaimer_protocol_body),
        LegalSection(R.string.disclaimer_risk_title, R.string.disclaimer_risk_body),
        LegalSection(R.string.disclaimer_data_title, R.string.disclaimer_data_body),
        LegalSection(R.string.disclaimer_distribution_title, R.string.disclaimer_distribution_body),
        LegalSection(R.string.disclaimer_update_title, R.string.disclaimer_update_body),
        LegalSection(R.string.disclaimer_license_title, R.string.disclaimer_license_body),
    ),
    footerRes = R.string.disclaimer_footer,
)

/** 隐私政策/免责声明共用列表；可插入返回按钮等 header 内容。 */
@Composable
internal fun LegalDocumentList(
    document: LegalDocument,
    listState: ScalingLazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
) {
    ScalingLazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
        contentPadding = contentPadding,
    ) {
        if (header != null) {
            item { header() }
        }
        item {
            ListHeader {
                Text(
                    text = stringResource(document.titleRes),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        document.introRes?.let { intro ->
            item {
                Text(
                    text = stringResource(intro),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        document.sections.forEach { section ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(
                            text = stringResource(section.titleRes),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(section.bodyRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        document.footerRes?.let { footer ->
            item {
                Text(
                    text = stringResource(footer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
