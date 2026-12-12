// Scoring and validation rules, kept in line with backend/src/main/kotlin/scoresheet/config/ScoreConfig.kt.

export const MAX_PLAYERS = 100;
export const MAX_COMPETITIONS = 50;
const MAX_SHEET_NAME = 31;
const RESERVED_SHEET_NAMES = ["setup", "summary"];
const INVALID_SHEET_CHARS = /[[\]:*?/\\]/;
const INVALID_NAME_CHARS = /[*?~]/;
const INVALID_NAME_START = /^[=<>]/;

/** Evenly from 100 % for 1st place to 20 % for last place. */
export function defaultShares(playerCount: number): number[] {
  if (playerCount < 2) return Array(playerCount).fill(1);
  return Array.from({ length: playerCount }, (_, p) => Math.round((1 - (0.8 * p) / (playerCount - 1)) * 10000) / 10000);
}

export function winnerPoints(start: number, increment: number, competitions: number): number[] {
  return Array.from({ length: competitions }, (_, k) => start + increment * k);
}

/** Same as Excel's ROUND(winner * share, 0), without floating-point noise like 7.4999999. */
export function placePoints(winner: number, share: number): number {
  return Math.round(Number((winner * share).toPrecision(12)));
}

/** Number-of-teams choices that split the players into equal teams of at least 2. */
export function validTeamCounts(playerCount: number): number[] {
  const counts: number[] = [];
  for (let t = 2; t <= playerCount / 2; t++) if (playerCount % t === 0) counts.push(t);
  return counts;
}

export function parsePlayers(text: string): string[] {
  return text.split("\n").map((s) => s.trim()).filter((s) => s.length > 0);
}

export function competitionName(name: string, index: number): string {
  return name.trim() || `Competition ${index + 1}`;
}

/** Problems that would make the server reject the config. Empty when all is well. */
export function validate(players: string[], competitions: { name: string; teams: number | null }[], shares?: number[]): string[] {
  const errors: string[] = [];
  const n = players.length;
  if (n < 2) errors.push("There must be at least 2 players.");
  if (n > MAX_PLAYERS) errors.push(`There can be at most ${MAX_PLAYERS} players.`);
  for (const name of players) {
    if (INVALID_NAME_CHARS.test(name) || INVALID_NAME_START.test(name)) {
      errors.push(`Player name '${name}' cannot contain * ? ~ or start with = < >.`);
    }
  }
  const seen = new Map<string, number>();
  for (const name of players) seen.set(name.toLowerCase(), (seen.get(name.toLowerCase()) ?? 0) + 1);
  for (const [name, count] of seen) {
    if (count > 1) errors.push(`Player names must be unique: '${players.find((p) => p.toLowerCase() === name)}' appears ${count} times (case is ignored).`);
  }

  if (competitions.length === 0) errors.push("There must be at least 1 competition.");
  if (competitions.length > MAX_COMPETITIONS) errors.push(`There can be at most ${MAX_COMPETITIONS} competitions.`);
  const used = new Set(RESERVED_SHEET_NAMES);
  competitions.forEach((c, i) => {
    const name = competitionName(c.name, i);
    if (name.length > MAX_SHEET_NAME || INVALID_SHEET_CHARS.test(name) || name.startsWith("'") || name.endsWith("'")) {
      errors.push(`Invalid competition name '${name}': at most ${MAX_SHEET_NAME} characters, none of [ ] : * ? / \\, and no ' at the start or end.`);
    }
    if (used.has(name.toLowerCase())) errors.push(`The competition name '${name}' is used more than once or is reserved (Setup, Summary).`);
    used.add(name.toLowerCase());
    if (c.teams !== null && n >= 2 && !validTeamCounts(n).includes(c.teams)) {
      errors.push(`'${name}': ${n} players cannot be split into ${c.teams} equal teams of at least 2.`);
    }
  });

  if (shares && shares.some((s) => !(s >= 0 && s <= 1))) errors.push("Shares must be between 0 % and 100 %.");
  return errors;
}
