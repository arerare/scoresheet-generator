package scoresheet.excel

import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import scoresheet.config.CompetitionInput
import scoresheet.config.ScoreConfig
import scoresheet.config.resolve
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Builds workbooks, enters places like a user would and lets POI calculate every formula. */
class WorkbookBuilderTest {

    private fun XSSFWorkbook.enter(sheet: String, cell: String, value: Int) {
        val ref = org.apache.poi.ss.util.CellReference(cell)
        getSheet(sheet).getRow(ref.row).getCell(ref.col.toInt()).setCellValue(value.toDouble())
    }

    /** Evaluated value: Int for numbers, String for text, "" for blank. */
    private fun XSSFWorkbook.value(sheet: String, cell: String): Any {
        val ref = org.apache.poi.ss.util.CellReference(cell)
        val c = getSheet(sheet).getRow(ref.row)?.getCell(ref.col.toInt()) ?: return ""
        val v = creationHelper.createFormulaEvaluator().evaluate(c) ?: return ""
        return when (v.cellType) {
            CellType.NUMERIC -> v.numberValue.toInt().also { assertEquals(v.numberValue, it.toDouble(), "$sheet!$cell is not whole") }
            CellType.STRING -> v.stringValue
            CellType.BLANK -> ""
            else -> error("$sheet!$cell evaluated to ${v.cellType}: ${v.formatAsString()}")
        }
    }

    @Test
    fun `points table matches the julebord sheet`() {
        val cfg = ScoreConfig(
            players = (1..7).map { "Player $it" },
            competitions = (1..4).map { CompetitionInput("Competition $it") },
            shares = listOf(1.0, 0.8, 0.6, 0.5, 0.4, 0.3, 0.2),
        ).resolve()
        val wb = WorkbookBuilder(cfg, emptyList()).build()
        assertEquals(listOf("Setup", "Competition 1", "Competition 2", "Competition 3", "Competition 4", "Summary"),
            (0 until wb.numberOfSheets).map { wb.getSheetName(it) })

        val expected = listOf(
            listOf(10, 15, 20, 25),
            listOf(8, 12, 16, 20),
            listOf(6, 9, 12, 15),
            listOf(5, 8, 10, 13),
            listOf(4, 6, 8, 10),
            listOf(3, 5, 6, 8),
            listOf(2, 3, 4, 5),
        )
        expected.forEachIndexed { p, row ->
            row.forEachIndexed { k, points -> assertEquals(points, wb.value("Setup", "${"EFGH"[k]}${3 + p}"), "place ${p + 1}, C${k + 1}") }
        }
    }

    @Test
    fun `individual and team points add up in the summary`() {
        val cfg = ScoreConfig(
            players = listOf("Ada", "Bo", "Cy", "Di", "Ed", "Fi"),
            competitions = listOf(CompetitionInput("Kim's quiz"), CompetitionInput("Relay", teams = 2)),
        ).resolve()
        // Default shares for 6 players: 100, 84, 68, 52, 36, 20 %.
        // Quiz (winner 10):  10, 8, 7, 5, 4, 2.  Relay (winner 15): 15, 13, 10, 8, 5, 3.
        val wb = WorkbookBuilder(cfg, listOf(listOf(listOf(0, 1, 2), listOf(3, 4, 5)))).build()

        // Nothing entered yet: names show, points are blank, no rank.
        assertEquals("Ada", wb.value("Kim's quiz", "A2"))
        assertEquals("", wb.value("Kim's quiz", "C2"))
        assertEquals("", wb.value("Summary", "E2"))

        assertEquals(0, wb.value("Summary", "B9")) // competitions finished

        (0 until 6).forEach { p -> wb.enter("Kim's quiz", "B${2 + p}", p + 1) }
        wb.enter("Relay", "H2", 2) // Team 1: Ada, Bo, Cy

        // Quiz done, Relay half done: totals show, but no rank (and so no podium colours) yet.
        assertEquals(1, wb.value("Summary", "B9"))
        assertEquals(listOf(15, 13, 12, 5, 4, 2), (2..7).map { wb.value("Summary", "D$it") })
        assertEquals(List(6) { "" }, (2..7).map { wb.value("Summary", "E$it") })

        wb.enter("Relay", "H3", 1) // Team 2: Di, Ed, Fi
        assertEquals(2, wb.value("Summary", "B9"))

        assertEquals(listOf(10, 8, 7, 5, 4, 2), (2..7).map { wb.value("Kim's quiz", "C$it") })
        assertEquals("Ada, Bo, Cy", wb.value("Relay", "G2"))
        assertEquals(5, wb.value("Relay", "I2"))  // avg(8, 5, 3) = 5.33
        assertEquals(13, wb.value("Relay", "I3")) // avg(15, 13, 10) = 12.67
        assertEquals(listOf("Team 1", "Team 1", "Team 1", "Team 2", "Team 2", "Team 2"), (2..7).map { wb.value("Relay", "B$it") })
        assertEquals(listOf(5, 5, 5, 13, 13, 13), (2..7).map { wb.value("Relay", "D$it") })

        assertEquals(listOf("Player", "Kim's quiz", "Relay (team)", "Total", "Rank"), (0..4).map { wb.getSheet("Summary").getRow(0).getCell(it).stringCellValue })
        assertEquals(listOf(15, 13, 12, 18, 17, 15), (2..7).map { wb.value("Summary", "D$it") })
        assertEquals(listOf(3, 5, 6, 1, 2, 3), (2..7).map { wb.value("Summary", "E$it") })
    }

