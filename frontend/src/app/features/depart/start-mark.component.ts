import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, input, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { dateText } from '@app/shared/forms/date-text';
import { IconComponent } from '@app/shared/ui/icon.component';
import { StartCheckPanelComponent } from './start-check-panel.component';
import { StartingBalance, StartingBalanceApi } from './starting-balance.api';

/**
 * T118 (SV1) the mark « départ non vérifié » beside a balance. `target`: the contract, the market or the pot; without it, one line for all the balances the person sees.
 * `mark`: give the data of the page, so the mark is read again after a correction. Silent when there is nothing to say, or when the person may not read it.
 */
@Component({
  selector: 'app-start-mark',
  imports: [IconComponent, RouterLink, StartCheckPanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (target()) {
      @for (b of found(); track b.refId) {
        <p [class.wait]="!b.checked"><hydra-icon [name]="b.checked ? 'ok' : 'late'" />
          <span>{{ b.checked ? 'Solde de départ vérifié par ' + b.checkedBy + ' le ' + date(b.checkedAt!) + '.' : 'Solde de départ non vérifié : personne ne l\\'a encore comparé avec un papier.' }}
            <button type="button" (click)="panel().show(b, false)">{{ b.mayCheck ? 'Vérifier' : 'Voir' }}</button></span></p>
      }
      <app-start-check-panel (changed)="load()" />
    } @else if (unchecked(); as n) {
      <p class="wait"><hydra-icon name="late" /> <span>{{ n > 1 ? n + ' soldes de départ ne sont pas vérifiés' : '1 solde de départ n\\'est pas vérifié' }} : les totaux peuvent changer.
        <a routerLink="/soldes-de-depart" [queryParams]="{ state: 'TODO' }">Voir</a></span></p>
    }
  `,
  styles: `
    p { display: flex; gap: var(--hy-2); align-items: flex-start; margin: 0 0 var(--hy-3); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-ok-soft); font-weight: 500; }
    p.wait { background: var(--hy-wait-soft); color: var(--hy-wait); }
    a, button { color: var(--hy-brand); font: inherit; font-weight: 700; }
    button { padding: 0; border: 0; background: none; text-decoration: underline; cursor: pointer; }
    a:focus-visible, button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
  `,
})
export class StartMarkComponent {
  readonly target = input<string | null>(null);
  readonly mark = input<unknown>(null);
  private readonly api = inject(StartingBalanceApi);
  private readonly gone = inject(DestroyRef);
  protected readonly panel = viewChild.required(StartCheckPanelComponent);
  protected readonly found = signal<StartingBalance[]>([]);
  protected readonly unchecked = signal(0);
  protected readonly date = dateText;

  constructor() { effect(() => { this.target(); this.mark(); this.load(); }); }

  protected load(): void {
    const target = this.target();
    this.api.list(target ? { target } : { size: '1' }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.found.set(target ? p.items : []); this.unchecked.set(p.unchecked); },
      error: () => { this.found.set([]); this.unchecked.set(0); },
    });
  }
}
