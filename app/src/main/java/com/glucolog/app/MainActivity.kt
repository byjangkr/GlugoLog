package com.glucolog.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glucolog.app.data.drive.ContentResolverDocumentUriReader
import com.glucolog.app.data.drive.HybridGlucoseRepository
import com.glucolog.app.data.drive.LocalDriveCacheStore
import com.glucolog.app.data.settings.SharedPrefsThresholdSettingsStore
import com.glucolog.app.model.PeriodSummary
import com.glucolog.app.model.ThresholdConfig
import com.glucolog.app.model.ThresholdViewMode
import com.glucolog.app.model.ViewMode
import com.glucolog.app.ui.GlucoLogViewModel
import com.glucolog.app.ui.GlucoUiState
import com.glucolog.app.ui.components.DateGroupDividerHeader
import com.glucolog.app.ui.components.DriveSyncDialog
import com.glucolog.app.ui.components.GlucoseChartCard
import com.glucolog.app.ui.components.GlucoseRecordListItem
import com.glucolog.app.ui.components.MealDetailBottomSheet
import com.glucolog.app.ui.components.SelectedMealPreviewCard
import com.glucolog.app.ui.components.ThresholdSettingsBottomSheet
import com.glucolog.app.ui.theme.GlucoColors
import com.glucolog.app.ui.theme.GlucoLogTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val vm: GlucoLogViewModel by viewModels {
        GlucoLogViewModel.Factory(
            repository = HybridGlucoseRepository(
                cacheStore = LocalDriveCacheStore(applicationContext),
                documentUriReader = ContentResolverDocumentUriReader(applicationContext)
            ),
            thresholdStore = SharedPrefsThresholdSettingsStore(applicationContext)
        )
    }

    private val openWorkbookLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val fileName = resolveDisplayName(uri) ?: "drive_glucose_log.xlsx"
        val bytes = runCatching {
            contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes != null) {
            vm.importWorkbookFromPicker(fileName, bytes, uri.toString())
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshDriveData(silent = true, force = false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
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
                    onPickDriveFile = {
                        openWorkbookLauncher.launch(
                            arrayOf(
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/vnd.ms-excel",
                                "application/json",
                                "*/*"
                            )
                        )
                    },
                    onSyncByLink = vm::syncFromGoogleDriveLink,
                    onRefreshDrive = { vm.refreshDriveData(silent = false, force = true) },
                    onSaveDriveConfig = vm::saveDriveConfig,
                    onSwitchToMock = vm::switchToMockPreview,
                    onOpenThresholdDialog = vm::openThresholdDialog,
                    onDismissThresholdDialog = vm::dismissThresholdDialog,
                    onSaveThresholdSettings = vm::saveThresholdSettings
                )
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()
    }
}

