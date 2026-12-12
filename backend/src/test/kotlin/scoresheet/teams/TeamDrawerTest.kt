package scoresheet.teams

import scoresheet.config.CompetitionInput
import scoresheet.config.ConfigException
import scoresheet.config.ScoreConfig
import scoresheet.config.resolve
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TeamDrawerTest {
    private val drawer = TeamDrawer()

    private fun assertValidPartition(n: Int, teamCounts: List<Int>, draws: List<Teams>) {
        assertEquals(teamCounts.size, draws.size)
        teamCounts.zip(draws).forEach { (t, teams) ->
            assertEquals(t, teams.size)
            assertTrue(teams.all { it.size == n / t })
            assertEquals((0 until n).toList(), teams.flatten().sorted())
        }
    }

    @Test
    fun `15 players in teams of 3 over 7 rounds never repeat a teammate`() {
        // Kirkman's schoolgirl problem: a perfect solution exists.
        val counts = List(7) { 5 }
        val draws = drawer.draw(15, counts, Random(1))
        assertValidPartition(15, counts, draws)
        assertEquals(TeamDrawer.lowerBound(15, counts), TeamDrawer.cost(15, draws))
        val together = TeamDrawer.pairCounts(15, draws)
        assertTrue(together.all { row -> row.all { it <= 1 } })
    }

    @Test
    fun `6 players in 2 teams over 4 rounds spread repeats evenly`() {
        val counts = List(4) { 2 }
        repeat(5) { seed ->
            val draws = drawer.draw(6, counts, Random(seed))
            assertValidPartition(6, counts, draws)
            val max = TeamDrawer.pairCounts(6, draws).maxOf { it.max() }
            assertTrue(max <= 2, "Seed $seed: a pair was together $max times")
        }
    }

    @Test
    fun `mixed team counts give valid partitions without repeats when possible`() {
        // 12 players: 3 teams of 4, then 4 teams of 3. A draw with no repeated teammates exists.
        val counts = listOf(3, 4)
        val draws = drawer.draw(12, counts, Random(7))
        assertValidPartition(12, counts, draws)
        assertEquals(TeamDrawer.lowerBound(12, counts), TeamDrawer.cost(12, draws))
    }

    @Test
    fun `same seed gives the same draw`() {
        val counts = listOf(2, 3, 2)
        assertEquals(drawer.draw(12, counts, Random(42)), drawer.draw(12, counts, Random(42)))
    }

    @Test
    fun `lower bound matches hand calculation`() {
        // 6 players, 2 teams of 3, 4 rounds: 4*2*3 = 24 pair slots over 15 pairs -> 9 pairs twice, 6 once.
        assertEquals(9 * 8L + 6 * 1L, TeamDrawer.lowerBound(6, List(4) { 2 }))
    }

    private val config = ScoreConfig(
        players = listOf("Ada", "Bo", "Cy", "Di", "Ed", "Fi"),
        competitions = listOf(CompetitionInput("Quiz"), CompetitionInput("Relay", 2), CompetitionInput("Charades", 3)),
    ).resolve()

    @Test
    fun `drawTeams reports by name and round-trips through validateDraws`() {
        val result = drawTeams(config, seed = 3)
        assertEquals(listOf("Relay", "Charades"), result.draws.map { it.competition })
        val teams = validateDraws(config, result.draws)
        assertValidPartition(6, listOf(2, 3), teams)
        assertEquals(15, result.report.totalPairs)
        assertEquals(0, result.report.repeatedPairs.size)
        assertTrue(result.report.optimal)
    }

    @Test
    fun `validateDraws rejects tampered draws`() {
        val good = drawTeams(config, seed = 3).draws
        val duplicate = good.map { d -> if (d.competition == "Relay") d.copy(teams = listOf(listOf("Ada", "Ada", "Bo"), listOf("Di", "Ed", "Fi"))) else d }
        val unknown = good.map { d -> if (d.competition == "Relay") d.copy(teams = listOf(listOf("Ada", "Bo", "Zed"), listOf("Di", "Ed", "Fi"))) else d }
        val wrongSize = good.map { d -> if (d.competition == "Relay") d.copy(teams = listOf(listOf("Ada", "Bo"), listOf("Cy", "Di", "Ed", "Fi"))) else d }
        val missing = good.filter { it.competition != "Charades" }
        val extra = good + TeamDraw("Quiz", listOf(listOf("Ada")))
        for (draws in listOf(duplicate, unknown, wrongSize, missing, extra)) {
            assertFailsWith<ConfigException> { validateDraws(config, draws) }
        }
    }
}
