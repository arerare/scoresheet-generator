import { MAX_COMPETITIONS, validTeamCounts } from "../rules";

export interface CompetitionRow {
  id: number;
  name: string;
  teams: number | null;
}

let nextId = 1;
export const newCompetition = (): CompetitionRow => ({ id: nextId++, name: "", teams: null });

interface Props {
  playerCount: number;
  competitions: CompetitionRow[];
  onChange: (competitions: CompetitionRow[]) => void;
}

export function Competitions({ playerCount, competitions, onChange }: Props) {
  const teamCounts = validTeamCounts(playerCount);

  const update = (id: number, change: Partial<CompetitionRow>) =>
    onChange(competitions.map((c) => (c.id === id ? { ...c, ...change } : c)));

  const move = (index: number, by: number) => {
    const next = [...competitions];
    [next[index], next[index + by]] = [next[index + by], next[index]];
    onChange(next);
  };

  return (
    <section>
      <h2>2. Competitions</h2>
      <p className="hint">
        Later competitions give more points. In a team competition, every member gets the average points of the places
        their team covers.
      </p>
      <ol className="competitions">
        {competitions.map((c, i) => {
          // Keep an invalid team count selectable so the user sees it and can change it.
          const options = c.teams !== null && !teamCounts.includes(c.teams) ? [c.teams, ...teamCounts] : teamCounts;
          return (
            <li key={c.id}>
              <input
                value={c.name}
                placeholder={`Competition ${i + 1}`}
                maxLength={31}
                onChange={(e) => update(c.id, { name: e.target.value })}
                aria-label={`Name of competition ${i + 1}`}
              />
              <select
                value={c.teams === null ? "individual" : "team"}
                onChange={(e) => update(c.id, { teams: e.target.value === "team" ? (teamCounts[0] ?? 2) : null })}
                aria-label={`Type of competition ${i + 1}`}
              >
                <option value="individual">Individual</option>
                <option value="team" disabled={teamCounts.length === 0}>
                  Team
                </option>
              </select>
              {c.teams !== null && (
                <select
                  value={c.teams}
                  onChange={(e) => update(c.id, { teams: Number(e.target.value) })}
                  aria-label={`Number of teams in competition ${i + 1}`}
                >
                  {options.map((t) => (
                    <option key={t} value={t}>
                      {t} teams{playerCount % t === 0 ? ` of ${playerCount / t}` : ""}
                    </option>
                  ))}
                </select>
              )}
              <span className="buttons">
                <button onClick={() => move(i, -1)} disabled={i === 0} title="Move up" aria-label="Move up">
                  ↑
                </button>
                <button
                  onClick={() => move(i, 1)}
                  disabled={i === competitions.length - 1}
                  title="Move down"
                  aria-label="Move down"
                >
                  ↓
                </button>
                <button
                  onClick={() => onChange(competitions.filter((x) => x.id !== c.id))}
                  disabled={competitions.length === 1}
                  title="Remove"
                  aria-label="Remove"
                >
                  ✕
                </button>
              </span>
            </li>
          );
        })}
      </ol>
      <button onClick={() => onChange([...competitions, newCompetition()])} disabled={competitions.length >= MAX_COMPETITIONS}>
        + Add competition
      </button>
      {teamCounts.length === 0 && playerCount >= 2 && (
        <p className="hint">
          Team competitions need a player count that splits into equal teams of at least 2 ({playerCount} doesn't).
        </p>
      )}
    </section>
  );
}
