import { ChangeDetectionStrategy, Component, inject, signal, viewChild } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { RATE_LABELS, RateNow, RateRow, TaxRateService } from '@app/core/services/tax-rate.service';
import { dateText } from '@app/shared/forms/date-text';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { PurchaseTaxesComponent } from './purchase-taxes.component';
import { RateFormComponent } from './rate-form.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const today = () => new Date().toLocaleDateString('sv-SE', { timeZone: 'Africa/Tunis' });

/** T85: « Taux » of the page Entreprise: the legal rates in force, those that come, and who typed them. */
@Component({
  selector: 'app-tax-rates',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, PurchaseTaxesComponent, RateFormComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire les taux." (retry)="load()" /> }
    @else if (data(); as d) {
      <section>
        <div class="title"><h2>Marchés et contrats</h2><hydra-button kind="main" icon="taxes" label="Changer un taux" (press)="form().show()" /></div>
        <dl>
          @for (n of d.now; track n.kind) { <div><dt>{{ n.label }}</dt><dd>{{ percent(n.rate) }}</dd><small>{{ words[n.kind].help }}</small></div> }
        </dl>
        <p class="hint">Proposés au prochain marché ou contrat. À confirmer par votre comptable. La retenue de garantie et l'avance viennent de chaque contrat : elles ne sont pas ici.</p>
        <h2>Changements enregistrés</h2>
        @if (!d.rows.length) { <p class="hint">Aucun. Quand une loi change un taux, saisissez-le ici avec son premier jour : les anciens papiers gardent leur taux.</p> }
        <ul>
          @for (r of d.rows; track r.id) {
            <li>
              <span><strong>{{ words[r.kind].label }} {{ percent(r.rate) }}, à partir du {{ day(r.from) }}</strong>
                <small>{{ r.reason }} · {{ r.general ? 'toute la société' : 'particulier' }}, appliqué à {{ r.records }} {{ r.records > 1 ? 'marchés ou contrats' : 'marché ou contrat' }} · saisi par {{ r.by ?? '—' }}</small></span>
              <hydra-status [tone]="r.from > now ? 'info' : 'ok'" [label]="r.from > now ? 'À venir' : 'En vigueur'" />
              @if (r.used) { <small>Déjà utilisé : ne s'annule plus.</small> }
              @else { <hydra-button kind="quiet" icon="remove" label="Annuler" [busy]="busy() === r.id" (press)="cancel(r)" /> }
            </li>
          }
        </ul>
      </section>
    } @else { <hydra-loading shape="small" /> }
    <app-purchase-taxes [version]="version()" (changeVat)="form().show()" />
    <app-rate-form (saved)="load(); version.update(up)" />
  `,
  styles: `
    section { display: grid; gap: var(--hy-4); max-width: 860px; }
    h2, p, dl, dd, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    .title { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: var(--hy-3); }
    dl { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--hy-3); }
    dl div { padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    dt { color: var(--hy-ink-2); font-weight: 600; }
    dd { font-size: var(--hy-title); font-weight: 700; font-variant-numeric: tabular-nums; }
    ul { display: grid; gap: var(--hy-2); padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 1fr) auto auto; gap: var(--hy-3); align-items: center; padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r);
      background: var(--hy-surface); }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    @media (max-width: 720px) { dl, li { grid-template-columns: minmax(0, 1fr); } li { justify-items: start; } }
  `,
})
export class TaxRatesComponent {
  private readonly api = inject(TaxRateService);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  protected readonly form = viewChild.required(RateFormComponent);
  protected readonly words = RATE_LABELS;
  protected readonly data = signal<{ now: RateNow[]; rows: RateRow[] } | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal('');
  /** The TVA of the company changed: the purchase list follows it (PX5). */
  protected readonly version = signal(0);
  protected readonly up = (n: number) => n + 1;
  protected readonly now = today();
  protected readonly day = dateText;
  protected readonly percent = (v: number) => String(v).replace('.', ',') + '\u00a0%';

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.page().subscribe({ next: d => this.data.set(d), error: () => this.failed.set(true) });
  }

  protected async cancel(r: RateRow): Promise<void> {
    const text = `${RATE_LABELS[r.kind].label} ${this.percent(r.rate)} à partir du ${dateText(r.from)}. Les marchés et contrats reprennent le taux d'avant. L'historique garde la trace.`;
    if (!(await this.asker.ask({ title: 'Annuler ce taux', text, yes: 'Oui, annuler ce taux', no: 'Non, le garder' }))) return;
    this.busy.set(r.id);
    this.api.cancel(r.id).subscribe({
      next: () => { this.busy.set(''); this.msgs.add({ severity: 'success', summary: 'Taux annulé' }); this.load(); this.version.update(this.up); },
      error: e => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: 'Non annulé', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); this.load(); },
    });
  }
}
