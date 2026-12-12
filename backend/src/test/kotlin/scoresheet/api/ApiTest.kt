package scoresheet.api

import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import scoresheet.config.CompetitionInput
import scoresheet.config.ScoreConfig
import scoresheet.module
import scoresheet.teams.DrawResult
import scoresheet.teams.TeamDraw
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ApiTest {
    private val config = ScoreConfig(
        players = listOf("Ada", "Bo", "Cy", "Di", "Ed", "Fi"),
        competitions = listOf(CompetitionInput("Quiz"), CompetitionInput("Relay", 2), CompetitionInput("Charades", 3)),
    )

    private fun api(block: suspend ApplicationTestBuilder.(io.ktor.client.HttpClient) -> Unit) = testApplication {
        application { module() }
        val client = createClient { install(ContentNegotiation) { json() } }
        block(client)
    }

    @Test
    fun health() = api { client ->
        assertEquals(HttpStatusCode.OK, client.get("/api/health").status)
    }

    @Test
    fun `draw returns teams for each team competition`() = api { client ->
        val response = client.post("/api/draw") { contentType(ContentType.Application.Json); setBody(config) }
        assertEquals(HttpStatusCode.OK, response.status)
        val result = response.body<DrawResult>()
        assertEquals(listOf("Relay", "Charades"), result.draws.map { it.competition })
        assertEquals(listOf(3, 3), result.draws[0].teams.map { it.size })
        assertEquals(config.players.sorted(), result.draws[1].teams.flatten().sorted())
        assertTrue(result.report.optimal)
    }

    @Test
    fun `seeded draws are reproducible and unseeded redraws differ`() = api { client ->
        suspend fun draw(cfg: ScoreConfig) =
            client.post("/api/draw") { contentType(ContentType.Application.Json); setBody(cfg) }.body<DrawResult>()
        val seeded = config.copy(seed = 99)
        assertEquals(draw(seeded).draws, draw(seeded).draws)
        val seeds = (1..3).map { draw(config).seed }
        assertNotEquals(1, seeds.toSet().size)
        assertTrue(seeds.all { it in 1 until 1_000_000_000 }, "Seeds must stay exact in JavaScript: $seeds")
    }

    @Test
    fun `invalid config returns 400 with all errors`() = api { client ->
        val bad = ScoreConfig(players = listOf("Ada", "Ada", "Bo"), competitions = listOf(CompetitionInput("Relay", 2)))
        val response = client.post("/api/draw") { contentType(ContentType.Application.Json); setBody(bad) }
        assertEquals(HttpStatusCode.BadRequest, response.status)
        val errors = response.body<ErrorResponse>().errors
        assertEquals(2, errors.size, errors.toString())
    }

    @Test
    fun `malformed json returns 400`() = api { client ->
        val response = client.post("/api/draw") { contentType(ContentType.Application.Json); setBody("{\"players\": 5}") }
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertTrue("Invalid request" in response.bodyAsText())
    }

    @Test
    fun `workbook uses the previewed teams`() = api { client ->
        val draw = client.post("/api/draw") { contentType(ContentType.Application.Json); setBody(config) }.body<DrawResult>()
        val response = client.post("/api/workbook") {
            contentType(ContentType.Application.Json)
            setBody(WorkbookRequest(config, draw.draws, fileName = "Christmas party 2026"))
        }
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue("Christmas party 2026.xlsx" in response.headers[HttpHeaders.ContentDisposition].orEmpty())
        val wb = XSSFWorkbook(response.readRawBytes().inputStream())
        assertEquals(listOf("Setup", "Quiz", "Relay", "Charades", "Summary"), (0 until wb.numberOfSheets).map { wb.getSheetName(it) })
        val relay = wb.getSheet("Relay")
        val firstTeam = draw.draws[0].teams[0]
        // The members cell of Team 1 refers to exactly the previewed players on Setup.
        assertEquals(firstTeam.joinToString("&\", \"&") { "Setup!A${2 + config.players.indexOf(it)}" }, relay.getRow(1).getCell(6).cellFormula)
    }

    @Test
    fun `workbook without draws draws teams itself`() = api { client ->
        val response = client.post("/api/workbook") { contentType(ContentType.Application.Json); setBody(WorkbookRequest(config)) }
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue("scoresheet.xlsx" in response.headers[HttpHeaders.ContentDisposition].orEmpty())
    }

    @Test
    fun `workbook rejects draws that don't match the players`() = api { client ->
        val draws = listOf(
            TeamDraw("Relay", listOf(listOf("Ada", "Bo", "Cy"), listOf("Di", "Ed", "Zed"))),
            TeamDraw("Charades", listOf(listOf("Ada", "Bo"), listOf("Cy", "Di"), listOf("Ed", "Fi"))),
        )
        val response = client.post("/api/workbook") { contentType(ContentType.Application.Json); setBody(WorkbookRequest(config, draws)) }
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertTrue("Zed" in response.bodyAsText())
    }

    @Test
    fun `file names are sanitised`() {
        assertEquals("scoresheet.xlsx", safeFileName(null))
        assertEquals("scoresheet.xlsx", safeFileName("../../"))
        assertEquals("party.xlsx", safeFileName("party.xlsx"))
        assertEquals("ab-c_d.xlsx", safeFileName("a/b\"<>-c_d"))
    }
}
