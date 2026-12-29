import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthService } from '@app/core/auth.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';

/** What the server found for this person: a photo to answer, or the chantiers of the day. */
export interface First { kind: 'CHECK' | 'EVENING'; entryId: string | null; by: string | null; site: string | null; sites: number }

/** T375: one sentence, one button, one real result. */
export function firstWords(f: First): { icon: 'photo' | 'evening'; say: string; button: string; link: string } {
  return f.kind === 'CHECK'
    ? { icon: 'photo', say: `${f.by} a envoyé une photo de ${f.site}. Regardez-la, puis dites oui ou non.`, button: 'Voir la photo', link: `/terrain/${f.entryId}` }
    : { icon: 'evening', say: f.sites > 1 ? `Vos ${f.sites} chantiers sur une page, sans téléphoner.` : 'Votre chantier sur une page, sans téléphoner.', button: 'Lire la journée', link: '/ce-soir' };
}

/** T375 (docs/modules/field/premiere-minute.md): the first minute of the conducteur and of the gérant. No tour, no film. An error stays silent: the page works without it. */
@Component({
  selector: 'app-first-minute',
  imports: [ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class.none]': '!words()' },
  template: `@if (words(); as w) { <hydra-icon [name]="w.icon" /><p>{{ w.say }}</p><hydra-button kind="main" icon="open" [label]="w.button" [link]="w.link" (click)="done()" /> }`,
  styles: `
    :host { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-info-soft); }
    :host(.none) { display: none; }
    p { flex: 1 1 16rem; margin: 0; font-size: var(--hy-text-l); overflow-wrap: anywhere; }
    hydra-icon { color: var(--hy-brand); font-size: var(--hy-title); }
    @media (max-width: 640px) { hydra-button { flex: 1 1 100%; } }
  `,
})
export class FirstMinuteComponent {
  private readonly key = `hydra.first.${inject(AuthService).me()?.id ?? ''}`;
  private readonly read = signal<First | null>(null);
  protected readonly words = computed(() => { const f = this.read(); return f ? firstWords(f) : null; });

  constructor() {
    inject(HttpClient).get<First | null>('/api/home/first').pipe(takeUntilDestroyed(inject(DestroyRef)))
      .subscribe({ next: f => this.read.set(f?.kind === 'EVENING' && this.opened() ? null : f), error: () => undefined });
  }

  /** The photo comes back until one is answered (the server knows it); the page of the day is proposed until it is opened once. */
  protected done(): void {
    if (this.read()?.kind === 'EVENING') try { localStorage.setItem(this.key, 'opened'); } catch { /* private mode: it is shown again */ }
  }

  private opened(): boolean { try { return localStorage.getItem(this.key) === 'opened'; } catch { return false; } }
}
