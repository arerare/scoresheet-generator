package scoresheet

import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.content.staticResources
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import scoresheet.api.ErrorResponse
import scoresheet.api.apiRoutes
import scoresheet.config.ConfigException

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    embeddedServer(Netty, port = port, module = Application::module).start(wait = true)
}

fun Application.module() {
    install(CallLogging)
    install(ContentNegotiation) {
        json(Json { ignoreUnknownKeys = true })
    }
    install(StatusPages) {
        exception<ConfigException> { call, e ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse(e.errors))
        }
        exception<BadRequestException> { call, e ->
            val detail = generateSequence(e as Throwable) { it.cause }.last().message
            call.respond(HttpStatusCode.BadRequest, ErrorResponse(listOf("Invalid request: $detail")))
        }
    }
    routing {
        apiRoutes()
        // The React app, bundled into the jar by the Gradle build.
        staticResources("/", "static")
    }
}
