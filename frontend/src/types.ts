// Mirrors the backend's JSON (backend/src/main/kotlin/scoresheet).

export interface CompetitionInput {
  name: string;
  /** Number of teams, or null for an individual competition. */
  teams: number | null;
}

export interface ScoreConfig {
  players: string[];
  competitions: CompetitionInput[];
  winnerPointsStart: number;
  winnerPointsIncrement: number;
  /** Share of the winner's points per place (0–1). Omitted = default. */
  shares?: number[];
  seed?: number;
}

export interface TeamDraw {
  competition: string;
  teams: string[][];
}

export interface PairCount {
  playerA: string;
  playerB: string;
  times: number;
}

export interface TeamReport {
  repeatedPairs: PairCount[];
  maxTimesTogether: number;
  pairsNeverTogether: number;
  totalPairs: number;
  optimal: boolean;
}

export interface DrawResult {
  seed: number;
  draws: TeamDraw[];
  report: TeamReport;
}
