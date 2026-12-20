package com.glucolog.app

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.glucolog.app.ui.GlucoLogViewModel
import com.glucolog.app.ui.theme.GlucoLogTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h915dp-xxhdpi")
class GlucoLogScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dailyWeeklyMonthlyViews_thresholdSettings_andMealDetailSheet_workEndToEnd() {
        val vm = GlucoLogViewModel()
        composeRule.setContent {
            GlucoLogTheme {
                val uiState by vm.uiState.collectAsState()
                GlucoLogScreen(
                    state = uiState,
                    onModeChange = vm::setViewMode,
                    onThresholdModeChange = vm::setThresholdMode,
                    onCustomDateRangeChange = vm::setCustomDateRange,
                    onQuickRangeDays = vm::applyQuickRangeDays,
                    onNavigatePeriod = vm::navigatePeriod,
                    onJumpToToday = vm::jumpToToday,
                    onPointClick = { vm.selectRecord(it, openSheet = true) },
                    onDaySelect = vm::selectDayInPeriod,
                    onShowAllPeriod = vm::showAllPeriodRecords,
                    onOpenSelectedMeal = {
                        uiState.selectedRecord?.let { vm.selectRecord(it, openSheet = true) }
                    },
                    onDismissMealSheet = vm::dismissMealDetailSheet,
                    onOpenDriveDialog = vm::openDriveDialog,
                    onDismissDriveDialog = vm::dismissDriveDialog,
                    onSaveDriveConfig = vm::saveDriveConfig,
                    onOpenThresholdDialog = vm::openThresholdDialog,
                    onDismissThresholdDialog = vm::dismissThresholdDialog,
                    onSaveThresholdSettings = vm::saveThresholdSettings
                )
            }
        }

        // 1. Daily view initial state (1시간 뒤 140 기준 + 공복 95 기준)
        composeRule.onNodeWithText("GlucoLog").assertIsDisplayed()
        composeRule.onNodeWithText("시간대별 혈당 추이").assertIsDisplayed()
        composeRule.onNodeWithText("기준선 140 mg/dL").assertIsDisplayed()
        composeRule.onNodeWithText("공복 기준 95 (◆)").assertIsDisplayed()
        composeRule.onNodeWithText("1시간 140").assertIsDisplayed()
        composeRule.onNodeWithText("2시간 120").assertIsDisplayed()

        // Switch threshold quick bar to 2시간 120
        composeRule.onNodeWithText("2시간 120").performClick()
        composeRule.onNodeWithText("기준선 120 mg/dL").assertIsDisplayed()
        composeRule.onAllNodesWithText("120 이하 안정").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("초과 3/6회").assertIsDisplayed()

        // Switch back to 1시간 140
        composeRule.onNodeWithText("1시간 140").performClick()
        composeRule.onNodeWithText("기준선 140 mg/dL").assertIsDisplayed()

        // Open threshold settings sheet and verify controls
        composeRule.onNodeWithTag("btn_threshold_settings").performClick()
        composeRule.onNodeWithText("혈당 기준치 설정").assertIsDisplayed()
        composeRule.onNodeWithText("기본값 복원 (1시간 140 / 2시간 120 / 공복 95)").assertIsDisplayed()
        composeRule.onNodeWithText("적용").performClick()

        // 2. Scroll to the records section and tap the >140 mg/dL lunch reading
        composeRule.onNodeWithTag("gluco_feed")
            .performScrollToNode(hasText("오늘의 혈당·식단 기록 (6건)"))
        composeRule.onNodeWithText("오늘의 혈당·식단 기록 (6건)").assertIsDisplayed()

        composeRule.onNodeWithTag("gluco_feed")
            .performScrollToNode(hasText("164 mg/dL"))
        composeRule.onAllNodesWithText("164 mg/dL").onFirst().performClick()

        // Verify Meal Detail Sheet shows what food was eaten & 140 threshold delta
        composeRule.onNodeWithText("🍽 당시 섭취한 음식").assertIsDisplayed()
        composeRule.onNodeWithText("140 기준 +24 초과").assertIsDisplayed()
        composeRule.onNodeWithText("제육볶음").assertIsDisplayed()
        composeRule.onNodeWithText("백미밥 1공기").assertIsDisplayed()

        // Dismiss sheet
        composeRule.onNodeWithText("확인").performClick()

        // 3. Scroll back to top and switch to Weekly mode
        composeRule.onNodeWithTag("gluco_feed")
            .performScrollToNode(hasText("주별"))
        composeRule.onNodeWithText("주별").performClick()
        composeRule.onNodeWithText("주간 혈당 분포 (월~일)").assertIsDisplayed()

        // 4. Switch to Monthly mode
        composeRule.onNodeWithText("월별").performClick()
        composeRule.onNodeWithText("월간 혈당 추이 (일별 최고·평균)").assertIsDisplayed()
        composeRule.onNodeWithText("월간 일별 140 기준 달성 현황").assertIsDisplayed()

        // 5. Switch to Custom Range ("기간") mode and verify range controls + date-divided list
        composeRule.onNodeWithTag("gluco_feed")
            .performScrollToNode(hasText("기간"))
        composeRule.onNodeWithText("기간").performClick()
        composeRule.onNodeWithText("시작일").assertIsDisplayed()
        composeRule.onNodeWithText("종료일").assertIsDisplayed()
        composeRule.onNodeWithText("최근 7일").assertIsDisplayed()
        composeRule.onNodeWithText("기간별 혈당 추이 (일별 최고·평균)").assertIsDisplayed()
        composeRule.onNodeWithTag("gluco_feed")
            .performScrollToNode(hasText("기간 기록 나열", substring = true))
        composeRule.onNodeWithText("기간 기록 나열", substring = true).assertIsDisplayed()

        // 6. Open Google Drive integration sheet
        composeRule.onNodeWithTag("gluco_feed")
            .performScrollToNode(hasText("가상 데이터 (프로토타입)"))
        composeRule.onNodeWithText("가상 데이터 (프로토타입)").performClick()
        composeRule.onNodeWithText("Google Drive 데이터 연동").assertIsDisplayed()
        composeRule.onNodeWithText("📂 Google Drive / 기기에서 기록표(.xlsx) 열기").assertIsDisplayed()
    }
}
