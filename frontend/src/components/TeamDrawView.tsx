import type { DrawResult } from "../types";

export function TeamDrawView({ result }: { result: DrawResult }) {
  const { report } = result;
  return (
    <div className="draw">
      {result.draws.map((d) => (
        <div key={d.competition}>
          <h3>{d.competition}</h3>
          <div className="teams">
            {d.teams.map((team, i) => (
              <div className="team" key={i}>
                <strong>Team {i + 1}</strong>
                <ul>
                  {team.map((p) => (
                    <li key={p}>{p}</li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
        </div>
      ))}
      <div className="report">
        {report.repeatedPairs.length === 0 ? (
          <p>✓ No one is on the same team more than once.</p>
        ) : (
          <>
            <p>
              {report.optimal
                ? "Repeats can't be avoided with these teams. This is the most even spread possible"
                : "Some players are on the same team more than once. Redraw to try for a better spread"}
              {` (at most ${report.maxTimesTogether} times together):`}
            </p>
            <ul>
              {report.repeatedPairs.map((p) => (
                <li key={p.playerA + "|" + p.playerB}>
                  {p.playerA} + {p.playerB}: {p.times} times
                </li>
              ))}
            </ul>
          </>
        )}
        <p className="hint">
          {report.pairsNeverTogether} of {report.totalPairs} pairs are never on the same team. Seed: {result.seed}
        </p>
      </div>
    </div>
  );
}
