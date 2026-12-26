import { VoiceRow } from './voice.api';

type Line = Pick<VoiceRow, 'id' | 'state' | 'taken' | 'coming' | 'sounds'>;

/** T185 (EV-1): what is still to hear in the list, without what somebody else has in hand. */
export function toHear(list: Line[], now = ''): string[] { return list.filter(r => r.state === 'OPEN' && !r.taken && !(r.coming && !r.sounds) && r.id !== now).map(r => r.id); }

/** The one after this message in the list; after the last one, the first that was passed over. */
export function nextToHear(list: Line[], now: string): string | null {
  const at = list.findIndex(r => r.id === now);
  return toHear(list.slice(at + 1), now)[0] ?? toHear(list, now)[0] ?? null;
}

/**
 * EV-3: the key by its place on the keyboard. On a French keyboard « 1 » is the key « & », so what is written on the key cannot be used.
 * Nothing while somebody writes, chooses in a list or holds Ctrl; the space bar stays the press of the button that has the keyboard.
 */
export function voiceKey(e: KeyboardEvent): 'play' | 1 | 2 | 3 | 4 | null {
  const t = e.target instanceof Element ? e.target : null;
  if (e.ctrlKey || e.altKey || e.metaKey || e.repeat || t?.closest('input:not([type=checkbox]), textarea, select, [contenteditable=true]')) return null;
  if (e.code === 'Space') return t?.closest('button, a, summary, audio, input') ? null : 'play';
  const n = /^(?:Digit|Numpad)([1-4])$/.exec(e.code)?.[1];
  return n ? Number(n) as 1 | 2 | 3 | 4 : null;
}

/** EV-10: « 20 123 456 » is a number of Tunisia, another country is written with + or 00. Empty: ''. Not a number: null. Same rule as the server (VoiceHelp.digits). */
export function whatsAppNumber(typed: string): string | null {
  const t = typed.replace(/[\s.()/-]/g, '');
  if (!t) return '';
  const abroad = /^(\+|00)/.test(t), d = t.replace(/^(\+|00)/, '');
  if (!/^\d{8,15}$/.test(d) || !abroad && d.length !== 8 && !/^216\d{8}$/.test(d)) return null;
  return !abroad && d.length === 8 ? '216' + d : d;
}

/** EV-9: opens WhatsApp with the text written. Without a number WhatsApp asks to whom. The person presses send there. */
export function whatsAppLink(phone: string, text: string): string { return `https://wa.me/${phone}?text=${encodeURIComponent(text)}`; }
