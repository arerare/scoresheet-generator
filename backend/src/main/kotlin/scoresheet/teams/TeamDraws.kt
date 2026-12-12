package scoresheet.teams

import kotlinx.serialization.Serializable
import scoresheet.config.ConfigException
import scoresheet.config.ResolvedConfig
import kotlin.random.Random

/** The teams of one team competition, by player name. */
@Serializable
data class TeamDraw(
    val competition: String,
    val teams: List<List<String>>,
)

@Serializable
data class PairCount(val playerA: String, val playerB: String, val times: Int)

/** How often players ended up on the same team across all team competitions. */
@Serializable
data class TeamReport(
    /** Pairs on the same team more than once, most frequent first. */
    val repeatedPairs: List<PairCount>,
    /** Highest number of times any pair is on the same team. */
    val maxTimesTogether: Int,
    val pairsNeverTogether: Int,
    val totalPairs: Int,
    /** True when the draw reaches the theoretical lower bound, so no better spread exists. */
    val optimal: Boolean,
)

@Serializable
data class DrawResult(
    val seed: Long,
    val draws: List<TeamDraw>,
    val report: TeamReport,
)

/** Draws teams for every team competition in [config], reproducibly from [seed]. */
fun drawTeams(config: ResolvedConfig, seed: Long, drawer: TeamDrawer = TeamDrawer()): DrawResult {
    val teamComps = config.teamCompetitions
    val drawn = drawer.draw(config.playerCount, teamComps.map { it.teams!! }, Random(seed))
    val draws = teamComps.zip(drawn) { comp, teams ->
        TeamDraw(comp.name, teams.map { team -> team.map { config.players[it] } })
    }
    return DrawResult(seed, draws, report(config, drawn))
}

fun report(config: ResolvedConfig, draws: List<Teams>): TeamReport {
    val n = config.playerCount
    val counts = TeamDrawer.pairCounts(n, draws)
    val repeated = mutableListOf<PairCount>()
    var never = 0
    var max = 0
    for (a in 0 until n) for (b in a + 1 until n) {
        val c = counts[a][b]
        if (c > 1) repeated += PairCount(config.players[a], config.players[b], c)
        if (c == 0) never++
        if (c > max) max = c
    }
    val bound = TeamDrawer.lowerBound(n, config.teamCompetitions.map { it.teams!! })
    return TeamReport(
        repeatedPairs = repeated.sortedByDescending { it.times },
        maxTimesTogether = max,
        pairsNeverTogether = never,
        totalPairs = n * (n - 1) / 2,
        optimal = TeamDrawer.cost(n, draws) == bound,
    )
}

/**
 * Checks draws sent back by the client (e.g. after a preview) against [config] and converts them to
 * player indexes, in team-competition order. Throws [ConfigException] if they don't fit.
 */
fun validateDraws(config: ResolvedConfig, draws: List<TeamDraw>): List<Teams> {
    val errors = mutableListOf<String>()
    val index = config.players.withIndex().associate { (i, name) -> name to i }
    val byName = draws.groupBy { it.competition }
    val teamComps = config.teamCompetitions

    draws.map { it.competition }.filter { name -> teamComps.none { it.name == name } }.distinct().forEach {
        errors += "The team draw has teams for '$it', which is not a team competition."
    }

    val result = teamComps.map { comp ->
        val found = byName[comp.name].orEmpty()
        if (found.size != 1) {
            errors += if (found.isEmpty()) "Teams are missing for '${comp.name}'. Draw the teams again."
            else "'${comp.name}' has more than one team draw."
            return@map emptyList()
        }
        val teams = found.single().teams
        val size = config.playerCount / comp.teams!!
        if (teams.size != comp.teams || teams.any { it.size != size }) {
            errors += "'${comp.name}' must have ${comp.teams} teams of $size players. Draw the teams again."
            return@map emptyList()
        }
        val all = teams.flatten()
        val unknown = all.filter { it !in index }.distinct()
        if (unknown.isNotEmpty()) errors += "'${comp.name}': unknown players in the teams: ${unknown.joinToString()}. Draw the teams again."
        if (all.toSet().size != all.size || unknown.isEmpty() && all.size != config.playerCount) {
            errors += "'${comp.name}': every player must be on exactly one team. Draw the teams again."
        }
        teams.map { team -> team.map { index[it] ?: -1 } }
    }
    if (errors.isNotEmpty()) throw ConfigException(errors)
    return result
}
