package scoresheet.config

import kotlinx.serialization.Serializable
import kotlin.math.round

/** One competition as sent by the client. `teams == null` means an individual competition. */
@Serializable
data class CompetitionInput(
    val name: String? = null,
    val teams: Int? = null,
)

/**
 * Score-sheet settings as sent by the client.
 *
 * Winner points are either given explicitly ([winnerPoints], one per competition) or computed as
 * [winnerPointsStart] + [winnerPointsIncrement] × competition index.
 * [shares] is the share of the winner's points for each place (1st, 2nd, ...). When omitted it
 * falls evenly from 100 % to 20 %.
 */
@Serializable
data class ScoreConfig(
    val players: List<String> = emptyList(),
    val competitions: List<CompetitionInput> = emptyList(),
    val winnerPointsStart: Int = 10,
    val winnerPointsIncrement: Int = 5,
    val winnerPoints: List<Int>? = null,
    val shares: List<Double>? = null,
    val seed: Long? = null,
)

data class Competition(val name: String, val teams: Int?) {
    val isTeam: Boolean get() = teams != null
}

/** A validated config with all defaults filled in. */
data class ResolvedConfig(
    val players: List<String>,
    val competitions: List<Competition>,
    val winnerPoints: List<Int>,
    val shares: List<Double>,
    val seed: Long?,
) {
    val playerCount: Int get() = players.size
    val teamCompetitions: List<Competition> get() = competitions.filter { it.isTeam }
}

class ConfigException(val errors: List<String>) : RuntimeException(errors.joinToString("; "))

object ConfigLimits {
    const val MAX_PLAYERS = 100
    const val MAX_COMPETITIONS = 50
    const val MAX_SHEET_NAME = 31
    const val MAX_PLAYER_NAME = 100
    val RESERVED_SHEET_NAMES = setOf("Setup", "Summary")
    const val INVALID_SHEET_CHARS = "[]:*?/\\"

    /** Characters that make SUMIF treat a name as a pattern or comparison instead of an exact match. */
    const val INVALID_NAME_CHARS = "*?~"
    const val INVALID_NAME_START = "=<>"
}

/** Default shares: evenly from 100 % for 1st place to 20 % for last place. */
fun defaultShares(playerCount: Int): List<Double> =
    if (playerCount < 2) List(playerCount) { 1.0 }
    else List(playerCount) { p -> round((1 - 0.8 * p / (playerCount - 1)) * 10_000) / 10_000 }

/** Number-of-teams choices that split [playerCount] players into equal teams of at least 2. */
fun validTeamCounts(playerCount: Int): List<Int> =
    (2..playerCount / 2).filter { playerCount % it == 0 }

/** Validates the config and fills in defaults. Throws [ConfigException] listing every problem. */
fun ScoreConfig.resolve(): ResolvedConfig {
    val errors = mutableListOf<String>()

    val names = players.map { it.trim() }
    val n = names.size
    if (n < 2) errors += "There must be at least 2 players."
    if (n > ConfigLimits.MAX_PLAYERS) errors += "There can be at most ${ConfigLimits.MAX_PLAYERS} players."
    if (names.any { it.isEmpty() }) errors += "Player names cannot be empty."
    names.filter { it.length > ConfigLimits.MAX_PLAYER_NAME }.forEach {
        errors += "Player name '${it.take(20)}…' is longer than ${ConfigLimits.MAX_PLAYER_NAME} characters."
    }
    names.filter { name ->
        name.any { it in ConfigLimits.INVALID_NAME_CHARS } || name.firstOrNull()?.let { it in ConfigLimits.INVALID_NAME_START } == true
    }.forEach {
        errors += "Player name '$it' cannot contain ${ConfigLimits.INVALID_NAME_CHARS.toList().joinToString(" ")} " +
            "or start with ${ConfigLimits.INVALID_NAME_START.toList().joinToString(" ")}."
    }
    // Excel's SUMIF matches names case-insensitively, so "Ada" and "ada" would be merged.
    names.filter { it.isNotEmpty() }
        .groupBy { it.lowercase() }
        .filterValues { it.size > 1 }
        .forEach { (_, dupes) -> errors += "Player names must be unique: '${dupes.first()}' appears ${dupes.size} times (case is ignored)." }

    if (competitions.isEmpty()) errors += "There must be at least 1 competition."
    if (competitions.size > ConfigLimits.MAX_COMPETITIONS) {
        errors += "There can be at most ${ConfigLimits.MAX_COMPETITIONS} competitions."
    }

    val resolvedWinnerPoints = if (winnerPoints != null) {
        if (winnerPoints.size != competitions.size) {
            errors += "'winnerPoints' has ${winnerPoints.size} values, but there are ${competitions.size} competitions."
        }
        winnerPoints
    } else {
        List(competitions.size) { winnerPointsStart + winnerPointsIncrement * it }
    }
    if (resolvedWinnerPoints.any { it < 0 }) errors += "Winner points cannot be negative."

    val resolvedShares = if (shares != null) {
        if (shares.size != n) {
            errors += "'shares' has ${shares.size} values, but there are $n players (one share per place)."
        }
        if (shares.any { it < 0 || it > 1 || it.isNaN() }) errors += "Shares must be between 0 and 1 (0 % to 100 %)."
        shares
    } else {
        defaultShares(n)
    }

    val usedNames = ConfigLimits.RESERVED_SHEET_NAMES.map { it.lowercase() }.toMutableSet()
    val resolvedCompetitions = competitions.mapIndexed { i, c ->
        val name = c.name?.trim().takeUnless { it.isNullOrEmpty() } ?: "Competition ${i + 1}"
        val badChars = name.filter { it in ConfigLimits.INVALID_SHEET_CHARS }.toSet()
        if (name.length > ConfigLimits.MAX_SHEET_NAME || badChars.isNotEmpty() || name.startsWith("'") || name.endsWith("'")) {
            errors += "Invalid competition name '$name': at most ${ConfigLimits.MAX_SHEET_NAME} characters, " +
                "none of ${ConfigLimits.INVALID_SHEET_CHARS}, and no ' at the start or end."
        }
        // Excel sheet names are case-insensitive.
        if (!usedNames.add(name.lowercase())) {
            errors += "The competition name '$name' is used more than once or is reserved (Setup, Summary)."
        }
        c.teams?.let { t ->
            when {
                t < 2 -> errors += "'$name': the number of teams must be at least 2."
                n >= 2 && n % t != 0 -> errors += "'$name': $n players cannot be split evenly into $t teams."
                n >= 2 && n / t < 2 -> errors += "'$name': $t teams would give only ${n / t} player per team – use an individual competition instead."
            }
        }
        Competition(name, c.teams)
    }

    if (errors.isNotEmpty()) throw ConfigException(errors)
    return ResolvedConfig(names, resolvedCompetitions, resolvedWinnerPoints, resolvedShares, seed)
}
