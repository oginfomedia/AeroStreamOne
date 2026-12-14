// Helpers for numeric <input> fields so empty inputs show their placeholder text
// instead of snapping back to 0 (which causes "020" when typing), while still
// preserving an explicit 0 when the user types 0.

export const numVal = (v: number | '' | null | undefined): number | '' =>
  v === '' || v == null ? '' : v;

export const parseNum = (raw: string): number | '' =>
  raw === '' ? '' : Number(raw);
