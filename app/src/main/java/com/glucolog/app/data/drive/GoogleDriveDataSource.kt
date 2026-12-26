package com.glucolog.app.data.drive

import android.content.Context
import android.net.Uri
import com.glucolog.app.data.mock.MockGlucoseDataProvider
import com.glucolog.app.model.DataSourceMode
import com.glucolog.app.model.DriveSyncConfig
import com.glucolog.app.model.GlucoseRecord
import com.glucolog.app.model.MealDetail
import com.glucolog.app.model.MealTiming
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

interface GlucoseRepository {
    suspend fun loadRecords(): Result<List<GlucoseRecord>>
    fun getDriveSyncConfig(): DriveSyncConfig
    fun updateDriveConfig(fileName: String, fileId: String)
    suspend fun importWorkbookBytes(
        fileName: String,
        bytes: ByteArray,
        documentUri: String = ""
    ): Result<List<GlucoseRecord>>
    suspend fun syncFromGoogleDrive(
        fileIdOrUrl: String,
        accessToken: String = "",
        fileName: String = ""
    ): Result<List<GlucoseRecord>>
    suspend fun refreshActiveDriveSource(accessToken: String = ""): Result<List<GlucoseRecord>>
    suspend fun switchToMockPreview(): Result<List<GlucoseRecord>>
}

object DrivePayloadAutoParser {
    fun parse(bytes: ByteArray): List<GlucoseRecord> {
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            return ExcelGlucoseWorkbookParser.parse(bytes)
        }
        val text = bytes.toString(StandardCharsets.UTF_8)
        return GlucoseDrivePayloadParser.parseJson(text)
    }
}

/**
 * Google Drive에 저장된 혈당/식단 JSON 파일 파싱기.
 */
object GlucoseDrivePayloadParser {

    fun parseJson(rawJson: String): List<GlucoseRecord> {
        val trimmed = rawJson.trim()
        val array = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val root = JSONObject(trimmed)
            root.optJSONArray("records") ?: JSONArray()
        }

        val result = ArrayList<GlucoseRecord>(array.length())
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val timestamp = LocalDateTime.parse(item.getString("timestamp"))
            val glucose = item.getInt("glucose")
            val timing = runCatching {
                MealTiming.valueOf(item.optString("timing", "POST_LUNCH"))
            }.getOrDefault(MealTiming.POST_LUNCH)
            val postMealHours = if (item.has("postMealHours") && !item.isNull("postMealHours")) {
                item.getInt("postMealHours")
            } else {
                null
            }

            val mealObj = item.optJSONObject("meal")
            val meal = mealObj?.let { m ->
                val foodsArr = m.optJSONArray("foods") ?: JSONArray()
                val foods = buildList {
                    for (j in 0 until foodsArr.length()) {
                        add(foodsArr.getString(j))
                    }
                }
                MealDetail(
                    title = m.optString("title", "식사 기록"),
                    foods = foods,
                    carbsGrams = if (m.has("carbsGrams") && !m.isNull("carbsGrams")) m.getInt("carbsGrams") else null,
                    caloriesKcal = if (m.has("caloriesKcal") && !m.isNull("caloriesKcal")) m.getInt("caloriesKcal") else null,
                    note = m.optString("note", "")
                )
            }

            result.add(
                GlucoseRecord(
                    id = item.optString("id", "drive_$i"),
                    timestamp = timestamp,
                    glucoseMgDl = glucose,
                    timing = timing,
                    meal = meal,
                    postMealHours = postMealHours
                )
            )
        }
        return result.sortedBy { it.timestamp }
    }

    const val SAMPLE_SCHEMA_JSON: String = """{
  "version": 1,
  "records": [
    {
      "id": "rec_001",
      "timestamp": "2026-11-30T13:20:00",
      "glucose": 156,
      "timing": "POST_LUNCH",
      "postMealHours": 1,
      "meal": {
        "title": "제육덮밥 점심 식사",
        "foods": ["제육볶음", "백미밥 1공기", "계란국", "배추김치"],
        "carbsGrams": 78,
        "caloriesKcal": 680,
        "note": "달콤한 양념과 백미 위주 식단으로 140 기준선 초과"
      }
    }
  ]
}"""
}

