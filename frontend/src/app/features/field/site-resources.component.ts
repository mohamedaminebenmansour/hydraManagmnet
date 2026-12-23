import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { SiteDayApi, SiteResource } from './site-day.api';
import { todayInTunis } from './site-day-words';

/** T59 (FJ8) « Métiers et engins »: what one hour costs. Only for who sees the costs; the sheet itself never shows an amount. */
@Component({
  selector: 'app-site-resources',
  imports: [ButtonComponent, DateInputComponent, ErrorComponent, FieldComponent, IconComponent, MoneyInputComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Métiers et engins" [(open)]="open">
      <div class="stack">
        <p class="hint">Coût d'une heure pour l'entreprise, en TND. Laissez vide si vous ne le savez pas : les heures sont comptées, aucun montant n'est inventé.
          Ce montant sert de repère sur la page d'un article. Il ne s'ajoute pas aux dépenses, car les salaires et les locations passent déjà par les paiements.</p>
        <hydra-field label="Ces coûts comptent à partir du" for="res-from" help="Les heures d'avant gardent leur coût. Le tout premier coût compte aussi pour les jours d'avant.">
          <hydra-date-input inputId="res-from" [value]="from()" (valueChange)="from.set($event)" /></hydra-field>
        @if (failed()) { <hydra-error text="Impossible de lire la liste." (retry)="load()" /> }
        @for (r of list(); track r.id) {
          <div class="row">
            <span class="what"><strong>{{ r.name }}</strong><small>{{ r.kind === 'PEOPLE' ? 'Personnes' : 'Engin' }} · {{ r.sheets }} {{ r.sheets > 1 ? 'fiches' : 'fiche' }}</small></span>
            <hydra-money-input [inputId]="'res-' + r.id" [value]="r.hourCost" (valueChange)="cost(r, $event)" [attr.aria-label]="'Coût d\\'une heure, ' + r.name" />
            <hydra-button kind="quiet" icon="remove" label="Retirer" (press)="archive(r)" />
          </div>
        } @empty { @if (!failed()) { <p>Aucun métier ni engin. Ils arrivent ici quand on les écrit dans une fiche du jour.</p> } }
        @if (error()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ error() }}</p> }
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer les coûts" [busy]="busy()" [disabled]="!changed().size" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .stack { display: grid; gap: var(--hy-3); }
    p { margin: 0; }
    .hint, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .row { display: grid; grid-template-columns: minmax(0, 1fr) 150px auto; gap: var(--hy-2); align-items: center; }
    .what { display: grid; overflow-wrap: anywhere; }
    .bad { display: flex; gap: var(--hy-2); color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 480px) { .row { grid-template-columns: minmax(0, 1fr) auto; } .what { grid-column: 1 / -1; } }
  `,
})
export class SiteResourcesComponent {
  private readonly api = inject(SiteDayApi);
  private readonly gone = inject(DestroyRef);
  protected readonly open = signal(false);
  protected readonly list = signal<SiteResource[]>([]);
  protected readonly changed = signal<ReadonlyMap<string, SiteResource>>(new Map());
  protected readonly failed = signal(false);
  protected readonly from = signal(todayInTunis());
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  show(): void { this.changed.set(new Map()); this.error.set(''); this.from.set(todayInTunis()); this.open.set(true); this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.resources().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: l => this.list.set(l), error: () => this.failed.set(true) });
  }

  protected cost(r: SiteResource, v: number | null): void { if (v !== r.hourCost) this.changed.update(m => new Map(m).set(r.id, { ...r, hourCost: v })); }

  protected save(): void {
    const next = [...this.changed().values()][0];
    if (!next) { this.busy.set(false); this.open.set(false); return; }
    this.busy.set(true);
    this.send(next, false, () => { this.changed.update(m => { const left = new Map(m); left.delete(next.id); return left; }); this.save(); });
  }

  protected archive(r: SiteResource): void { this.send(r, true, () => this.list.update(l => l.filter(x => x.id !== r.id))); }

  private send(r: SiteResource, archived: boolean, then: () => void): void {
    this.error.set('');
    this.api.changeResource(r.id, { name: r.name, hourCost: r.hourCost, from: this.from(), archived }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: then,
      error: e => { this.busy.set(false); this.error.set(serverMessage(e, 'Rien n\'est changé. Réessayez.')); },
    });
  }
}
