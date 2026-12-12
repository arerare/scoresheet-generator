interface Props {
  text: string;
  count: number;
  onChange: (text: string) => void;
}

export function Players({ text, count, onChange }: Props) {
  return (
    <section>
      <h2>1. Players</h2>
      <p className="hint">One name per line. You can also change names later in the Excel file.</p>
      <textarea rows={Math.min(Math.max(count + 1, 6), 16)} value={text} onChange={(e) => onChange(e.target.value)} />
      <p className="hint">
        {count} player{count === 1 ? "" : "s"}
      </p>
    </section>
  );
}