@Composable
fun GlucoLogScreen(
    state: GlucoUiState,
    onModeChange: (ViewMode) -> Unit,
    onThresholdModeChange: (ThresholdViewMode) -> Unit = {},
    onCustomDateRangeChange: (LocalDate, LocalDate) -> Unit = { _, _ -> },
    onQuickRangeDays: (Int) -> Unit = {},
    onNavigatePeriod: (Int) -> Unit,
    onJumpToToday: () -> Unit,
    onPointClick: (com.glucolog.app.model.GlucoseRecord) -> Unit,
    onDaySelect: (java.time.LocalDate) -> Unit,
    onShowAllPeriod: () -> Unit,
    onOpenSelectedMeal: () -> Unit,
    onDismissMealSheet: () -> Unit,
    onOpenDriveDialog: () -> Unit,
    onDismissDriveDialog: () -> Unit,
    onPickDriveFile: () -> Unit = {},
    onSyncByLink: (String, String, String) -> Unit = { _, _, _ -> },
    onRefreshDrive: () -> Unit = {},
    onSaveDriveConfig: (String, String) -> Unit,
    onSwitchToMock: () -> Unit = {},
    onOpenThresholdDialog: () -> Unit = {},
    onDismissThresholdDialog: () -> Unit = {},
    onSaveThresholdSettings: (Int, Int, Int, ThresholdViewMode) -> Unit = { _, _, _, _ -> }
) {
    Scaffold(
        containerColor = GlucoColors.Background
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = GlucoColors.TealPrimary)
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding())
                .testTag("gluco_feed"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top bar with icon + Drive status pill + quick refresh button
            item {
                GlucoTopHeader(
                    syncLabel = state.driveSyncConfig.mode.label,
                    canRefresh = state.driveSyncConfig.canAutoRefresh,
                    isRefreshing = state.isAutoRefreshing || state.isDriveSyncing,
                    onDriveClick = onOpenDriveDialog,
                    onRefreshClick = onRefreshDrive
                )
            }

            // View Mode Tabs: 일별 / 주별 / 월별
            item {
                ViewModeSegmentedBar(
                    selectedMode = state.viewMode,
                    onModeChange = onModeChange
                )
            }

            // Threshold quick switcher: 1시간 뒤(140) / 2시간 뒤(120) / 시점별 자동 + 기준 설정
            item {
                ThresholdQuickControlBar(
                    config = state.thresholdConfig,
                    onModeSelect = onThresholdModeChange,
                    onOpenSettings = onOpenThresholdDialog
                )
            }

            // Period navigator or Custom Date Range card
            item {
                if (state.viewMode == ViewMode.CUSTOM_RANGE) {
                    CustomDateRangeCard(
                        startDate = state.rangeStartDate,
                        endDate = state.rangeEndDate,
                        onRangeChange = onCustomDateRangeChange,
                        onQuickPreset = onQuickRangeDays
                    )
                } else {
                    PeriodNavigatorRow(
                        title = state.periodTitle,
                        onPrevious = { onNavigatePeriod(-1) },
                        onNext = { onNavigatePeriod(1) },
                        onToday = onJumpToToday
                    )
                }
            }

            // Summary KPI cards
            state.summary?.let { summary ->
                item {
                    SummaryMetricsRow(
                        summary = summary,
                        thresholdConfig = state.thresholdConfig
                    )
                }
            }

            // Interactive Glucose Chart with configurable threshold lines
            item {
                GlucoseChartCard(
                    viewMode = state.viewMode,
                    anchorDate = state.anchorDate,
                    rangeStartDate = state.rangeStartDate,
                    rangeEndDate = state.rangeEndDate,
                    records = state.periodRecords,
                    selectedRecord = state.selectedRecord,
                    selectedDayInPeriod = state.selectedDayInPeriod,
                    thresholdConfig = state.thresholdConfig,
                    onPointClick = onPointClick,
                    onDaySelect = onDaySelect
                )
            }

            // Highlighted selected point -> what food was eaten
            state.selectedRecord?.let { selected ->
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "선택한 수치의 식단 정보",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = GlucoColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        SelectedMealPreviewCard(
                            record = selected,
                            thresholdConfig = state.thresholdConfig,
                            onOpenDetail = onOpenSelectedMeal
                        )
                    }
                }
            }

            // Section header for records list
            val groupedByDate = state.focusedRecordsForList
                .groupBy { it.timestamp.toLocalDate() }
                .toSortedMap()
            val showDateDividers = state.viewMode == ViewMode.CUSTOM_RANGE || groupedByDate.size > 1

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val listTitle = when (state.viewMode) {
                        ViewMode.DAILY -> "오늘의 혈당·식단 기록 (${state.focusedRecordsForList.size}건)"
                        ViewMode.WEEKLY, ViewMode.MONTHLY -> {
                            if (groupedByDate.size > 1) {
                                "전체 기록 나열 (${state.focusedRecordsForList.size}건)"
                            } else {
                                val d = state.selectedDayInPeriod
                                "${d.monthValue}월 ${d.dayOfMonth}일 기록 (${state.focusedRecordsForList.size}건)"
                            }
                        }
                        ViewMode.CUSTOM_RANGE -> {
                            if (state.focusedRecordsForList.size < state.periodRecords.size && groupedByDate.size == 1) {
                                val d = state.selectedDayInPeriod
                                "${d.monthValue}월 ${d.dayOfMonth}일 기록 (${state.focusedRecordsForList.size}건)"
                            } else {
                                "기간 기록 나열 (${state.focusedRecordsForList.size}건)"
                            }
                        }
                    }
                    Text(
                        text = listTitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlucoColors.TextPrimary
                    )

                    if (state.viewMode != ViewMode.DAILY &&
                        state.focusedRecordsForList.size < state.periodRecords.size
                    ) {
                        TextButton(onClick = onShowAllPeriod) {
                            Text(
                                text = "전체 보기 (${state.periodRecords.size})",
                                fontSize = 12.sp,
                                color = GlucoColors.TealPrimary
                            )
                        }
                    }
                }
            }

            if (state.focusedRecordsForList.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = GlucoColors.Surface
                    ) {
                        Text(
                            text = "선택한 기간에 기록이 없습니다.",
                            modifier = Modifier.padding(20.dp),
                            textAlign = TextAlign.Center,
                            color = GlucoColors.TextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
            } else if (showDateDividers) {
                groupedByDate.forEach { (date, dayRecords) ->
                    item(key = "date_header_$date") {
                        DateGroupDividerHeader(
                            date = date,
                            dayRecords = dayRecords,
                            thresholdConfig = state.thresholdConfig
                        )
                    }
                    items(dayRecords, key = { it.id }) { record ->
                        GlucoseRecordListItem(
                            record = record,
                            thresholdConfig = state.thresholdConfig,
                            isSelected = state.selectedRecord?.id == record.id,
                            onClick = { onPointClick(record) }
                        )
                    }
                }
            } else {
                items(state.focusedRecordsForList, key = { it.id }) { record ->
                    GlucoseRecordListItem(
                        record = record,
                        thresholdConfig = state.thresholdConfig,
                        isSelected = state.selectedRecord?.id == record.id,
                        onClick = { onPointClick(record) }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (state.showMealDetailSheet && state.selectedRecord != null) {
        MealDetailBottomSheet(
            record = state.selectedRecord,
            thresholdConfig = state.thresholdConfig,
            onDismiss = onDismissMealSheet
        )
    }

    if (state.showDriveDialog) {
        DriveSyncDialog(
            config = state.driveSyncConfig,
            isSyncing = state.isDriveSyncing || state.isAutoRefreshing,
            statusMessage = state.driveStatusMessage,
            onDismiss = onDismissDriveDialog,
            onPickDriveFile = onPickDriveFile,
            onSyncByLink = onSyncByLink,
            onRefreshNow = onRefreshDrive,
            onSave = onSaveDriveConfig,
            onSwitchToMock = onSwitchToMock
        )
    }

    if (state.showThresholdDialog) {
        ThresholdSettingsBottomSheet(
            config = state.thresholdConfig,
            onDismiss = onDismissThresholdDialog,
            onSave = onSaveThresholdSettings
        )
    }
}

@Composable
private fun GlucoTopHeader(
    syncLabel: String,
    canRefresh: Boolean = false,
    isRefreshing: Boolean = false,
    onDriveClick: () -> Unit,
    onRefreshClick: () -> Unit = {}
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_adaptive_layer),
                contentDescription = "GlucoLog 앱 아이콘",
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "GlucoLog",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = GlucoColors.TextPrimary
                )
                Text(
                    text = "혈당 · 식단 리포트",
                    fontSize = 11.5.sp,
                    color = GlucoColors.TextMuted
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (canRefresh) {
                Surface(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(enabled = !isRefreshing) { onRefreshClick() }
                        .testTag("btn_drive_refresh"),
                    shape = CircleShape,
                    color = GlucoColors.Surface,
                    shadowElevation = 1.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = GlucoColors.TealPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Google Drive 새로고침",
                                modifier = Modifier.size(18.dp),
                                tint = GlucoColors.TealDark
                            )
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onDriveClick() },
                shape = RoundedCornerShape(20.dp),
                color = GlucoColors.Surface,
                shadowElevation = 1.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(GlucoColors.TealPrimary)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = syncLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlucoColors.TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewModeSegmentedBar(
    selectedMode: ViewMode,
    onModeChange: (ViewMode) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = GlucoColors.SurfaceMuted
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ViewMode.entries.forEach { mode ->
                val isSelected = mode == selectedMode
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onModeChange(mode) },
                    shape = RoundedCornerShape(11.dp),
                    color = if (isSelected) GlucoColors.TealPrimary else Color.Transparent,
                    shadowElevation = if (isSelected) 2.dp else 0.dp
                ) {
                    Text(
                        text = mode.label,
                        modifier = Modifier.padding(vertical = 9.dp),
                        textAlign = TextAlign.Center,
                        fontSize = 13.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) Color.White else GlucoColors.TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun ThresholdQuickControlBar(
    config: ThresholdConfig,
    onModeSelect: (ThresholdViewMode) -> Unit,
    onOpenSettings: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = GlucoColors.Surface,
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ThresholdViewMode.entries.forEach { mode ->
                val isSelected = mode == config.activeMode
                val label = when (mode) {
                    ThresholdViewMode.ONE_HOUR -> "1시간 ${config.oneHourLimitMgDl}"
                    ThresholdViewMode.TWO_HOUR -> "2시간 ${config.twoHourLimitMgDl}"
                    ThresholdViewMode.BY_TIMING -> "시점별 자동"
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onModeSelect(mode) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) GlucoColors.TealContainer else GlucoColors.Background
                ) {
                    Text(
                        text = label,
                        modifier = Modifier
                            .then(
                                if (isSelected) {
                                    Modifier.border(
                                        1.dp,
                                        GlucoColors.TealPrimary,
                                        RoundedCornerShape(10.dp)
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .padding(vertical = 7.dp),
                        textAlign = TextAlign.Center,
                        fontSize = 11.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) GlucoColors.TealDark else GlucoColors.TextSecondary
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onOpenSettings() }
                    .testTag("btn_threshold_settings"),
                shape = RoundedCornerShape(10.dp),
                color = GlucoColors.SurfaceMuted
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "기준치 설정",
                        modifier = Modifier.size(14.dp),
                        tint = GlucoColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "설정",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlucoColors.TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun PeriodNavigatorRow(
    title: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = GlucoColors.Surface,
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onPrevious) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "이전 기간",
                    tint = GlucoColors.TextPrimary
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlucoColors.TextPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onToday() },
                    shape = RoundedCornerShape(8.dp),
                    color = GlucoColors.TealContainer
                ) {
                    Text(
                        text = "오늘",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlucoColors.TealDark
                    )
                }
            }

            IconButton(onClick = onNext) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "다음 기간",
                    tint = GlucoColors.TextPrimary
                )
            }
        }
    }
}

