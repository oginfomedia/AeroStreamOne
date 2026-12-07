// Shows a signer as "Full Name (username)". Falls back to just the username when no
// full name is recorded (older records, or users whose name hasn't been set yet).
export const personLabel = (name?: string | null, username?: string | null): string => {
  const n = name?.trim();
  const u = username?.trim();
  if (n && u && n.toLowerCase() !== u.toLowerCase()) return `${n} (${u})`;
  return n || u || 'Unknown';
};
