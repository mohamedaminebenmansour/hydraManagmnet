import { nearDay } from './day-words';

const NUMBER = new Intl.NumberFormat('fr-FR');
const TIME = new Intl.DateTimeFormat('fr-FR', { hour: '2-digit', minute: '2-digit', timeZone: 'Africa/Tunis' });
const DAY = new Intl.DateTimeFormat('en-CA', { timeZone: 'Africa/Tunis' });

/** « 4 812 lignes », « 1 fichier ». */
export const count = (n: number, word: string): string => `${NUMBER.format(n)} ${word}${n > 1 ? 's' : ''}`;

export const hour = (iso: string | Date): string => TIME.format(new Date(iso));

/** « 18:20 » today, « demain, dimanche 27 décembre, 10:20 » after. */
export const until = (iso: string | Date, now = new Date()): string =>
  DAY.format(new Date(iso)) === DAY.format(now) ? hour(iso) : `${nearDay(DAY.format(new Date(iso)), now)}, ${hour(iso)}`;

/** « aujourd'hui, samedi 26 décembre, à 14:05 ». */
export const moment = (iso: string, now = new Date()): string => `${nearDay(DAY.format(new Date(iso)), now)}, à ${hour(iso)}`;

export const size = (bytes: number): string => bytes < 1_000_000 ? `${NUMBER.format(Math.max(1, Math.round(bytes / 1000)))} Ko` : `${NUMBER.format(Math.round(bytes / 100_000) / 10)} Mo`;