    @Test
    fun `rank waits for every competition, including the last place`() {
        val cfg = ScoreConfig(listOf("Ada", "Bo", "Cy"), listOf(CompetitionInput("Quiz"), CompetitionInput("Final"))).resolve()
        val wb = WorkbookBuilder(cfg, emptyList()).build()
        listOf("Quiz", "Final").forEach { sheet ->
            wb.enter(sheet, "B2", 1)
            wb.enter(sheet, "B3", 2)
        }
        assertEquals(0, wb.value("Summary", "B6"))
        assertEquals("", wb.value("Summary", "E2"))
        wb.enter("Quiz", "B4", 3)
        assertEquals(1, wb.value("Summary", "B6"))
        assertEquals("", wb.value("Summary", "E2"))
        wb.enter("Final", "B4", 3)
        assertEquals(2, wb.value("Summary", "B6"))
        assertEquals(listOf(1, 2, 3), (2..4).map { wb.value("Summary", "E$it") })
    }

    @Test
    fun `renaming a player on Setup carries through every sheet`() {
        val cfg = ScoreConfig(listOf("Ada", "Bo"), listOf(CompetitionInput("Quiz"))).resolve()
        val wb = WorkbookBuilder(cfg, emptyList()).build()
        wb.getSheet("Setup").getRow(1).getCell(0).setCellValue("Alice")
        wb.enter("Quiz", "B2", 1)
        assertEquals("Alice", wb.value("Quiz", "A2"))
        assertEquals("Alice", wb.value("Summary", "A2"))
        assertEquals(10, wb.value("Summary", "C2"))
    }

    @Test
    fun `validation, conditional formatting and file output are present`() {
        val cfg = ScoreConfig(
            players = (1..6).map { "P$it" },
            competitions = listOf(CompetitionInput("Quiz"), CompetitionInput("Relay", teams = 3)),
        ).resolve()
        val builder = WorkbookBuilder(cfg, listOf(listOf(listOf(0, 1), listOf(2, 3), listOf(4, 5))))
        val bytes = builder.toBytes()
        val wb = XSSFWorkbook(bytes.inputStream())
        val quiz = wb.getSheet("Quiz")
        val relay = wb.getSheet("Relay")
        assertEquals(1, quiz.dataValidations.size)
        assertEquals(1, relay.dataValidations.size)
        // Quiz: duplicate warning + gold/silver/bronze. Relay: duplicate + podium on team and player tables.
        assertEquals(4, quiz.sheetConditionalFormatting.numConditionalFormattings)
        assertEquals(7, relay.sheetConditionalFormatting.numConditionalFormattings)
        assertTrue(wb.forceFormulaRecalculation)
    }
}
