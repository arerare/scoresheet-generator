package scoresheet.excel

import org.apache.poi.ss.usermodel.BorderStyle
import org.apache.poi.ss.usermodel.DataValidationConstraint.OperatorType
import org.apache.poi.ss.usermodel.FillPatternType
import org.apache.poi.ss.usermodel.HorizontalAlignment
import org.apache.poi.ss.usermodel.VerticalAlignment
import org.apache.poi.ss.util.CellRangeAddress
import org.apache.poi.ss.util.CellRangeAddressList
import org.apache.poi.ss.util.CellReference
import org.apache.poi.xssf.usermodel.XSSFCell
import org.apache.poi.xssf.usermodel.XSSFCellStyle
import org.apache.poi.xssf.usermodel.XSSFColor
import org.apache.poi.xssf.usermodel.XSSFSheet
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import scoresheet.config.Competition
import scoresheet.config.ResolvedConfig
import scoresheet.teams.Teams
import java.io.ByteArrayOutputStream

/**
 * Builds the score-sheet workbook. Everything in it is plain Excel formulas: no macros.
 *
 * Sheets: `Setup` (player names and points table), one sheet per competition, `Summary`.
 * All row/column numbers below are 1-based, like in Excel.
 */
class WorkbookBuilder(
    private val config: ResolvedConfig,
    /** Teams for each team competition, in the order of [ResolvedConfig.teamCompetitions]. */
    private val teamDraws: List<Teams>,
) {
    private val wb = XSSFWorkbook()
    private val styles = Styles(wb)
    private val n = config.playerCount
    private val lastPlayerRow = FIRST_ROW + n - 1

    init {
        require(teamDraws.size == config.teamCompetitions.size) { "One team draw is needed per team competition." }
    }

    fun build(): XSSFWorkbook {
        buildSetup()
        val teamsByCompetition = config.teamCompetitions.zip(teamDraws).toMap()
        val sheets = config.competitions.mapIndexed { k, comp ->
            val teams = teamsByCompetition[comp]
            if (teams == null) buildIndividualSheet(k, comp) else buildTeamSheet(k, comp, teams)
        }
        buildSummary(sheets)
        wb.forceFormulaRecalculation = true
        return wb
    }

    fun toBytes(): ByteArray = build().use { book ->
        ByteArrayOutputStream().also { book.write(it) }.toByteArray()
    }

    // --- Setup -------------------------------------------------------------------

    private fun buildSetup() {
        val ws = wb.createSheet(SETUP)
        val compCount = config.competitions.size
        header(ws, listOf("Players"))
        config.players.forEachIndexed { i, name -> ws.set(FIRST_ROW + i, 1, name, styles.input) }

        header(ws, listOf("Place", "Share") + (1..compCount).map { "C$it" }, startCol = 3)
        ws.set(2, 3, "Winner points", styles.boldBorder)
        ws.set(2, 4, null, styles.border)
        config.winnerPoints.forEachIndexed { k, points -> ws.set(2, POINTS_FIRST_COL + k, points, styles.inputBold) }
        for (p in 0 until n) {
            val r = POINTS_FIRST_ROW + p
            ws.set(r, 3, p + 1, styles.center)
            ws.set(r, 4, config.shares[p], styles.inputPercent)
            for (k in 0 until compCount) {
                val col = col(POINTS_FIRST_COL + k)
                ws.formula(r, POINTS_FIRST_COL + k, "ROUND($col\$2*\$D$r,0)", styles.center)
            }
        }

        ws.width(1, 20); ws.width(2, 3); ws.width(3, 14)
        for (c in 4 until POINTS_FIRST_COL + compCount) ws.width(c, 9)
        var row = POINTS_FIRST_ROW + n + 1
        note(ws, row++, "Player names can be changed here – they are used on every sheet.")
        note(ws, row++, "Winner points and shares (yellow cells) can be changed too.")
        if (config.teamCompetitions.isNotEmpty()) {
            note(ws, row, "Teams were drawn in advance and are fixed. For new teams, generate a new sheet.")
        }
    }

    /** Absolute range of the points column for competition [k] on Setup. */
    private fun pointsRange(k: Int): String {
        val col = col(POINTS_FIRST_COL + k)
        return "$SETUP!\$$col\$$POINTS_FIRST_ROW:\$$col\$${POINTS_FIRST_ROW + n - 1}"
    }

    private fun nameFormula(r: Int) = "IF($SETUP!A$r=\"\",\"\",$SETUP!A$r)"

    // --- Competition sheets ------------------------------------------------------

    /** What the Summary needs from a competition sheet. */
    private data class CompetitionSheet(
        /** Column with each player's points, rows [FIRST_ROW]..lastPlayerRow. */
        val pointsColumn: String,
        /** Where places are entered, e.g. "B2:B8". */
        val placeRange: String,
        /** Number of places to enter before the competition is finished. */
        val placeCount: Int,
    )

    /** Player | Place | Points. */
    private fun buildIndividualSheet(k: Int, comp: Competition): CompetitionSheet {
        val ws = wb.createSheet(comp.name)
        val pts = pointsRange(k)
        header(ws, listOf("Player", "Place", "Points"))
        for (i in 0 until n) {
            val r = FIRST_ROW + i
            ws.formula(r, 1, nameFormula(r), styles.border)
            ws.set(r, 2, null, styles.input)
            ws.formula(r, 3, "IF(B$r=\"\",\"\",INDEX($pts,B$r))", styles.boldCenter)
        }
        placeValidation(ws, "B", FIRST_ROW, lastPlayerRow, n)
        duplicatePlaceWarning(ws, "B", FIRST_ROW, lastPlayerRow)
        podium(ws, "A$FIRST_ROW:C$lastPlayerRow", "\$B$FIRST_ROW")
        ws.width(1, 20); ws.width(2, 9); ws.width(3, 9)
        ws.createFreezePane(0, 1)
        note(ws, lastPlayerRow + 2, "The winner gets ${config.winnerPoints[k]} points. Enter each player's place (1–$n).")
        note(ws, lastPlayerRow + 3, "Red place = the same place has been given twice.")
        return CompetitionSheet("C", "\$B\$$FIRST_ROW:\$B\$$lastPlayerRow", n)
    }

    /**
     * Left: player table (Player | Team | Place | Points), filled from the team table.
     * Right: team table (Team | Members | Place | Points per player) where places are entered.
     * Each member gets the average points of the places the team covers.
     */
    private fun buildTeamSheet(k: Int, comp: Competition, teams: Teams): CompetitionSheet {
        val t = teams.size
        val size = n / t
        val lastTeamRow = FIRST_ROW + t - 1
        val ws = wb.createSheet(comp.name)
        val pts = pointsRange(k)
        val teamOf = teams.withIndex().flatMap { (ti, team) -> team.map { it to ti } }.toMap()

        // Team table in F:I
        header(ws, listOf("Team", "Members", "Place", "Points per player"), startCol = 6)
        teams.forEachIndexed { ti, team ->
            val r = FIRST_ROW + ti
            ws.set(r, 6, "Team ${ti + 1}", styles.border)
            ws.formula(r, 7, team.joinToString("&\", \"&") { "$SETUP!A${FIRST_ROW + it}" }, styles.border)
            ws.set(r, 8, null, styles.input)
            val members = (1..size).joinToString(",") { m -> "INDEX($pts,(H$r-1)*$size+$m)" }
            ws.formula(r, 9, "IF(H$r=\"\",\"\",ROUND(AVERAGE($members),0))", styles.boldCenter)
        }
        placeValidation(ws, "H", FIRST_ROW, lastTeamRow, t)
        duplicatePlaceWarning(ws, "H", FIRST_ROW, lastTeamRow)
        podium(ws, "F$FIRST_ROW:I$lastTeamRow", "\$H$FIRST_ROW")

        // Player table in A:D
        header(ws, listOf("Player", "Team", "Place", "Points"))
        for (p in 0 until n) {
            val r = FIRST_ROW + p
            val teamRow = FIRST_ROW + teamOf.getValue(p)
            ws.formula(r, 1, nameFormula(r), styles.border)
            ws.set(r, 2, "Team ${teamOf.getValue(p) + 1}", styles.center)
            ws.formula(r, 3, "IF(\$H\$$teamRow=\"\",\"\",\$H\$$teamRow)", styles.center)
            ws.formula(r, 4, "IF(\$I\$$teamRow=\"\",\"\",\$I\$$teamRow)", styles.boldCenter)
        }
        podium(ws, "A$FIRST_ROW:D$lastPlayerRow", "\$C$FIRST_ROW")

        listOf(20, 9, 9, 9, 3, 9, 40, 9, 17).forEachIndexed { i, w -> ws.width(i + 1, w) }
        ws.createFreezePane(0, 1)
        var row = maxOf(lastPlayerRow, lastTeamRow) + 2
        note(ws, row++, "Team competition: $t teams of $size players. Enter each team's place (1–$t) in the team table on the right.")
        note(ws, row++, "Each player gets the average points for the places their team covers (e.g. the winning team: places 1–$size).")
        note(ws, row, "Red place = the same place has been given twice.")
        return CompetitionSheet("D", "\$H\$$FIRST_ROW:\$H\$$lastTeamRow", t)
    }

    // --- Summary -----------------------------------------------------------------

    /**
     * Totals per player by name. Rank (and with it the gold/silver/bronze highlight) stays blank until
     * every competition has all its places entered, so the podium isn't shown before the end.
     */
    private fun buildSummary(sheets: List<CompetitionSheet>) {
        val ws = wb.createSheet(SUMMARY)
        val compCount = config.competitions.size
        val headings = config.competitions.map { it.name + if (it.isTeam) " (team)" else "" }
        header(ws, listOf("Player") + headings + listOf("Total", "Rank"))
        val lastCompCol = col(1 + compCount)
        val totalCol = col(2 + compCount)
        val rankCol = col(3 + compCount)
        val statusRow = lastPlayerRow + 2
        val finished = "\$B\$$statusRow"
        for (i in 0 until n) {
            val r = FIRST_ROW + i
            ws.formula(r, 1, nameFormula(r), styles.border)
            config.competitions.forEachIndexed { k, comp ->
                val sheet = sheetRef(comp.name)
                val pc = sheets[k].pointsColumn
                ws.formula(
                    r, 2 + k,
                    "SUMIF($sheet!\$A\$$FIRST_ROW:\$A\$$lastPlayerRow,\$A$r,$sheet!\$$pc\$$FIRST_ROW:\$$pc\$$lastPlayerRow)",
                    styles.center,
                )
            }
            ws.formula(r, 2 + compCount, "SUM(B$r:$lastCompCol$r)", styles.total)
            ws.formula(
                r, 3 + compCount,
                "IF($finished<$compCount,\"\",RANK($totalCol$r,\$$totalCol\$$FIRST_ROW:\$$totalCol\$$lastPlayerRow))",
                styles.center,
            )
        }
        podium(ws, "A$FIRST_ROW:$rankCol$lastPlayerRow", "\$$rankCol$FIRST_ROW")
        ws.width(1, 20)
        headings.forEachIndexed { k, h -> ws.width(2 + k, maxOf(8, h.length + 2)) }
        ws.width(2 + compCount, 9)
        ws.width(3 + compCount, 9)
        ws.createFreezePane(1, 1)
        // A competition counts as finished when every place on its sheet is filled in.
        ws.set(statusRow, 1, "Competitions finished", styles.boldBorder)
        ws.formula(
            statusRow, 2,
            config.competitions.zip(sheets).joinToString("+") { (comp, sheet) ->
                "(COUNT(${sheetRef(comp.name)}!${sheet.placeRange})=${sheet.placeCount})"
            },
            styles.boldCenter,
        )
        ws.set(statusRow, 3, "of $compCount", styles.border)
        note(ws, statusRow + 2, "Adds up each player's points from every competition by name.")
        note(ws, statusRow + 3, "Rank and the gold, silver and bronze highlight appear when all competitions are finished.")
    }

    // --- Helpers -----------------------------------------------------------------

    private fun header(ws: XSSFSheet, texts: List<String>, row: Int = 1, startCol: Int = 1) =
        texts.forEachIndexed { i, text -> ws.set(row, startCol + i, text, styles.header) }

    private fun note(ws: XSSFSheet, row: Int, text: String) = ws.set(row, 1, text, styles.note)

    /** Gold (bold), silver and bronze background for place 1, 2 and 3. */
    private fun podium(ws: XSSFSheet, range: String, placeCell: String) {
        val cf = ws.sheetConditionalFormatting
        val regions = arrayOf(CellRangeAddress.valueOf(range))
        listOf(GOLD to true, SILVER to false, BRONZE to false).forEachIndexed { i, (color, bold) ->
            val rule = cf.createConditionalFormattingRule("$placeCell=${i + 1}")
            rule.createPatternFormatting().apply {
                setFillBackgroundColor(color.xssf())
                fillPattern = FillPatternType.SOLID_FOREGROUND.code
            }
            if (bold) rule.createFontFormatting().setFontStyle(false, true)
            cf.addConditionalFormatting(regions, rule)
        }
    }

    /** Red background when the same place is entered more than once. Added before [podium] so it wins. */
    private fun duplicatePlaceWarning(ws: XSSFSheet, col: String, first: Int, last: Int) {
        val cf = ws.sheetConditionalFormatting
        val rule = cf.createConditionalFormattingRule(
            "AND($col$first<>\"\",COUNTIF(\$$col\$$first:\$$col\$$last,$col$first)>1)",
        )
        rule.createPatternFormatting().apply {
            setFillBackgroundColor(RED.xssf())
            fillPattern = FillPatternType.SOLID_FOREGROUND.code
        }
        cf.addConditionalFormatting(arrayOf(CellRangeAddress.valueOf("$col$first:$col$last")), rule)
    }

    private fun placeValidation(ws: XSSFSheet, col: String, first: Int, last: Int, max: Int) {
        val helper = ws.dataValidationHelper
        val constraint = helper.createIntegerConstraint(OperatorType.BETWEEN, "1", "$max")
        val colIndex = CellReference.convertColStringToIndex(col)
        val validation = helper.createValidation(constraint, CellRangeAddressList(first - 1, last - 1, colIndex, colIndex))
        validation.showErrorBox = true
        validation.emptyCellAllowed = true
        validation.createErrorBox("Invalid place", "Enter a place from 1 to $max.")
        ws.addValidationData(validation)
    }

    private fun XSSFSheet.cellAt(row: Int, col: Int): XSSFCell =
        (getRow(row - 1) ?: createRow(row - 1)).let { it.getCell(col - 1) ?: it.createCell(col - 1) }

    private fun XSSFSheet.set(row: Int, col: Int, value: Any?, style: XSSFCellStyle) {
        val cell = cellAt(row, col)
        when (value) {
            null -> {}
            is String -> cell.setCellValue(value)
            is Int -> cell.setCellValue(value.toDouble())
            is Double -> cell.setCellValue(value)
            else -> error("Unsupported value type ${value::class}")
        }
        cell.cellStyle = style
    }

    private fun XSSFSheet.formula(row: Int, col: Int, formula: String, style: XSSFCellStyle) {
        val cell = cellAt(row, col)
        cell.cellFormula = formula
        cell.cellStyle = style
    }

    private fun XSSFSheet.width(col: Int, chars: Int) = setColumnWidth(col - 1, chars * 256)

    private class Styles(private val wb: XSSFWorkbook) {
        private val boldFont = wb.createFont().apply { bold = true }
        private val whiteBoldFont = wb.createFont().apply { bold = true; setColor(WHITE.xssf()) }
        private val italicFont = wb.createFont().apply { italic = true }

        val header = style(fill = HEADER_BLUE, font = whiteBoldFont, center = true)
        val border = style()
        val center = style(center = true)
        val boldBorder = style(font = boldFont)
        val boldCenter = style(font = boldFont, center = true)
        val input = style(fill = INPUT_YELLOW, center = true)
        val inputBold = style(fill = INPUT_YELLOW, font = boldFont, center = true)
        val inputPercent = style(fill = INPUT_YELLOW, center = true).apply {
            dataFormat = wb.createDataFormat().getFormat("0%")
        }
        val total = style(fill = TOTAL_BLUE, font = boldFont, center = true)
        val note: XSSFCellStyle = wb.createCellStyle().apply { setFont(italicFont) }

        private fun style(fill: String? = null, font: org.apache.poi.xssf.usermodel.XSSFFont? = null, center: Boolean = false) =
            wb.createCellStyle().apply {
                fill?.let {
                    setFillForegroundColor(it.xssf())
                    fillPattern = FillPatternType.SOLID_FOREGROUND
                }
                font?.let { setFont(it) }
                borderTop = BorderStyle.THIN
                borderBottom = BorderStyle.THIN
                borderLeft = BorderStyle.THIN
                borderRight = BorderStyle.THIN
                val grey = BORDER_GREY.xssf()
                setTopBorderColor(grey); setBottomBorderColor(grey); setLeftBorderColor(grey); setRightBorderColor(grey)
                alignment = if (center) HorizontalAlignment.CENTER else HorizontalAlignment.LEFT
                verticalAlignment = VerticalAlignment.CENTER
            }
    }

    companion object {
        const val SETUP = "Setup"
        const val SUMMARY = "Summary"
        const val FIRST_ROW = 2          // first data row in every table
        const val POINTS_FIRST_ROW = 3   // row for place 1 in the points table on Setup
        const val POINTS_FIRST_COL = 5   // column E = points for competition 1 on Setup

        private const val HEADER_BLUE = "1F4E78"
        private const val WHITE = "FFFFFF"
        private const val INPUT_YELLOW = "FFF2CC"
        private const val TOTAL_BLUE = "DDEBF7"
        private const val GOLD = "FFD966"
        private const val SILVER = "D9D9D9"
        private const val BRONZE = "E6B98A"
        private const val RED = "F4B6B6"
        private const val BORDER_GREY = "BFBFBF"

        private fun String.xssf() = XSSFColor(java.util.HexFormat.of().parseHex(this), null)

        fun col(index: Int): String = CellReference.convertNumToColString(index - 1)

        fun sheetRef(name: String) = "'" + name.replace("'", "''") + "'"
    }
}
