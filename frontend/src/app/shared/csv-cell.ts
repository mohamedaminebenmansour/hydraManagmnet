/** One cell of a CSV. A word that begins with = + - @ is run as a formula by Excel when the file is opened: an apostrophe keeps it a word (T188, MP7). A number stays a number. */
export function csvCell(value: unknown): string {
  const text = String(value ?? '');
  const formula = /^[=+\-@\t\r]/.test(text) && !/^-?\d+([.,]\d+)?$/.test(text);
  return `"${(formula ? "'" + text : text).replace(/"/g, '""')}"`;
}