object GoogleDriveLinkParser {
    private val FILE_PATH_REGEX = Regex("""/d/([a-zA-Z0-9_-]{10,})""")
    private val ID_PARAM_REGEX = Regex("""[?&]id=([a-zA-Z0-9_-]{10,})""")
    private val RAW_ID_REGEX = Regex("""^[a-zA-Z0-9_-]{15,}$""")

    data class ParsedDriveRef(
        val fileId: String,
        val isGoogleSpreadsheetUrl: Boolean
    )

    fun parse(input: String): ParsedDriveRef? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        val isSheet = trimmed.contains("docs.google.com/spreadsheets", ignoreCase = true)

        val pathMatch = FILE_PATH_REGEX.find(trimmed)
        if (pathMatch != null) {
            return ParsedDriveRef(pathMatch.groupValues[1], isSheet)
        }
        val queryMatch = ID_PARAM_REGEX.find(trimmed)
        if (queryMatch != null) {
            return ParsedDriveRef(queryMatch.groupValues[1], isSheet)
        }
        if (RAW_ID_REGEX.matches(trimmed)) {
            return ParsedDriveRef(trimmed, isSheet)
        }
        return null
    }
}

/**
 * Google Drive에서 .xlsx 또는 JSON 파일을 다운로드하는 클라이언트.
 * - OAuth Access Token이 있으면 Drive REST API v3 (`alt=media` 및 Google Sheets export)를 사용합니다.
 * - 토큰 없이 링크 공유된 파일은 Google Drive / Google Sheets 공개 다운로드 URL로 내려받습니다.
 */
class GoogleDriveWorkbookClient {

