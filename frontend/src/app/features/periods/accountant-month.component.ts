import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { AccountantKnown, PeriodService } from '@app/core/services/period.service';
import { formatDate } from '@app/core/models/cash.model';
import { ButtonComponent } from '@app/shared/ui/button.component';

/** What the page says before the press: is it final, what is missing, what changed since the last file. Pure: tested in accountant-month.spec.ts. */
export function accountantWords(k: AccountantKnown, closed: boolean): string[] {
  const out: string[] = [];
  if (!closed) out.push('Ce mois n\'est pas validé : le fichier s\'appellera « PROVISOIRE ».');
  if (k.toAsk > 0) out.push(k.toAsk === 1 ? '1 pièce ou validation manque. Elle est dans l\'onglet « À demander ».' : `${k.toAsk} pièces ou validations manquent. Elles sont dans l'onglet « À demander ».`);
  if (k.at) {
    const changed = k.changed === 0 ? 'Rien n\'a changé depuis.' : k.changed === 1 ? '1 ligne a changé depuis.' : `${k.changed} lignes ont changé depuis.`;
    out.push(`Dernier fichier${k.provisional ? ' (provisoire)' : ''} : le ${formatDate(k.at)}, par ${k.by}. ${changed}`);
  }
  return out;
}

/** T207 (docs/modules/period/mois-du-comptable.md): the month in one file, with its papers. One press. */
@Component({
  selector: 'app-accountant-month',
  imports: [ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Pour le comptable</h2>
    <p>Un seul fichier : achats, TVA, ventes, banques, caisses, retenues, reste à payer, et les pièces.</p>
    @for (w of words(); track w) { <p class="say">{{ w }}</p> }
    <hydra-button icon="download" label="Prendre le mois du comptable" (press)="take()" />
    @if (started()) { <p class="say" role="status">Le téléchargement commence. Il peut prendre quelques minutes s'il y a beaucoup de pièces.</p> }
  `,
  styles: `
    :host { display: grid; justify-items: start; gap: var(--hy-2); }
    h2 { margin: var(--hy-4) 0 0; font-size: var(--hy-text-l); }
    p { margin: 0; color: var(--hy-ink-2); }
    .say { color: var(--hy-ink); }
  `,
})
export class AccountantMonthComponent {
  readonly month = input.required<string>();
  readonly closed = input.required<boolean>();
  private readonly periods = inject(PeriodService);
  private readonly known = signal<AccountantKnown | null>(null);
  protected readonly started = signal(false);
  protected readonly words = computed(() => { const k = this.known(); return k ? accountantWords(k, this.closed()) : []; });

  constructor() { effect(() => { const m = this.month(); this.periods.accountant(m).subscribe({ next: k => this.known.set(k), error: () => this.known.set(null) }); }); }

  protected take(): void {
    this.started.set(true);
    const a = document.createElement('a');                                  // the browser saves it while the server makes it: nothing waits in the page
    a.href = this.periods.accountantFile(this.month());
    a.download = '';
    a.click();
  }
}
