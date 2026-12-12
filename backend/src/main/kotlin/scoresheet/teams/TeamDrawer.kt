package scoresheet.teams

import kotlin.math.exp
import kotlin.math.pow
import kotlin.random.Random

/** Teams for one competition: each team is a list of player indexes. */
typealias Teams = List<List<Int>>

/**
 * Draws teams for several team competitions so that players share a team as rarely as possible.
 *
 * Minimises the sum of c³ over all player pairs, where c is how many times the pair is on the same
 * team. The cubic weight makes the draw avoid repeats completely when possible and otherwise spread
 * them evenly instead of piling them on a few pairs.
 *
 * The search is simulated annealing: random swaps of two players between teams in one competition,
 * occasionally accepting a worse result early on to escape dead ends. It stops as soon as it reaches
 * the theoretical lower bound.
 */
class TeamDrawer(
    private val restarts: Int = 20,
    private val iterations: Int = 30_000,
    private val tempStart: Double = 3.0,
    private val tempEnd: Double = 0.05,
) {
    /**
     * @param playerCount number of players (indexes 0 until playerCount)
     * @param teamCounts number of teams for each team competition; each must divide [playerCount]
     * @return one [Teams] per entry in [teamCounts]
     */
    fun draw(playerCount: Int, teamCounts: List<Int>, random: Random): List<Teams> {
        if (teamCounts.isEmpty()) return emptyList()
        val n = playerCount
        require(teamCounts.all { it >= 2 && n % it == 0 }) { "Every team count must be ≥ 2 and divide $n." }
        val bound = lowerBound(n, teamCounts)

        var best: List<IntArray>? = null
        var bestCost = Long.MAX_VALUE

        repeat(restarts) {
            // assignment[k][player] = team number in team competition k
            val assignment = teamCounts.map { t -> randomAssignment(n, t, random) }
            val together = Array(n) { IntArray(n) }
            for (row in assignment) {
                for (a in 0 until n) for (b in a + 1 until n) {
                    if (row[a] == row[b]) {
                        together[a][b]++
                        together[b][a]++
                    }
                }
            }
            var cost = 0L
            for (a in 0 until n) for (b in a + 1 until n) cost += weight(together[a][b])
            var roundBestCost = cost
            var roundBest = assignment.map { it.copyOf() }

            for (i in 0 until iterations) {
                if (cost == bound) break
                val temp = tempStart * (tempEnd / tempStart).pow(i.toDouble() / iterations)
                val row = assignment[random.nextInt(assignment.size)]
                val a = random.nextInt(n)
                var b = random.nextInt(n - 1)
                if (b >= a) b++
                val teamA = row[a]
                val teamB = row[b]
                if (teamA == teamB) continue

                // Cost change when a moves from team A to B and b from B to A.
                var delta = 0L
                for (x in 0 until n) {
                    if (x == a || x == b) continue
                    if (row[x] == teamA) {
                        delta += weight(together[a][x] - 1) - weight(together[a][x]) +
                            weight(together[b][x] + 1) - weight(together[b][x])
                    } else if (row[x] == teamB) {
                        delta += weight(together[b][x] - 1) - weight(together[b][x]) +
                            weight(together[a][x] + 1) - weight(together[a][x])
                    }
                }
                if (delta <= 0 || random.nextDouble() < exp(-delta / temp)) {
                    for (x in 0 until n) {
                        if (x == a || x == b) continue
                        if (row[x] == teamA) {
                            together[a][x]--; together[x][a]--
                            together[b][x]++; together[x][b]++
                        } else if (row[x] == teamB) {
                            together[b][x]--; together[x][b]--
                            together[a][x]++; together[x][a]++
                        }
                    }
                    row[a] = teamB
                    row[b] = teamA
                    cost += delta
                    if (cost < roundBestCost) {
                        roundBestCost = cost
                        roundBest = assignment.map { it.copyOf() }
                    }
                }
            }

            if (roundBestCost < bestCost) {
                best = roundBest
                bestCost = roundBestCost
            }
            if (bestCost == bound) return toTeams(teamCounts, best!!)
        }
        return toTeams(teamCounts, best!!)
    }

    private fun randomAssignment(n: Int, teams: Int, random: Random): IntArray {
        val order = (0 until n).shuffled(random)
        val size = n / teams
        val row = IntArray(n)
        order.forEachIndexed { pos, player -> row[player] = pos / size }
        return row
    }

    private fun toTeams(teamCounts: List<Int>, assignment: List<IntArray>): List<Teams> =
        teamCounts.zip(assignment) { t, row -> (0 until t).map { team -> row.indices.filter { row[it] == team } } }

    companion object {
        /** Cost of a pair that has been on the same team [c] times. */
        fun weight(c: Int): Long = c.toLong() * c * c

        /** Lowest possible total cost: the team slots spread as evenly as possible over all pairs. */
        fun lowerBound(n: Int, teamCounts: List<Int>): Long {
            val totalPairs = n.toLong() * (n - 1) / 2
            val slots = teamCounts.sumOf { t -> val s = n / t; t.toLong() * s * (s - 1) / 2 }
            val q = slots / totalPairs
            val r = slots % totalPairs
            return r * weight((q + 1).toInt()) + (totalPairs - r) * weight(q.toInt())
        }

        /** Total cost of a set of draws (sum of [weight] over all pairs). */
        fun cost(n: Int, draws: List<Teams>): Long =
            pairCounts(n, draws).let { c ->
                var total = 0L
                for (a in 0 until n) for (b in a + 1 until n) total += weight(c[a][b])
                total
            }

        /** together[a][b] = number of competitions where a and b are on the same team. */
        fun pairCounts(n: Int, draws: List<Teams>): Array<IntArray> {
            val c = Array(n) { IntArray(n) }
            for (teams in draws) for (team in teams) {
                for (i in team.indices) for (j in i + 1 until team.size) {
                    c[team[i]][team[j]]++
                    c[team[j]][team[i]]++
                }
            }
            return c
        }
    }
}