    suspend fun downloadWorkbookBytes(
        fileIdOrUrl: String,
        accessToken: String = ""
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        val parsed = GoogleDriveLinkParser.parse(fileIdOrUrl)
            ?: return@withContext Result.failure(
                IllegalArgumentException("올바른 Google Drive 링크 또는 File ID를 입력해 주세요.")
            )

        val fileId = parsed.fileId
        val token = accessToken.trim()

        try {
            if (token.isNotEmpty()) {
                val mediaUrl = "https://www.googleapis.com/drive/v3/files/$fileId?alt=media"
                val first = httpGetBytes(mediaUrl, token)
                if (first.isSuccess) {
                    val bytes = first.getOrThrow()
                    if (looksLikeWorkbookOrJson(bytes)) return@withContext Result.success(bytes)
                }

                // If native Google Sheet, export as xlsx
                val exportUrl =
                    "https://www.googleapis.com/drive/v3/files/$fileId/export?mimeType=application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                val exported = httpGetBytes(exportUrl, token)
                if (exported.isSuccess && looksLikeWorkbookOrJson(exported.getOrThrow())) {
                    return@withContext exported
                }
                return@withContext Result.failure(
                    first.exceptionOrNull() ?: exported.exceptionOrNull()
                    ?: IllegalStateException("Google Drive API에서 파일을 가져오지 못했습니다.")
                )
            }

            // Link-shared download path (no OAuth token required for "anyone with link")
            val primaryUrl = if (parsed.isGoogleSpreadsheetUrl) {
                "https://docs.google.com/spreadsheets/d/$fileId/export?format=xlsx"
            } else {
                "https://drive.google.com/uc?export=download&id=$fileId"
            }

            val primaryResult = httpGetBytes(primaryUrl)
            if (primaryResult.isSuccess && looksLikeWorkbookOrJson(primaryResult.getOrThrow())) {
                return@withContext primaryResult
            }

            // Fallback to Google Sheets export if Drive file was actually a Spreadsheet
            if (!parsed.isGoogleSpreadsheetUrl) {
                val sheetExportUrl = "https://docs.google.com/spreadsheets/d/$fileId/export?format=xlsx"
                val sheetResult = httpGetBytes(sheetExportUrl)
                if (sheetResult.isSuccess && looksLikeWorkbookOrJson(sheetResult.getOrThrow())) {
                    return@withContext sheetResult
                }
            }

            Result.failure(
                IllegalStateException(
                    "파일을 내려받지 못했습니다. 드라이브 파일이 '링크가 있는 모든 사용자 보기'로 공유되어 있는지 확인하거나, 아래 'Google Drive / 기기에서 파일 선택' 버튼을 사용해 주세요."
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun looksLikeWorkbookOrJson(bytes: ByteArray): Boolean {
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            return true
        }
        val prefix = bytes.take(64).toByteArray().toString(StandardCharsets.UTF_8).trimStart()
        return prefix.startsWith("{") || prefix.startsWith("[")
    }

    private fun httpGetBytes(urlString: String, accessToken: String = ""): Result<ByteArray> {
        var currentUrl = urlString
        for (redirectCount in 0..4) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    useCaches = false
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    setRequestProperty("Cache-Control", "no-cache")
                    setRequestProperty("Pragma", "no-cache")
                    if (accessToken.isNotEmpty()) {
                        setRequestProperty("Authorization", "Bearer $accessToken")
                    }
                }
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                    if (!location.isNullOrBlank()) {
                        currentUrl = location
                        continue
                    }
                }
                if (code !in 200..299) {
                    return Result.failure(IllegalStateException("Google Drive HTTP 오류 ($code)"))
                }
                val bytes = connection.inputStream.use { it.readBytes() }
                return Result.success(bytes)
            } finally {
                connection?.disconnect()
            }
        }
        return Result.failure(IllegalStateException("Google Drive 리디렉션 횟수를 초과했습니다."))
    }
}

interface DriveCacheStore {
    fun loadConfig(): DriveSyncConfig
    fun saveConfig(config: DriveSyncConfig)
    fun loadCachedBytes(): ByteArray?
    fun saveCachedBytes(bytes: ByteArray)
    fun clearCachedBytes()
}

class InMemoryDriveCacheStore(
    private var config: DriveSyncConfig = DriveSyncConfig(),
    private var cachedBytes: ByteArray? = null
) : DriveCacheStore {
    override fun loadConfig(): DriveSyncConfig = config
    override fun saveConfig(config: DriveSyncConfig) {
        this.config = config
    }
    override fun loadCachedBytes(): ByteArray? = cachedBytes
    override fun saveCachedBytes(bytes: ByteArray) {
        cachedBytes = bytes
    }
    override fun clearCachedBytes() {
        cachedBytes = null
    }
}

class LocalDriveCacheStore(context: Context) : DriveCacheStore {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("glucolog_drive_prefs", Context.MODE_PRIVATE)
    private val cacheFile = File(appContext.filesDir, "drive_workbook_cache.bin")

    override fun loadConfig(): DriveSyncConfig {
        val modeName = prefs.getString(KEY_MODE, DataSourceMode.MOCK_PREVIEW.name)
        val mode = runCatching { DataSourceMode.valueOf(modeName ?: "") }
            .getOrDefault(DataSourceMode.MOCK_PREVIEW)
        return DriveSyncConfig(
            mode = mode,
            driveFileName = prefs.getString(KEY_FILE_NAME, "0-식단_혈당_기록표_20261024-1130.xlsx")
                ?: "0-식단_혈당_기록표_20261024-1130.xlsx",
            driveFileId = prefs.getString(KEY_FILE_ID, "") ?: "",
            persistedDocumentUri = prefs.getString(KEY_DOCUMENT_URI, "") ?: "",
            lastSyncedLabel = prefs.getString(KEY_LAST_SYNCED, "로컬 가상 데이터 로드됨")
                ?: "로컬 가상 데이터 로드됨"
        )
    }

