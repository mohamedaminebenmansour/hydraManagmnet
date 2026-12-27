import { Injectable, computed, signal } from '@angular/core';

const KEY = 'hydra.arabe';

/** T230: « Mots en arabe », for this device. Off by default; the French word always stays. The list is read only when it is asked for. */
@Injectable({ providedIn: 'root' })
export class ArabicService {
  private readonly words = signal<Readonly<Record<string, string>> | null>(null);
  private readonly wanted = signal(stored());
  readonly on = this.wanted.asReadonly();
  /** The words to show; null while it is off or not read yet. */
  private readonly shown = computed(() => this.wanted() ? this.words() : null);

  constructor() { if (this.wanted()) void this.read(); }

  /** The Arabic word of a French one, or null: nothing is shown then, never a guess. */
  of(french: string): string | null {
    const all = this.shown();
    return all && Object.hasOwn(all, french) ? all[french] : null;
  }

  async change(on: boolean): Promise<void> {
    this.wanted.set(on);
    try { if (on) localStorage.setItem(KEY, '1'); else localStorage.removeItem(KEY); } catch { /* private window: for this visit only */ }
    if (on) await this.read();
  }

  /** Without network and never read before: the page stays in French. */
  private async read(): Promise<void> {
    if (this.words()) return;
    try { this.words.set((await import('./arabic-words')).ARABIC_WORDS); } catch { /* French only */ }
  }
}

function stored(): boolean {
  try { return localStorage.getItem(KEY) === '1'; } catch { return false; }
}
