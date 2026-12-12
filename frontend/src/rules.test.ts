import { describe, expect, it } from "vitest";
import { defaultShares, placePoints, validTeamCounts, validate, winnerPoints } from "./rules";

describe("points", () => {
  it("matches the julebord points table", () => {
    const shares = [1, 0.8, 0.6, 0.5, 0.4, 0.3, 0.2];
    const table = shares.map((s) => winnerPoints(10, 5, 4).map((w) => placePoints(w, s)));
    expect(table).toEqual([
      [10, 15, 20, 25],
      [8, 12, 16, 20],
      [6, 9, 12, 15],
      [5, 8, 10, 13],
      [4, 6, 8, 10],
      [3, 5, 6, 8],
      [2, 3, 4, 5],
    ]);
  });

  it("default shares fall evenly from 100 % to 20 %", () => {
    expect(defaultShares(6)).toEqual([1, 0.84, 0.68, 0.52, 0.36, 0.2]);
  });
});

describe("validation", () => {
  it("offers only even team splits with at least 2 per team", () => {
    expect(validTeamCounts(6)).toEqual([2, 3]);
    expect(validTeamCounts(7)).toEqual([]);
    expect(validTeamCounts(12)).toEqual([2, 3, 4, 6]);
  });

  it("rejects 7 players in 2 teams", () => {
    const players = ["A", "B", "C", "D", "E", "F", "G"];
    expect(validate(players, [{ name: "Relay", teams: 2 }])).toHaveLength(1);
  });

  it("rejects duplicate names ignoring case and reserved sheet names", () => {
    expect(validate(["Ada", "ada"], [{ name: "Summary", teams: null }])).toHaveLength(2);
  });

  it("accepts a valid config", () => {
    expect(validate(["Ada", "Bo", "Cy", "Di"], [{ name: "", teams: null }, { name: "", teams: 2 }])).toEqual([]);
  });
});