    override fun saveConfig(config: DriveSyncConfig) {
        prefs.edit()
            .putString(KEY_MODE, config.mode.name)
            .putString(KEY_FILE_NAME, config.driveFileName)
            .putString(KEY_FILE_ID, config.driveFileId)
            .putString(KEY_DOCUMENT_URI, config.persistedDocumentUri)
            .putString(KEY_LAST_SYNCED, config.lastSyncedLabel)
            .apply()
    }

    override fun loadCachedBytes(): ByteArray? {
        if (!cacheFile.exists()) return null
        return runCatching { cacheFile.readBytes() }.getOrNull()
    }

    override fun saveCachedBytes(bytes: ByteArray) {
        cacheFile.writeBytes(bytes)
    }

    override fun clearCachedBytes() {
        if (cacheFile.exists()) {
            cacheFile.delete()
        }
    }

    private companion object {
        const val KEY_MODE = "drive_mode"
        const val KEY_FILE_NAME = "drive_file_name"
        const val KEY_FILE_ID = "drive_file_id"
        const val KEY_DOCUMENT_URI = "drive_document_uri"
        const val KEY_LAST_SYNCED = "drive_last_synced"
    }
}

interface DocumentUriReader {
    suspend fun readBytes(uriString: String): Result<ByteArray>
}

class NoOpDocumentUriReader : DocumentUriReader {
    override suspend fun readBytes(uriString: String): Result<ByteArray> {
        return Result.failure(IllegalStateException("문서 URI 리더가 설정되지 않았습니다."))
    }
}

class ContentResolverDocumentUriReader(context: Context) : DocumentUriReader {
    private val appContext = context.applicationContext

    override suspend fun readBytes(uriString: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(uriString)
            appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("연동된 Google Drive 파일을 다시 열 수 없습니다. 파일을 다시 선택해 주세요.")
        }
    }
}

