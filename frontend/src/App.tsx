import { useMemo, useState } from "react";
import { ApiError, downloadWorkbook, drawTeams } from "./api";
import { Competitions, newCompetition, type CompetitionRow } from "./components/Competitions";
import { Players } from "./components/Players";
import { Points } from "./components/Points";
import { TeamDrawView } from "./components/TeamDrawView";
import { competitionName, defaultShares, parsePlayers, validate } from "./rules";
import type { DrawResult, ScoreConfig } from "./types";

export function App() {
  const [playerText, setPlayerText] = useState("Player 1\nPlayer 2\nPlayer 3\nPlayer 4\nPlayer 5\nPlayer 6");
  const [competitions, setCompetitions] = useState<CompetitionRow[]>(() => [1, 2, 3, 4].map(() => newCompetition()));
  const [winnerStart, setWinnerStart] = useState(10);
  const [winnerIncrement, setWinnerIncrement] = useState(5);
  const [customShares, setCustomShares] = useState<number[] | null>(null);
  const [seedText, setSeedText] = useState("");
  const [fileName, setFileName] = useState("scoresheet");
  const [draw, setDraw] = useState<{ key: string; result: DrawResult } | null>(null);
  const [serverErrors, setServerErrors] = useState<string[]>([]);
  const [busy, setBusy] = useState<"draw" | "download" | null>(null);

  const players = useMemo(() => parsePlayers(playerText), [playerText]);
  const shares = useMemo(() => {
    if (!customShares) return defaultShares(players.length);
    // Keep custom shares when players are added or removed; new places get the default share.
    const defaults = defaultShares(players.length);
    return defaults.map((d, i) => customShares[i] ?? d);
  }, [customShares, players.length]);

  const teamCompetitions = competitions
    .map((c, i) => ({ ...c, name: competitionName(c.name, i) }))
    .filter((c) => c.teams !== null);
  const hasTeams = teamCompetitions.length > 0;
  const errors = validate(players, competitions, customShares ? shares : undefined);
  const seed = seedText.trim() === "" ? undefined : Number(seedText);
  const seedError = seed !== undefined && !Number.isSafeInteger(seed) ? ["The seed must be a whole number."] : [];
  const allErrors = [...errors, ...seedError];

  const config: ScoreConfig = {
    players,
    competitions: competitions.map(({ name, teams }) => ({ name: name.trim(), teams })),
    winnerPointsStart: winnerStart,
    winnerPointsIncrement: winnerIncrement,
    shares: customShares ? shares : undefined,
    seed,
  };

  // A draw is only valid for the players and team competitions it was made for.
  const drawKey = JSON.stringify([players, teamCompetitions.map((c) => [c.name, c.teams])]);
  const currentDraw = draw && draw.key === drawKey ? draw.result : null;

  async function run(kind: "draw" | "download", action: () => Promise<void>) {
    setBusy(kind);
    setServerErrors([]);
    try {
      await action();
    } catch (e) {
      setServerErrors(e instanceof ApiError ? e.errors : [String(e)]);
    } finally {
      setBusy(null);
    }
  }

  const onDraw = () =>
    run("draw", async () => {
      const result = await drawTeams(config);
      setDraw({ key: drawKey, result });
    });

  const onDownload = () =>
    run("download", () => downloadWorkbook(config, currentDraw?.draws ?? [], fileName));

  const canDownload = allErrors.length === 0 && (!hasTeams || currentDraw !== null) && busy === null;

  return (
    <main>
      <header>
        <h1>Score sheet generator</h1>
        <p>Make an Excel score sheet for a game night: choose players, competitions and teams, then download the file.</p>
      </header>

      <Players text={playerText} count={players.length} onChange={setPlayerText} />

      <Competitions playerCount={players.length} competitions={competitions} onChange={setCompetitions} />

      <Points
        competitionNames={competitions.map((c, i) => competitionName(c.name, i))}
        winnerStart={winnerStart}
        winnerIncrement={winnerIncrement}
        shares={shares}
        customShares={customShares !== null}
        onWinnerStart={setWinnerStart}
        onWinnerIncrement={setWinnerIncrement}
        onShares={setCustomShares}
      />

      {hasTeams && (
        <section>
          <h2>4. Teams</h2>
          <p className="hint">
            Teams are drawn so players are on the same team as rarely as possible. Draw again until you're happy, then
            download. Changing players or team competitions clears the draw.
          </p>
          <div className="row">
            <label>
              Seed (optional)
              <input
                value={seedText}
                onChange={(e) => setSeedText(e.target.value)}
                placeholder="random"
                inputMode="numeric"
                className="narrow"
              />
            </label>
            <button onClick={onDraw} disabled={allErrors.length > 0 || busy !== null}>
              {busy === "draw" ? "Drawing…" : currentDraw ? "Redraw teams" : "Draw teams"}
            </button>
          </div>
          {currentDraw && <TeamDrawView result={currentDraw} />}
        </section>
      )}

      <section>
        <h2>{hasTeams ? "5" : "4"}. Download</h2>
        <div className="row">
          <label>
            File name
            <input value={fileName} onChange={(e) => setFileName(e.target.value)} />
          </label>
          <span className="suffix">.xlsx</span>
          <button className="primary" onClick={onDownload} disabled={!canDownload}>
            {busy === "download" ? "Generating…" : "Download Excel file"}
          </button>
        </div>
        {hasTeams && !currentDraw && allErrors.length === 0 && <p className="hint">Draw the teams first.</p>}
      </section>

      {(allErrors.length > 0 || serverErrors.length > 0) && (
        <div className="errors" role="alert">
          <strong>Please fix:</strong>
          <ul>
            {[...allErrors, ...serverErrors].map((e) => (
              <li key={e}>{e}</li>
            ))}
          </ul>
        </div>
      )}
    </main>
  );
}
