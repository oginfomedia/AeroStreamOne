export const parseSerialInput = (raw: string): string[] =>
  raw
    .split(/[\n,;\s]+/)
    .map(s => s.trim())
    .filter(Boolean);
