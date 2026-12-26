const DAY_MS = 86_400_000;

/** T42: a day as a person says it, « vendredi 8 janvier, dans 13 jours ». The same words as DayWords on the server. */
export function nearDay(iso: string, today = new Date()): string {
  const d = new Date(iso + 'T12:00:00Z'), now = new Date(new Intl.DateTimeFormat('en-CA', { timeZone: 'Africa/Tunis' }).format(today) + 'T12:00:00Z');
  const n = Math.round((d.getTime() - now.getTime()) / DAY_MS);
  const said = new Intl.DateTimeFormat('fr-FR', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'UTC', ...(Math.abs(n) > 183 ? { year: 'numeric' as const } : {}) }).format(d)
    .replace(/ 1 /, ' 1er ').replace(' 1erer ', ' 1er ');
  if (n === 0) return `aujourd'hui, ${said}`;
  if (Math.abs(n) === 1) return `${n > 0 ? 'demain' : 'hier'}, ${said}`;
  return `${said}, ${n > 0 ? 'dans' : 'il y a'} ${Math.abs(n)} jours`;
}
