import { Injectable, WritableSignal, signal } from '@angular/core';
import { MessageService, ToastMessageOptions } from 'primeng/api';

/** An error that was on the screen this long was read: it leaves with its page or its window. A newer one follows the person. */
const READ_MS = 6_000;
/** A success that comes with an error (« 3 payés, 2 refusés ») does not correct it. */
const TOGETHER_MS = 1_000;
/** Time to read what leaves by itself. PrimeNG gives 3 seconds to everything. */
const LIFE_MS = { quiet: 5_000, warn: 10_000 };

export interface SaidError extends ToastMessageOptions { at: number }
export type ErrorPlace = WritableSignal<SaidError[]>;

/**
 * T138: every message of the application goes through here (it replaces PrimeNG's `MessageService`, the pages change nothing).
 * An error stays until the person closes it, until the same act works, or until the page changes after it was read.
 * While a window is open its error is said inside it: the browser puts the window above everything, so a corner message is hidden behind it.
 */
@Injectable({ providedIn: 'root' })
export class Messages extends MessageService {
  private corner: SaidError[] = [];
  private readonly windows: ErrorPlace[] = [];
  /** T187: the corner comes after the page. What is said before it is there waits here, and asks for it. */
  private waiting: ToastMessageOptions[] | null = [];
  readonly asked = signal(false);

  override add(m: ToastMessageOptions): void {
    if (m.severity !== 'error') {
      if (m.severity === 'success') this.leave(TOGETHER_MS);
      this.say({ ...m, life: Math.max(m.life ?? 0, m.severity === 'warn' ? LIFE_MS.warn : LIFE_MS.quiet) });
      return;
    }
    const error: SaidError = { ...m, sticky: true, at: Date.now() };
    const others = (list: SaidError[]) => list.filter(e => e.summary !== m.summary || e.detail !== m.detail);
    const top = this.windows.at(-1);
    if (top) {
      top.update(list => [...others(list), error]);
      return;
    }
    // Said again, it appears again: a second try that fails is seen, without two equal messages.
    const left = others(this.corner);
    if (left.length < this.corner.length) this.draw([...left, error]);
    else {
      this.corner.push(error);
      this.say(error);
    }
  }

  override addAll(list: ToastMessageOptions[]): void {
    for (const m of list) this.add(m);
  }

  override clear(key?: string): void {
    this.corner = [];
    if (this.waiting) this.waiting = [];
    super.clear(key);
  }

  /** The person closed it in the corner, or its time is over. */
  closed(message: ToastMessageOptions | undefined): void {
    this.corner = this.corner.filter(e => e !== message);
  }

  /** The address changed. A refusal that sends to another page (« Page non accessible ») is new, so it stays. */
  pageChanged(): void {
    this.leave(READ_MS);
  }

  windowOpened(place: ErrorPlace): void {
    this.windows.push(place);
  }

  windowClosed(place: ErrorPlace): void {
    const at = this.windows.indexOf(place);
    if (at < 0) return;
    this.windows.splice(at, 1);
    const unread = place().filter(e => Date.now() - e.at < READ_MS);
    place.set([]);
    for (const e of unread) this.add(e);
  }

  cornerOpened(): void {
    const first = this.waiting ?? [];
    this.waiting = null;
    for (const m of first) super.add(m);
  }

  private say(m: ToastMessageOptions): void {
    if (!this.waiting) return super.add(m);
    this.waiting.push(m);
    this.asked.set(true);
  }

  private leave(older: number): void {
    const young = (e: SaidError) => Date.now() - e.at < older;
    for (const w of this.windows) w.update(list => list.filter(young));
    const left = this.corner.filter(young);
    if (left.length < this.corner.length) this.draw(left);
  }

  /** PrimeNG can only empty the corner: what stays is said again, as a copy, so a late « closed » of the old one changes nothing. */
  private draw(list: SaidError[]): void {
    this.clear();
    this.corner = list.map(e => ({ ...e }));
    for (const e of this.corner) this.say(e);
  }
}
