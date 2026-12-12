import type { DrawResult, ScoreConfig, TeamDraw } from "./types";

export class ApiError extends Error {
  constructor(public errors: string[]) {
    super(errors.join("\n"));
  }
}

async function post(path: string, body: unknown): Promise<Response> {
  let response: Response;
  try {
    response = await fetch(path, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
  } catch {
    throw new ApiError(["Could not reach the server. Is it running?"]);
  }
  if (!response.ok) {
    const data = await response.json().catch(() => null);
    throw new ApiError(data?.errors ?? [`The server answered ${response.status} ${response.statusText}.`]);
  }
  return response;
}

export async function drawTeams(config: ScoreConfig): Promise<DrawResult> {
  return (await post("/api/draw", config)).json();
}

/** Builds the workbook and starts the browser download. */
export async function downloadWorkbook(config: ScoreConfig, draws: TeamDraw[], fileName: string): Promise<void> {
  const response = await post("/api/workbook", { config, draws, fileName });
  const name = /filename="?([^";]+)"?/.exec(response.headers.get("Content-Disposition") ?? "")?.[1] ?? "scoresheet.xlsx";
  const url = URL.createObjectURL(await response.blob());
  const link = document.createElement("a");
  link.href = url;
  link.download = name;
  link.click();
  URL.revokeObjectURL(url);
}
