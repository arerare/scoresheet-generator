package scoresheet.api

import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable
import scoresheet.config.ScoreConfig
import scoresheet.config.resolve
import scoresheet.excel.WorkbookBuilder
import scoresheet.teams.TeamDraw
import scoresheet.teams.drawTeams
import scoresheet.teams.validateDraws
import kotlin.random.Random

@Serializable
data class WorkbookRequest(
    val config: ScoreConfig,
    /** Teams from a previous /api/draw call. When omitted, teams are drawn from `config.seed` (or randomly). */
    val draws: List<TeamDraw>? = null,
    val fileName: String? = null,
)

@Serializable
data class ErrorResponse(val errors: List<String>)

private val XLSX = ContentType("application", "vnd.openxmlformats-officedocument.spreadsheetml.sheet")

fun Route.apiRoutes() = route("/api") {
    get("/health") { call.respond(mapOf("status" to "ok")) }

    /** Validates the config and draws teams for every team competition. Call again for a redraw. */
    post("/draw") {
        val config = call.receive<ScoreConfig>().resolve()
        call.respond(drawTeams(config, config.seed ?: newSeed()))
    }

    /** Builds the .xlsx file. */
    post("/workbook") {
        val request = call.receive<WorkbookRequest>()
        val config = request.config.resolve()
        val teams = request.draws?.let { validateDraws(config, it) }
            ?: validateDraws(config, drawTeams(config, config.seed ?: newSeed()).draws)
        val bytes = WorkbookBuilder(config, teams).toBytes()
        call.response.header(
            HttpHeaders.ContentDisposition,
            ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, safeFileName(request.fileName)).toString(),
        )
        call.respondBytes(bytes, XLSX)
    }
}

/** Short enough to type, and exact in JavaScript numbers (which lose precision above 2^53). */
fun newSeed(): Long = Random.nextLong(1, 1_000_000_000)

/** Keeps letters, digits, space, dash, underscore and dot; always ends in .xlsx. */
fun safeFileName(name: String?): String {
    val base = name.orEmpty().trim().removeSuffix(".xlsx")
        .filter { it.isLetterOrDigit() || it in " -_." }
        .trim('.', ' ')
        .take(100)
    return (base.ifEmpty { "scoresheet" }) + ".xlsx"
}
