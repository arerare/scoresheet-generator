package scoresheet.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ScoreConfigTest {
    private fun players(n: Int) = (1..n).map { "Player $it" }

    private fun errorsOf(config: ScoreConfig) = assertFailsWith<ConfigException> { config.resolve() }.errors

    private fun assertError(config: ScoreConfig, fragment: String) {
        val errors = errorsOf(config)
        assertTrue(errors.any { fragment in it }, "Expected an error containing '$fragment', got $errors")
    }

    @Test
    fun `defaults give 10 15 20 25 winner points and named competitions`() {
        val cfg = ScoreConfig(players = players(7), competitions = List(4) { CompetitionInput() }).resolve()
        assertEquals(listOf(10, 15, 20, 25), cfg.winnerPoints)
        assertEquals((1..4).map { "Competition $it" }, cfg.competitions.map { it.name })
        assertEquals(1.0, cfg.shares.first())
        assertEquals(0.2, cfg.shares.last())
        assertEquals(7, cfg.shares.size)
    }

    @Test
    fun `explicit winner points and shares are kept`() {
        val shares = listOf(1.0, 0.8, 0.6, 0.5, 0.4, 0.3, 0.2)
        val cfg = ScoreConfig(
            players = players(7),
            competitions = List(2) { CompetitionInput() },
            winnerPoints = listOf(5, 50),
            shares = shares,
        ).resolve()
        assertEquals(listOf(5, 50), cfg.winnerPoints)
        assertEquals(shares, cfg.shares)
    }

    @Test
    fun `seven players cannot be split into two teams`() =
        assertError(ScoreConfig(players(7), listOf(CompetitionInput("Relay", teams = 2))), "cannot be split evenly")

    @Test
    fun `teams of one player are rejected`() =
        assertError(ScoreConfig(players(4), listOf(CompetitionInput("Relay", teams = 4))), "only 1 player per team")

    @Test
    fun `fewer than two teams is rejected`() =
        assertError(ScoreConfig(players(4), listOf(CompetitionInput("Relay", teams = 1))), "at least 2")

    @Test
    fun `duplicate player names are rejected ignoring case`() =
        assertError(ScoreConfig(listOf("Ada", "ada", "Bo"), listOf(CompetitionInput())), "must be unique")

    @Test
    fun `names that SUMIF would treat as patterns are rejected`() {
        assertError(ScoreConfig(listOf("A*", "Bo"), listOf(CompetitionInput())), "cannot contain")
        assertError(ScoreConfig(listOf(">Ada", "Bo"), listOf(CompetitionInput())), "cannot contain")
    }

    @Test
    fun `needs two players and one competition`() {
        val errors = errorsOf(ScoreConfig(listOf("Solo"), emptyList()))
        assertTrue(errors.any { "at least 2 players" in it })
        assertTrue(errors.any { "at least 1 competition" in it })
    }

    @Test
    fun `invalid and reserved sheet names are rejected`() {
        assertError(ScoreConfig(players(2), listOf(CompetitionInput("A/B"))), "Invalid competition name")
        assertError(ScoreConfig(players(2), listOf(CompetitionInput("x".repeat(32)))), "Invalid competition name")
        assertError(ScoreConfig(players(2), listOf(CompetitionInput("summary"))), "reserved")
        assertError(ScoreConfig(players(2), listOf(CompetitionInput("Quiz"), CompetitionInput("QUIZ"))), "more than once")
    }

    @Test
    fun `shares must match the number of players`() =
        assertError(ScoreConfig(players(3), listOf(CompetitionInput()), shares = listOf(1.0, 0.5)), "'shares' has 2 values")

    @Test
    fun `winner points must match the number of competitions`() =
        assertError(ScoreConfig(players(3), listOf(CompetitionInput()), winnerPoints = listOf(1, 2)), "'winnerPoints' has 2 values")

    @Test
    fun `valid team counts are divisors with at least two per team`() {
        assertEquals(listOf(2, 3), validTeamCounts(6))
        assertEquals(emptyList(), validTeamCounts(7))
        assertEquals(listOf(2, 3, 4, 6), validTeamCounts(12))
    }
}
