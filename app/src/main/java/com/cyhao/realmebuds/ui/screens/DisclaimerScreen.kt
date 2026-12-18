package com.cyhao.realmebuds.ui.screens

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ScreenScaffold
import com.cyhao.realmebuds.data.BudsViewModel
import com.cyhao.realmebuds.ui.components.CrownScrollEffect
import com.cyhao.realmebuds.ui.components.DisclaimerDocument
import com.cyhao.realmebuds.ui.components.LegalDocumentList

/** 免责声明：非官方项目、协议来源、使用风险、数据权限、分发渠道与更新说明。 */
@Composable
fun DisclaimerScreen(vm: BudsViewModel, navController: NavHostController) {
    val listState = rememberScalingLazyListState()
    CrownScrollEffect(listState)

    ScreenScaffold(scrollState = listState) { padding ->
        LegalDocumentList(
            document = DisclaimerDocument,
            listState = listState,
            contentPadding = padding,
        )
    }
}
