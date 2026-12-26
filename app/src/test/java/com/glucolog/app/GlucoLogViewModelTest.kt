package com.glucolog.app

import com.glucolog.app.data.drive.GlucoseRepository
import com.glucolog.app.data.mock.MockGlucoseDataProvider
import com.glucolog.app.data.settings.InMemoryThresholdSettingsStore
import com.glucolog.app.model.DataSourceMode
import com.glucolog.app.model.DriveSyncConfig
import com.glucolog.app.model.GLUCOSE_THRESHOLD_MG_DL
import com.glucolog.app.model.GlucoseRecord
import com.glucolog.app.model.MealDetail
import com.glucolog.app.model.MealTiming
import com.glucolog.app.model.ThresholdViewMode
import com.glucolog.app.model.ViewMode
import com.glucolog.app.ui.GlucoLogViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class GlucoLogViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val anchor = LocalDate.now()

    private class FakeRepository(private val anchorDate: LocalDate) : GlucoseRepository {
        var config = DriveSyncConfig()
        var data = MockGlucoseDataProvider().generateDataset(anchorDate)
        var refreshedData: List<GlucoseRecord>? = null

        override suspend fun loadRecords(): Result<List<GlucoseRecord>> = Result.success(data)
        override fun getDriveSyncConfig(): DriveSyncConfig = config
        override fun updateDriveConfig(fileName: String, fileId: String) {
            config = config.copy(driveFileName = fileName, driveFileId = fileId)
        }
        override suspend fun importWorkbookBytes(
            fileName: String,
            bytes: ByteArray,
            documentUri: String
        ): Result<List<GlucoseRecord>> {
            config = config.copy(
                mode = DataSourceMode.GOOGLE_DRIVE,
                driveFileName = fileName,
                persistedDocumentUri = documentUri
            )
            return Result.success(data)
        }
        override suspend fun syncFromGoogleDrive(
            fileIdOrUrl: String,
            accessToken: String,
            fileName: String
        ): Result<List<GlucoseRecord>> {
            config = config.copy(
                mode = DataSourceMode.GOOGLE_DRIVE,
                driveFileId = fileIdOrUrl
            )
            return Result.success(data)
        }
        override suspend fun refreshActiveDriveSource(accessToken: String): Result<List<GlucoseRecord>> {
            val next = refreshedData ?: data
            data = next
            config = config.copy(lastSyncedLabel = "자동 갱신 완료 (${next.size}건)")
            return Result.success(next)
        }
        override suspend fun switchToMockPreview(): Result<List<GlucoseRecord>> = Result.success(data)
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun dailyWeeklyMonthlyModes_filterAndSummarizeCorrectly() {
        val vm = GlucoLogViewModel(FakeRepository(anchor))
        val daily = vm.uiState.value

        assertFalse(daily.isLoading)
        assertEquals(ViewMode.DAILY, daily.viewMode)
        assertEquals(6, daily.periodRecords.size)
        assertNotNull(daily.summary)
        assertEquals(1, daily.summary?.overThresholdCount)
        assertTrue(daily.periodRecords.any { it.glucoseMgDl > GLUCOSE_THRESHOLD_MG_DL })

        vm.setViewMode(ViewMode.WEEKLY)
        val weekly = vm.uiState.value
        assertEquals(ViewMode.WEEKLY, weekly.viewMode)
        assertTrue(weekly.periodRecords.size >= daily.periodRecords.size)

        vm.setViewMode(ViewMode.MONTHLY)
        val monthly = vm.uiState.value
        assertEquals(ViewMode.MONTHLY, monthly.viewMode)
        assertTrue(monthly.periodRecords.size >= weekly.periodRecords.size)
    }

    @Test
    fun customDateRange_filtersInclusiveRangeAndOrdersDates() {
        val vm = GlucoLogViewModel(FakeRepository(anchor))
        val end = anchor
        val start = anchor.minusDays(4)

        // Deliberately pass reversed dates to verify automatic ordering
        vm.setCustomDateRange(end, start)
        val rangeState = vm.uiState.value

        assertEquals(ViewMode.CUSTOM_RANGE, rangeState.viewMode)
        assertEquals(start, rangeState.rangeStartDate)
        assertEquals(end, rangeState.rangeEndDate)
        assertEquals(rangeState.periodRecords.size, rangeState.focusedRecordsForList.size)
        assertTrue(
            rangeState.focusedRecordsForList.all {
                val d = it.timestamp.toLocalDate()
                !d.isBefore(start) && !d.isAfter(end)
            }
        )

        vm.applyQuickRangeDays(14)
        val presetState = vm.uiState.value
        assertEquals(anchor.minusDays(13), presetState.rangeStartDate)
        assertTrue(presetState.focusedRecordsForList.size >= rangeState.focusedRecordsForList.size)
    }

    @Test
    fun thresholdModeSwitching_evaluatesOneHour140_twoHour120_andByTiming() {
        val store = InMemoryThresholdSettingsStore()
        val vm = GlucoLogViewModel(FakeRepository(anchor), store)

        // Default: 1시간 뒤 기준 140 + 공복 95 -> 오늘 공복 95(안정), 164(초과) 총 1건 초과
        assertEquals(ThresholdViewMode.ONE_HOUR, vm.uiState.value.thresholdConfig.activeMode)
        assertEquals(95, vm.uiState.value.thresholdConfig.fastingLimitMgDl)
        assertEquals(1, vm.uiState.value.summary?.overThresholdCount)
        assertEquals("140 이하 안정", vm.uiState.value.summary?.thresholdLabel)

        // 2시간 뒤 기준 120 + 공복 95 -> 오늘 126, 164, 135 총 3건 초과
        vm.setThresholdMode(ThresholdViewMode.TWO_HOUR)
        assertEquals(3, vm.uiState.value.summary?.overThresholdCount)
        assertEquals("120 이하 안정", vm.uiState.value.summary?.thresholdLabel)

        // 시점별 자동 -> 아침(2시간, 126 > 120) + 점심(1시간, 164 > 140) 총 2건 초과
        vm.setThresholdMode(ThresholdViewMode.BY_TIMING)
        assertEquals(2, vm.uiState.value.summary?.overThresholdCount)
        assertEquals("시점별 기준 안정", vm.uiState.value.summary?.thresholdLabel)

        // 공복 기준을 90으로 낮추면 오늘 공복 95도 1시간/2시간 모드와 무관하게 초과 판정됨
        vm.saveThresholdSettings(
            oneHourLimit = 140,
            twoHourLimit = 120,
            fastingLimit = 90,
            activeMode = ThresholdViewMode.ONE_HOUR
        )
        assertEquals(2, vm.uiState.value.summary?.overThresholdCount)
    }

    @Test
    fun saveThresholdSettings_persistsCustomLimitsAndRecomputesSummary() {
        val store = InMemoryThresholdSettingsStore()
        val vm = GlucoLogViewModel(FakeRepository(anchor), store)

        vm.openThresholdDialog()
        assertTrue(vm.uiState.value.showThresholdDialog)

        vm.saveThresholdSettings(
            oneHourLimit = 150,
            twoHourLimit = 130,
            fastingLimit = 105,
            activeMode = ThresholdViewMode.TWO_HOUR
        )

        val state = vm.uiState.value
        assertFalse(state.showThresholdDialog)
        assertEquals(150, store.load().oneHourLimitMgDl)
        assertEquals(130, store.load().twoHourLimitMgDl)
        assertEquals(105, store.load().fastingLimitMgDl)
        assertEquals("130 이하 안정", state.summary?.thresholdLabel)
        // 오늘 데이터(95, 126, 164, 114, 135, 118) 중 130 초과는 164, 135 총 2건
        assertEquals(2, state.summary?.overThresholdCount)
    }

    @Test
    fun selectingGlucosePoint_opensMealDetailWithFoodItems() {
        val vm = GlucoLogViewModel(FakeRepository(anchor))
        val overRecord = vm.uiState.value.periodRecords.first { it.isOverThreshold }

        vm.selectRecord(overRecord, openSheet = true)
        val updated = vm.uiState.value

        assertTrue(updated.showMealDetailSheet)
        assertEquals(overRecord.id, updated.selectedRecord?.id)
        assertNotNull(updated.selectedRecord?.meal)
        assertTrue(updated.selectedRecord?.meal?.foods?.isNotEmpty() == true)

        vm.dismissMealDetailSheet()
        assertFalse(vm.uiState.value.showMealDetailSheet)
    }

    @Test
    fun saveDriveConfig_updatesDriveSkeletonState() {
        val vm = GlucoLogViewModel(FakeRepository(anchor))
        vm.saveDriveConfig("my_blood_sugar.json", "drive_file_123")
        val cfg = vm.uiState.value.driveSyncConfig
        assertEquals("my_blood_sugar.json", cfg.driveFileName)
        assertEquals("drive_file_123", cfg.driveFileId)
    }

    @Test
    fun refreshDriveData_fetchesNewerRecordsAndAdvancesAnchorDate() {
        val repo = FakeRepository(anchor)
        repo.config = DriveSyncConfig(
            mode = DataSourceMode.GOOGLE_DRIVE,
            persistedDocumentUri = "content://com.google.android.apps.docs.storage/document/123"
        )
        val newDate = anchor.plusDays(1)
        val extraRecord = GlucoseRecord(
            id = "new_rec_1",
            timestamp = newDate.atTime(9, 30),
            glucoseMgDl = 128,
            timing = MealTiming.POST_BREAKFAST,
            meal = MealDetail(title = "새 아침 기록", foods = listOf("계란", "샌드위치")),
            postMealHours = 1
        )
        repo.refreshedData = repo.data + extraRecord

        val vm = GlucoLogViewModel(repo)
        val state = vm.uiState.value

        assertEquals(repo.refreshedData?.size, state.allRecords.size)
        assertEquals(newDate, state.anchorDate)
        assertTrue(state.driveSyncConfig.canAutoRefresh)
        assertTrue(state.driveSyncConfig.lastSyncedLabel.contains("자동 갱신 완료"))
    }
}
