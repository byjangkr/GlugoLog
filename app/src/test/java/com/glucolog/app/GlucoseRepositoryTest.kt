package com.glucolog.app

import com.glucolog.app.data.drive.DrivePayloadAutoParser
import com.glucolog.app.data.drive.ExcelGlucoseWorkbookParser
import com.glucolog.app.data.drive.GlucoseDrivePayloadParser
import com.glucolog.app.data.drive.GoogleDriveLinkParser
import com.glucolog.app.data.mock.MockGlucoseDataProvider
import com.glucolog.app.model.GLUCOSE_THRESHOLD_MG_DL
import com.glucolog.app.model.MealTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class GlucoseRepositoryTest {

    @Test
    fun mockProvider_generatesThresholdAndMealDataAcrossDays() {
        val anchor = LocalDate.of(2026, 11, 30)
        val records = MockGlucoseDataProvider().generateDataset(anchor)

        assertTrue("Expected at least 200 mock records", records.size >= 200)
        assertTrue(
            "Expected readings above 140 mg/dL threshold",
            records.any { it.glucoseMgDl > GLUCOSE_THRESHOLD_MG_DL }
        )
        assertTrue(
            "Expected readings at or below 140 mg/dL threshold",
            records.any { it.glucoseMgDl <= GLUCOSE_THRESHOLD_MG_DL }
        )

        val todayRecords = records.filter { it.timestamp.toLocalDate() == anchor }
        assertEquals(6, todayRecords.size)
        assertTrue(todayRecords.all { it.meal != null && it.meal!!.foods.isNotEmpty() })
    }

    @Test
    fun drivePayloadParser_parsesSampleSchemaJson() {
        val parsed = GlucoseDrivePayloadParser.parseJson(GlucoseDrivePayloadParser.SAMPLE_SCHEMA_JSON)
        assertEquals(1, parsed.size)
        val rec = parsed.first()
        assertEquals(156, rec.glucoseMgDl)
        assertEquals(1, rec.postMealHours)
        assertTrue(rec.isOverThreshold)
        assertNotNull(rec.meal)
        assertEquals("제육덮밥 점심 식사", rec.meal?.title)
        assertTrue(rec.meal?.foods?.contains("제육볶음") == true)
    }

    @Test
    fun driveLinkParser_extractsFileIdsFromDriveAndSheetsUrls() {
        val driveFile = GoogleDriveLinkParser.parse(
            "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrStUv/view?usp=sharing"
        )
        assertNotNull(driveFile)
        assertEquals("1AbCdEfGhIjKlMnOpQrStUv", driveFile?.fileId)
        assertFalse(driveFile?.isGoogleSpreadsheetUrl ?: true)

        val sheetFile = GoogleDriveLinkParser.parse(
            "https://docs.google.com/spreadsheets/d/1XyZ9876543210AbCdEfGh/edit#gid=0"
        )
        assertNotNull(sheetFile)
        assertEquals("1XyZ9876543210AbCdEfGh", sheetFile?.fileId)
        assertTrue(sheetFile?.isGoogleSpreadsheetUrl ?: false)
    }

    @Test
    fun excelParser_parsesSyntheticWorkbookWithKoreanScheduleAnd1h2hNotes() {
        val sheetXml = """<?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1"><c r="A1" t="inlineStr"><is><t>임신성 당뇨 · 식단 &amp; 혈당 기록표</t></is></c></row>
                <row r="2"><c r="A2" t="inlineStr"><is><t>2026.10.24 ~ 12.12</t></is></c></row>
                <row r="4">
                  <c r="A4" t="inlineStr"><is><t>날짜</t></is></c>
                  <c r="B4" t="inlineStr"><is><t>구분</t></is></c>
                  <c r="C4" t="inlineStr"><is><t>식단</t></is></c>
                  <c r="D4" t="inlineStr"><is><t>혈당</t></is></c>
                  <c r="E4" t="inlineStr"><is><t>비고</t></is></c>
                </row>
                <row r="5">
                  <c r="A5" t="inlineStr"><is><t>12.3</t></is></c>
                  <c r="B5" t="inlineStr"><is><t>공복</t></is></c>
                  <c r="C5" t="inlineStr"><is><t>-</t></is></c>
                  <c r="D5"><v>110</v></c>
                </row>
                <row r="6">
                  <c r="B6" t="inlineStr"><is><t>아침</t></is></c>
                  <c r="C6" t="inlineStr"><is><t>계란, 샌드위치</t></is></c>
                  <c r="D6"><v>110</v></c>
                  <c r="E6" t="inlineStr"><is><t>2h</t></is></c>
                </row>
                <row r="7">
                  <c r="B7" t="inlineStr"><is><t>점심</t></is></c>
                  <c r="C7" t="inlineStr"><is><t>양배추 &gt; 카레, 돈까스</t></is></c>
                  <c r="D7"><v>145</v></c>
                  <c r="E7" t="inlineStr"><is><t>1h</t></is></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write(sheetXml.toByteArray(StandardCharsets.UTF_8))
            zip.closeEntry()
        }

        val parsed = DrivePayloadAutoParser.parse(baos.toByteArray())
        assertEquals(3, parsed.size)
        assertEquals(MealTiming.FASTING, parsed[0].timing)
        assertEquals(110, parsed[0].glucoseMgDl)
        assertEquals(LocalDate.of(2026, 12, 3), parsed[0].timestamp.toLocalDate())

        assertEquals(2, parsed[1].postMealHours)
        assertEquals(listOf("계란", "샌드위치"), parsed[1].meal?.foods)

        assertEquals(1, parsed[2].postMealHours)
        assertEquals(145, parsed[2].glucoseMgDl)
        assertEquals(listOf("양배추", "카레", "돈까스"), parsed[2].meal?.foods)
    }

    @Test
    fun excelParser_parsesUserRealWorkbookWhenPresent() {
        val realFile = File("""C:\Users\jby\Downloads\0-식단_혈당_기록표_20261024-1130.xlsx""")
        if (!realFile.exists()) return

        val records = realFile.inputStream().use { ExcelGlucoseWorkbookParser.parse(it) }
        assertTrue("Expected > 100 parsed records, got ${records.size}", records.size > 100)

        // Verify 11.30 lunch (감자국, 밥, 깍두기, 김 -> 154)
        val nov30Lunch = records.firstOrNull {
            it.timestamp.toLocalDate() == LocalDate.of(2026, 11, 30) &&
                it.timing == MealTiming.POST_LUNCH
        }
        assertNotNull(nov30Lunch)
        assertEquals(154, nov30Lunch?.glucoseMgDl)
        assertTrue(nov30Lunch?.meal?.foods?.contains("감자국") == true)

        // Verify 12.3 breakfast (2h -> 110) and 12.9 dinner (1h -> 161)
        val dec3Breakfast = records.firstOrNull {
            it.timestamp.toLocalDate() == LocalDate.of(2026, 12, 3) &&
                it.timing == MealTiming.POST_BREAKFAST
        }
        assertEquals(110, dec3Breakfast?.glucoseMgDl)
        assertEquals(2, dec3Breakfast?.postMealHours)

        val dec9Dinner = records.firstOrNull {
            it.timestamp.toLocalDate() == LocalDate.of(2026, 12, 9) &&
                it.timing == MealTiming.POST_DINNER
        }
        assertEquals(161, dec9Dinner?.glucoseMgDl)
        assertEquals(1, dec9Dinner?.postMealHours)
        assertTrue(dec9Dinner?.meal?.foods?.contains("감자튀김") == true)
    }
}
