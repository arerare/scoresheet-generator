import { defaultShares, placePoints, winnerPoints } from "../rules";

interface Props {
  competitionNames: string[];
  winnerStart: number;
  winnerIncrement: number;
  shares: number[];
  customShares: boolean;
  onWinnerStart: (value: number) => void;
  onWinnerIncrement: (value: number) => void;
  onShares: (shares: number[] | null) => void;
}

const toInt = (value: string) => (value === "" ? 0 : Math.max(0, Math.round(Number(value)) || 0));

export function Points(props: Props) {
  const { competitionNames, winnerStart, winnerIncrement, shares, customShares } = props;
  const winners = winnerPoints(winnerStart, winnerIncrement, competitionNames.length);

  const setShare = (place: number, percent: string) => {
    const next = [...shares];
    next[place] = Math.min(100, Math.max(0, Number(percent) || 0)) / 100;
    props.onShares(next);
  };

  return (
    <section>
      <h2>3. Points</h2>
      <div className="row">
        <label>
          Winner points, first competition
          <input type="number" min={0} className="narrow" value={winnerStart} onChange={(e) => props.onWinnerStart(toInt(e.target.value))} />
        </label>
        <label>
          Increase per competition
          <input type="number" min={0} className="narrow" value={winnerIncrement} onChange={(e) => props.onWinnerIncrement(toInt(e.target.value))} />
        </label>
      </div>
      <label className="checkbox">
        <input
          type="checkbox"
          checked={customShares}
          onChange={(e) => props.onShares(e.target.checked ? [...shares] : null)}
        />
        Set the share of the winner's points for each place myself
        {!customShares && <span className="hint"> (default: evenly from 100 % to 20 %)</span>}
      </label>
      {customShares && (
        <button className="link" onClick={() => props.onShares([...defaultShares(shares.length)])}>
          Reset to default shares
        </button>
      )}
      {shares.length > 0 && competitionNames.length > 0 && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Place</th>
                <th>Share</th>
                {competitionNames.map((name, k) => (
                  <th key={k} title={name}>
                    C{k + 1}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {shares.map((share, p) => (
                <tr key={p}>
                  <td>{p + 1}</td>
                  <td>
                    {customShares ? (
                      <input
                        type="number"
                        min={0}
                        max={100}
                        className="share"
                        value={Math.round(share * 1000) / 10}
                        onChange={(e) => setShare(p, e.target.value)}
                        aria-label={`Share for place ${p + 1} in percent`}
                      />
                    ) : (
                      `${Math.round(share * 100)} %`
                    )}
                  </td>
                  {winners.map((w, k) => (
                    <td key={k} className={p === 0 ? "gold" : p === 1 ? "silver" : p === 2 ? "bronze" : undefined}>
                      {placePoints(w, share)}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <p className="hint">You can still change winner points and shares in the Excel file.</p>
    </section>
  );
}
