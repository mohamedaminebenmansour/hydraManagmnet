import { StatusLook } from '@app/shared/list/grid.component';
import { ICONS } from '@app/shared/ui/icons';
import { PictureName } from '@app/shared/ui/picture.component';
import { Tone } from '@app/shared/ui/status.component';
import { VoiceKind, VoiceRow, VoiceSource, VoiceState } from './voice.api';

export const VOICE_KINDS: { value: VoiceKind; label: string; picture: PictureName }[] = [
  { value: 'MATERIAL', label: 'Matériel', picture: 'layPipe' }, { value: 'MACHINE', label: 'Engin', picture: 'digger' }, { value: 'PEOPLE', label: 'Personnes', picture: 'labour' },
  { value: 'PROBLEM', label: 'Problème', picture: 'problem' }, { value: 'DANGER', label: 'Danger', picture: 'danger' },
];
export const VOICE_SOURCES: Record<VoiceSource, string> = { SAID: 'Dit dans HYDRA', WHATSAPP: 'WhatsApp', CALL: 'Appel' };

/** HEARD is only a word on the screen: open, and somebody has begun. */
export const VOICE_STATES: Record<VoiceState | 'LATE' | 'HEARD', { label: string; tone: Tone }> = {
  LATE: { label: 'En retard', tone: 'bad' }, OPEN: { label: 'À écouter', tone: 'wait' }, ASKED: { label: 'Question posée', tone: 'info' },
  HEARD: { label: 'En cours', tone: 'info' }, DONE: { label: 'Fait', tone: 'ok' }, ANSWERED: { label: 'Répondu', tone: 'ok' }, CLOSED: { label: 'Fermé', tone: 'off' },
};
export function voiceState(r: Pick<VoiceRow, 'state' | 'late' | 'where'>): VoiceState | 'LATE' | 'HEARD' { return r.late ? 'LATE' : r.state === 'OPEN' && !r.where.endsWith('pas encore écouté.') ? 'HEARD' : r.state; }
const LOOK: Record<Tone, [icon: string, color: string, soft: string]> = {
  ok: [ICONS.ok, 'var(--hy-ok)', 'var(--hy-ok-soft)'], wait: [ICONS.voice, 'var(--hy-wait)', 'var(--hy-wait-soft)'], bad: [ICONS.late, 'var(--hy-bad)', 'var(--hy-bad-soft)'],
  info: [ICONS.waiting, 'var(--hy-info)', 'var(--hy-info-soft)'], off: [ICONS.history, 'var(--hy-ink-2)', 'var(--hy-ground)'],
};
export function voiceLook(state: string): StatusLook {
  const s = VOICE_STATES[state as VoiceState] ?? { label: state, tone: 'off' as Tone }, [icon, color, soft] = LOOK[s.tone];
  return { label: s.label, icon, color, soft };
}

const DAY_HOUR = new Intl.DateTimeFormat('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit', timeZone: 'Africa/Tunis' });
export function dayHour(iso: string): string { return DAY_HOUR.format(new Date(iso)).replace(',', ''); }

/** « Voix, 2 photos · « il manque les vannes » ». */
export function whatCame(r: Pick<VoiceRow, 'sounds' | 'photos' | 'note' | 'source'>): string {
  const files = [r.sounds ? (r.sounds > 1 ? `${r.sounds} voix` : 'Voix') : '', r.photos ? (r.photos > 1 ? `${r.photos} photos` : '1 photo') : ''].filter(Boolean).join(', ');
  return [files || VOICE_SOURCES[r.source], r.note ? `« ${r.note} »` : ''].filter(Boolean).join(' · ');
}

/**
 * When a WhatsApp file was said, read in its name. A computer writes « WhatsApp Audio 2026-01-20 at 14.32.11.ogg », Android « PTT-20260120-WA0003.opus »:
 * then the hour is not known (`hour: false`), and it is said. Nothing in the name: null. Never the date of the file on the disk, which is the day it was downloaded.
 */
export function saidIn(name: string): { at: Date; hour: boolean } | null {
  const full = /(20\d\d)-(\d\d)-(\d\d)\D{1,6}(\d{1,2})[.:h](\d\d)(?:[.:](\d\d))?\s*([AaPp][Mm])?/.exec(name);
  if (full) {
    const [, y, mo, d, h, mi, s, half] = full, hour = (Number(h) % (half ? 12 : 24)) + (half?.toLowerCase() === 'pm' ? 12 : 0);
    return real(Number(y), Number(mo), Number(d), hour, Number(mi), Number(s ?? 0), true);
  }
  const day = /(?:PTT|AUD|IMG|VID|DOC)-(20\d\d)(\d\d)(\d\d)-WA/i.exec(name);
  return day ? real(Number(day[1]), Number(day[2]), Number(day[3]), 12, 0, 0, false) : null;
}
function real(y: number, mo: number, d: number, h: number, mi: number, s: number, hour: boolean): { at: Date; hour: boolean } | null {
  const at = new Date(y, mo - 1, d, h, mi, s);
  return at.getMonth() === mo - 1 && at.getDate() === d && mi < 60 ? { at, hour } : null;
}

/** For `<input type="datetime-local">`. */
export function localInput(d: Date): string { return new Date(d.getTime() - d.getTimezoneOffset() * 60_000).toISOString().slice(0, 16); }

/** The recorder gives base64: the server reads the kind of sound in its first bytes, never in its name. */
export function soundFile(base64: string): File { return new File([Uint8Array.from(atob(base64), c => c.charCodeAt(0))], 'voix', { type: 'application/octet-stream' }); }