@Composable
private fun SummaryMetricsRow(
    summary: PeriodSummary,
    thresholdConfig: ThresholdConfig
) {
    val primaryLine = thresholdConfig.chartPrimaryLineMgDl()
    val avgOver = summary.average > primaryLine
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MetricCard(
            title = "평균 혈당",
            value = "${summary.average}",
            unit = "mg/dL",
            accentColor = if (avgOver) GlucoColors.OverRed else GlucoColors.TealPrimary,
            modifier = Modifier.weight(1f)
        )
        MetricCard(
            title = summary.thresholdLabel,
            value = "${summary.withinThresholdRatePercent}%",
            unit = "초과 ${summary.overThresholdCount}/${summary.totalCount}회",
            accentColor = if (summary.overThresholdCount == 0) GlucoColors.SafeGreen else GlucoColors.ThresholdLine,
            modifier = Modifier.weight(1f)
        )
        MetricCard(
            title = "최저 / 최고",
            value = "${summary.min}~${summary.max}",
            unit = "mg/dL",
            accentColor = if (summary.max > primaryLine) GlucoColors.OverRed else GlucoColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MetricCard(
    title: String,
    value: String,
    unit: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = GlucoColors.Surface,
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp)) {
            Text(
                text = title,
                fontSize = 11.sp,
                color = GlucoColors.TextMuted
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = value,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accentColor
            )
            Text(
                text = unit,
                fontSize = 10.5.sp,
                color = GlucoColors.TextSecondary
            )
        }
    }
}


