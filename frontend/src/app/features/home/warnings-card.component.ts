import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Params } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';

/** T385, as GET /api/warnings says it. mark: the fact it is made from, sent back with « Pas utile ». since: for the fuel, the first day of its month. */
export interface Warning { kind: 'STOCK_LOW' | 'FUEL_GAP' | 'MACHINE_SILENT'; projectId: string; site: string; subjectId: string; what: string; mark: string; reason: string; since?: string }

/** What a press opens: the page where something can be done. */
export function warningLook(w: Warning, asks: boolean): { icon: 'stock' | 'fuel' | 'search'; title: string; button: string; link: string; params?: Params } {
  switch (w.kind) {
    case 'STOCK_LOW': return { icon: 'stock', title: `${w.what} : bientôt fini`,
      ...(asks ? { button: 'Demander', link: '/besoins', params: { nouveau: w.projectId, article: w.subjectId } } : { button: 'Voir le stock', link: '/stock/stocks', params: { projectId: w.projectId, q: w.what } }) };
    case 'FUEL_GAP': return { icon: 'fuel', title: `${w.what} : trop de gasoil`, button: 'Expliquer', link: '/engins/gasoil', params: { projectId: w.projectId, ...(w.since ? { mois: w.since.slice(0, 7) } : {}) } };
    default: return { icon: 'search', title: `${w.what} : sans nouvelle`, button: 'Voir l\'engin', link: '/engins/' + w.subjectId };
  }
}

/** T385 (docs/modules/platform/trois-alertes.md): three at most, each with its reason and the page where it is settled. Nothing to say: nothing is shown; an error stays silent, the page works without it. */
@Component({
  selector: 'app-home-warnings',
  imports: [ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class.none]': '!list().length' },
  template: `
    @if (list().length) {
      <section aria-label="Avant que ça bloque">
        <h2>Avant que ça bloque</h2>
        <ul>
          @for (w of list(); track w.kind + w.projectId + w.subjectId) {
            @let l = look(w);
            <li [class.aside]="aside().has(w)">
              @if (aside().has(w)) { <p>{{ l.title }}. Mise de côté : elle revient si quelque chose change.</p><hydra-button kind="quiet" icon="redo" label="Annuler" [busy]="busy()" (press)="back(w)" /> }
              @else {
                <hydra-icon [name]="l.icon" />
                <div class="said"><strong>{{ l.title }}</strong><small>{{ w.site }}</small><p>{{ w.reason }}</p></div>
                <div class="acts"><hydra-button [label]="l.button" [link]="l.link" [params]="l.params ?? {}" /><hydra-button kind="quiet" label="Pas utile" [busy]="busy()" (press)="useless(w)" /></div>
              }
            </li>
          }
        </ul>
        @if (more()) { <p class="more">{{ more() === 1 ? 'Une autre attend' : more() + ' autres attendent' }} derrière.</p> }
      </section>
    }
  `,
  styles: `
    :host { display: block; }
    :host(.none) { display: none; }
    section { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    h2, p, ul { margin: 0; }
    h2 { padding: var(--hy-4) var(--hy-4) var(--hy-2); font-size: var(--hy-text-l); }
    ul { padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-3); padding: var(--hy-3) var(--hy-4); border-top: 1px solid var(--hy-line); }
    li > hydra-icon { color: var(--hy-wait); font-size: var(--hy-title); }
    .aside { background: var(--hy-ground); }
    .aside p { flex: 1 1 14rem; color: var(--hy-ink-2); }
    .said { flex: 1 1 14rem; min-width: 0; overflow-wrap: anywhere; }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .more { padding: var(--hy-2) var(--hy-4) var(--hy-3); border-top: 1px solid var(--hy-line); color: var(--hy-ink-2); font-size: var(--hy-text-s); }
  `,
})
export class HomeWarningsComponent {
  private readonly http = inject(HttpClient);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private readonly asks = inject(AuthService).can(PERM.FIELD_CREATE);
  protected readonly list = signal<Warning[]>([]);
  protected readonly more = signal(0);
  /** Put aside on this page: its line stays until the page is left, so that a wrong press is taken back. */
  protected readonly aside = signal<ReadonlySet<Warning>>(new Set());
  protected readonly busy = signal(false);

  constructor() {
    this.http.get<{ items: Warning[]; more: number }>('/api/warnings').pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => { this.list.set(p.items); this.more.set(p.more); }, error: () => undefined });
  }

  protected look(w: Warning) { return warningLook(w, this.asks); }
  protected useless(w: Warning): void { this.say('useless', w, s => s.add(w)); }
  protected back(w: Warning): void { this.say('back', w, s => s.delete(w)); }

  private say(act: 'useless' | 'back', w: Warning, then: (s: Set<Warning>) => unknown): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.http.post(`/api/warnings/${act}`, { kind: w.kind, projectId: w.projectId, subjectId: w.subjectId, mark: w.mark }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { const s = new Set(this.aside()); then(s); this.aside.set(s); this.busy.set(false); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Pas noté', detail: serverMessage(e, 'Réessayez dans un instant.') }); },
    });
  }
}