class HybridGlucoseRepository(
    private val mockDataProvider: MockGlucoseDataProvider = MockGlucoseDataProvider(),
    private val driveClient: GoogleDriveWorkbookClient = GoogleDriveWorkbookClient(),
    private val cacheStore: DriveCacheStore = InMemoryDriveCacheStore(),
    private val documentUriReader: DocumentUriReader = NoOpDocumentUriReader()
) : GlucoseRepository {

    private var cachedRecords: List<GlucoseRecord>? = null
    private var syncConfig = cacheStore.loadConfig()
    private val syncTimeFormatter = DateTimeFormatter.ofPattern("M/d HH:mm")

    override suspend fun loadRecords(): Result<List<GlucoseRecord>> {
        if (syncConfig.mode == DataSourceMode.GOOGLE_DRIVE) {
            val savedBytes = cacheStore.loadCachedBytes()
            if (savedBytes != null) {
                val parsed = runCatching { DrivePayloadAutoParser.parse(savedBytes) }.getOrNull()
                if (!parsed.isNullOrEmpty()) {
                    cachedRecords = parsed
                    return Result.success(parsed)
                }
            }
        }

        val records = cachedRecords ?: mockDataProvider.generateDataset().also {
            cachedRecords = it
        }
        return Result.success(records)
    }

    override fun getDriveSyncConfig(): DriveSyncConfig = syncConfig

    override fun updateDriveConfig(fileName: String, fileId: String) {
        syncConfig = syncConfig.copy(
            driveFileName = fileName.ifBlank { "0-식단_혈당_기록표_20261024-1130.xlsx" },
            driveFileId = fileId.trim()
        )
        cacheStore.saveConfig(syncConfig)
    }

    override suspend fun importWorkbookBytes(
        fileName: String,
        bytes: ByteArray,
        documentUri: String
    ): Result<List<GlucoseRecord>> = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = DrivePayloadAutoParser.parse(bytes)
            require(parsed.isNotEmpty()) {
                "파일에서 유효한 혈당 기록을 찾지 못했습니다. (날짜/구분/식단/혈당 열을 확인해 주세요)"
            }
            cacheStore.saveCachedBytes(bytes)
            cachedRecords = parsed
            syncConfig = syncConfig.copy(
                mode = DataSourceMode.GOOGLE_DRIVE,
                driveFileName = fileName.ifBlank { syncConfig.driveFileName },
                persistedDocumentUri = documentUri.trim(),
                lastSyncedLabel = "연동 완료 (${parsed.size}건 · ${LocalDateTime.now().format(syncTimeFormatter)})"
            )
            cacheStore.saveConfig(syncConfig)
            parsed
        }
    }

    override suspend fun syncFromGoogleDrive(
        fileIdOrUrl: String,
        accessToken: String,
        fileName: String
    ): Result<List<GlucoseRecord>> {
        val target = fileIdOrUrl.ifBlank { syncConfig.driveFileId }
        return driveClient.downloadWorkbookBytes(target, accessToken).mapCatching { bytes ->
            val parsed = DrivePayloadAutoParser.parse(bytes)
            require(parsed.isNotEmpty()) {
                "Google Drive 파일에서 유효한 혈당 기록을 찾지 못했습니다."
            }
            cacheStore.saveCachedBytes(bytes)
            cachedRecords = parsed
            syncConfig = syncConfig.copy(
                mode = DataSourceMode.GOOGLE_DRIVE,
                driveFileName = fileName.ifBlank { syncConfig.driveFileName },
                driveFileId = target.trim(),
                persistedDocumentUri = "",
                lastSyncedLabel = "Drive 동기화 완료 (${parsed.size}건 · ${LocalDateTime.now().format(syncTimeFormatter)})"
            )
            cacheStore.saveConfig(syncConfig)
            parsed
        }
    }

    override suspend fun refreshActiveDriveSource(accessToken: String): Result<List<GlucoseRecord>> {
        if (syncConfig.mode != DataSourceMode.GOOGLE_DRIVE) {
            return loadRecords()
        }
        if (syncConfig.persistedDocumentUri.isNotBlank()) {
            return documentUriReader.readBytes(syncConfig.persistedDocumentUri).mapCatching { bytes ->
                val parsed = DrivePayloadAutoParser.parse(bytes)
                require(parsed.isNotEmpty()) {
                    "연동된 파일에서 유효한 혈당 기록을 찾지 못했습니다."
                }
                cacheStore.saveCachedBytes(bytes)
                cachedRecords = parsed
                syncConfig = syncConfig.copy(
                    lastSyncedLabel = "자동 갱신 완료 (${parsed.size}건 · ${LocalDateTime.now().format(syncTimeFormatter)})"
                )
                cacheStore.saveConfig(syncConfig)
                parsed
            }
        }
        if (syncConfig.driveFileId.isNotBlank()) {
            return syncFromGoogleDrive(
                fileIdOrUrl = syncConfig.driveFileId,
                accessToken = accessToken,
                fileName = syncConfig.driveFileName
            )
        }
        return Result.failure(
            IllegalStateException("자동 갱신할 Drive 링크 또는 파일 권한 정보가 없습니다. 파일을 다시 선택하거나 링크를 등록해 주세요.")
        )
    }

    override suspend fun switchToMockPreview(): Result<List<GlucoseRecord>> {
        cacheStore.clearCachedBytes()
        val records = mockDataProvider.generateDataset()
        cachedRecords = records
        syncConfig = syncConfig.copy(
            mode = DataSourceMode.MOCK_PREVIEW,
            persistedDocumentUri = "",
            lastSyncedLabel = "로컬 가상 데이터 로드됨"
        )
        cacheStore.saveConfig(syncConfig)
        return Result.success(records)
    }
}
