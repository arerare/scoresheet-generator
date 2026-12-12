# scoresheet-generator

Creates Excel score sheets for your competitions, where you decide the number of players, the number of competitions, teams and so on.

Fill in a web form, draw teams if you have team competitions, and download an `.xlsx` file. The sheet uses plain Excel formulas only, with no macros.

## What the sheet does

- **Setup** sheet: player names and the points table. Both can still be changed in Excel, and every other sheet follows.
- **One sheet per competition**: enter each player's place and their points appear straight away. A place given twice turns red, and the top 3 are highlighted in gold, silver and bronze.
- **Summary** sheet: adds up each player's points by name and shows the total as you go. The rank and the gold, silver and bronze highlight only appear once every competition has all its places filled in, so the podium isn't given away early.

**Points.** The winner of the first competition gets 10 points, and each later competition gives 5 more (both configurable), so the result stays open until the end. Lower places get a share of the winner's points. By default the share drops evenly from 100 % to 20 %, and you can set your own.

**Teams.** Any competition can be a team competition with its own number of teams. Players must split into equal teams of at least 2. The teams are drawn so that players share a team as rarely as possible: never, if that's possible, and otherwise with repeats spread evenly. Each team member gets the average points of the places their team covers (for example, with 6 players in 2 teams, the winning team covers places 1–3).

## Running it

You need Java 21 and Node 22 or newer.

```bash
./gradlew :backend:run          # builds the React app and serves everything on http://localhost:8080
```

Set `PORT` to use another port.

For frontend development with hot reload, run the backend and the Vite dev server side by side:

```bash
./gradlew :backend:run -PskipFrontend    # API on :8080
cd frontend && npm install && npm run dev   # UI on http://localhost:5173, proxies /api to :8080
```

### Docker

```bash
docker build -t scoresheet-generator .
docker run -p 8080:8080 scoresheet-generator
```

## Tests

```bash
./gradlew -PskipFrontend :backend:test   # backend, incl. evaluating the generated Excel formulas
cd frontend && npm test                  # frontend rules
```

## API

| Endpoint | Body | Returns |
|---|---|---|
| `POST /api/draw` | config | Teams for every team competition, plus a report of repeated teammates. Call again to redraw. |
| `POST /api/workbook` | `{ "config": …, "draws": […], "fileName": "…" }` | The `.xlsx` file. `draws` is the result of `/api/draw`; leave it out to let the server draw. |
| `GET /api/health` | | `{"status":"ok"}` |

Example config:

```json
{
  "players": ["Ada", "Bo", "Cy", "Di", "Ed", "Fi"],
  "competitions": [
    { "name": "Quiz" },
    { "name": "Relay", "teams": 2 },
    { "name": "Charades", "teams": 3 },
    { "name": "Final" }
  ],
  "winnerPointsStart": 10,
  "winnerPointsIncrement": 5,
  "shares": [1.0, 0.8, 0.6, 0.4, 0.3, 0.2],
  "seed": 42
}
```

`shares` (one per place) and `seed` (same seed, same teams) are optional. Instead of `winnerPointsStart`/`winnerPointsIncrement` you can give `winnerPoints` with one value per competition.

## Project layout

```
backend/    Kotlin, Ktor, Apache POI
  config/   validation and defaults
  teams/    team draw (simulated annealing) and report
  excel/    workbook builder
  api/      HTTP routes
frontend/   React + TypeScript (Vite)
```
