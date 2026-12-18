package com.cyhao.realmebuds.ui.screens

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ScreenScaffold
import com.cyhao.realmebuds.data.BudsViewModel
import com.cyhao.realmebuds.ui.components.CrownScrollEffect
import com.cyhao.realmebuds.ui.components.LegalDocumentList
import com.cyhao.realmebuds.ui.components.PrivacyDocument

/** 隐私政策：本地数据、联网更新、权限与用户选择。 */
@Composable
fun PrivacyScreen(vm: BudsViewModel, navController: NavHostController) {
    val listState = rememberScalingLazyListState()
    CrownScrollEffect(listState)

    ScreenScaffold(scrollState = listState) { padding ->
        LegalDocumentList(
            document = PrivacyDocument,
            listState = listState,
            contentPadding = padding,
        )
    }
}
