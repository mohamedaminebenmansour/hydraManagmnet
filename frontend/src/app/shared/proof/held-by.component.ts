import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { dossierLink } from '@app/shared/chain/dossier-link.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { HeldBy, ProofApi } from './proof.api';

/** PV8: on the page of an entry, the attachement and the décompte that count it; before a correction is accepted, the papers it will not change. Silent when there is none. */
@Component({
  selector: 'app-held-by',
  imports: [IconComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (mine().length) { <p><hydra-icon name="link" /> <span>Compté dans @for (h of mine(); track h.id; let last = $last) { <a [routerLink]="to(h)">{{ name(h) }}</a>{{ last ? '.' : ' et ' }} }</span></p> }
    @if (before().length) { <p class="wait"><hydra-icon name="info" /> <span>La saisie corrigée est déjà dans @for (h of before(); track h.id; let last = $last) { <a [routerLink]="to(h)">{{ name(h) }}</a>{{ last ? '.' : ' et ' }} }
      {{ before().length > 1 ? 'Ces papiers ne changent pas' : 'Ce papier ne change pas' }} : l'écart passe dans le suivant.</span></p> }
  `,
  styles: `
    p { display: flex; gap: var(--hy-2); margin: 0 0 var(--hy-3); padding: var(--hy-3); border-radius: var(--hy-r-s); background: var(--hy-info-soft); }
    .wait { background: var(--hy-wait-soft); }
    a { color: var(--hy-brand-strong); font-weight: 600; }
  `,
})
export class HeldByComponent {
  readonly entry = input.required<string>();
  /** Read again when the entry is decided. */
  readonly mark = input<unknown>();
  private readonly api = inject(ProofApi);
  private readonly gone = inject(DestroyRef);
  private readonly held = signal<HeldBy[]>([]);
  protected readonly mine = computed(() => this.held().filter(h => !h.before));
  protected readonly before = computed(() => this.held().filter(h => h.before));

  constructor() {
    effect(() => {
      const id = this.entry();
      this.mark();
      untracked(() => this.api.heldBy(id).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: h => this.held.set(h), error: () => this.held.set([]) }));
    });
  }

  protected to(h: HeldBy): string { return dossierLink(h.kind, h.id); }
  protected name(h: HeldBy): string { return `${h.kind === 'BILL' ? 'le décompte' : "l'attachement"} n°${h.number}${h.party ? ` (${h.party})` : ''}`; }
}