private val pickerButtonDateFormatter = DateTimeFormatter.ofPattern("yyyy.M.d (E)", Locale.KOREAN)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomDateRangeCard(
    startDate: LocalDate,
    endDate: LocalDate,
    onRangeChange: (LocalDate, LocalDate) -> Unit,
    onQuickPreset: (Int) -> Unit
) {
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = GlucoColors.Surface,
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DateSelectChip(
                    label = "시작일",
                    date = startDate,
                    onClick = { pickingStart = true },
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "~",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlucoColors.TextMuted
                )
                DateSelectChip(
                    label = "종료일",
                    date = endDate,
                    onClick = { pickingEnd = true },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val presets = listOf(
                    "최근 7일" to 7,
                    "14일" to 14,
                    "30일" to 30,
                    "전체 기간" to 0
                )
                presets.forEach { (title, days) ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { onQuickPreset(days) },
                        shape = RoundedCornerShape(9.dp),
                        color = GlucoColors.Background
                    ) {
                        Text(
                            text = title,
                            modifier = Modifier.padding(vertical = 7.dp),
                            textAlign = TextAlign.Center,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlucoColors.TealDark
                        )
                    }
                }
            }
        }
    }

    if (pickingStart || pickingEnd) {
        val initialDate = if (pickingStart) startDate else endDate
        val initialMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

        DatePickerDialog(
            onDismissRequest = {
                pickingStart = false
                pickingEnd = false
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedMillis = pickerState.selectedDateMillis
                        if (selectedMillis != null) {
                            val chosen = Instant.ofEpochMilli(selectedMillis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            if (pickingStart) {
                                onRangeChange(chosen, endDate)
                            } else {
                                onRangeChange(startDate, chosen)
                            }
                        }
                        pickingStart = false
                        pickingEnd = false
                    }
                ) {
                    Text("선택", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pickingStart = false
                        pickingEnd = false
                    }
                ) {
                    Text("취소")
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun DateSelectChip(
    label: String,
    date: LocalDate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(11.dp),
        color = GlucoColors.TealContainer.copy(alpha = 0.45f)
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, GlucoColors.TealPrimary.copy(alpha = 0.35f), RoundedCornerShape(11.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = GlucoColors.TealDark
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = date.format(pickerButtonDateFormatter),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = GlucoColors.TextPrimary
            )
        }
    }
}
