import { ChangeDetectionStrategy, Component, inject, signal, viewChild } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { MessageService } from 'primeng/api';
import { Facture } from '@app/core/models/stock.model';
import { PurchaseService } from '@app/core/services/purchase.service';
import { SiteEntryDetail } from '@app/core/models/site-entry.model';
import { SiteEntryService } from '@app/core/services/site-entry.service';
import { EntryMediaComponent } from '@app/shared/entry-media.component';
import { Unsaved } from '@app/shared/forms/leave.guard';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { InvoiceFormComponent } from './invoice/invoice-form.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

export { factureMissing } from './invoice/invoice-line';

/** « Nouvelle facture ». Once saved, the invoice opens on its comparison, where it is validated. T148: with `?paper=`, the photo stays beside the form. */
@Component({
  selector: 'app-facture-form',
  imports: [LoadingComponent, DatePipe, EntryMediaComponent, ErrorComponent, InvoiceFormComponent, PageComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(window:beforeunload)': 'dirty() && $event.preventDefault()' },
  template: `
    <hydra-page [title]="wrongId ? 'Corriger la facture ' + (wrong()?.reference ?? '') : 'Nouvelle facture'" [sub]="wrongId ? 'Changez seulement ce qui est faux.' : 'Recopiez la facture du fournisseur. HYDRA la compare avec ce qui a été reçu.'">
      @if (wrong(); as old) { <app-invoice-form [corrects]="old" (done)="done($event)" /> }
      @else if (wrongId) { @if (failed()) { <hydra-error text="Impossible d'ouvrir cette facture." (retry)="reopen()" /> } @else { <hydra-loading shape="page" /> } }
      @else if (!paperId) { <app-invoice-form (done)="done($event)" /> }
      @else if (paper(); as p) {
        @if (p.detail.entry.status === 'PENDING' && p.detail.entry.canCheck) {
          <div class="with-paper">
            <section aria-label="Le papier">
              <app-entry-media [media]="p.detail.media" />
              <p>Déposé par {{ p.detail.entry.reportedBy ?? p.detail.entry.authorName }}, le {{ p.detail.entry.receivedAt | date: 'dd/MM/yyyy' }}.
                <a [routerLink]="['/terrain', p.detail.entry.id]">Refuser, ou changer le type</a></p>
            </section>
            <app-invoice-form [from]="{ entry: p.detail.entry, supplierId: p.supplierId }" (done)="done($event)" />
          </div>
        } @else { <p>Ce papier n'attend plus de facture. <a [routerLink]="['/terrain', p.detail.entry.id]">Voir ce qu'il est devenu</a></p> }
      } @else if (failed()) { <hydra-error text="Impossible d'ouvrir ce papier." (retry)="load()" /> }
      @else { <hydra-loading shape="page" /> }
    </hydra-page>
  `,
  styles: `
    .with-paper { display: grid; grid-template-columns: minmax(0, 2fr) minmax(0, 3fr); gap: var(--hy-5); align-items: start; }
    section { position: sticky; top: var(--hy-4); }
    p { margin: var(--hy-2) 0 0; color: var(--hy-ink-2); }
    a { color: var(--hy-brand); }
    @media (max-width: 900px) { .with-paper { grid-template-columns: minmax(0, 1fr); } section { position: static; } }
  `,
})
export class FactureFormComponent implements Unsaved {
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly form = viewChild(InvoiceFormComponent);

  private readonly entries = inject(SiteEntryService);
  protected readonly paperId = inject(ActivatedRoute).snapshot.queryParamMap.get('paper');
  protected readonly paper = signal<{ detail: SiteEntryDetail; supplierId: string | null } | null>(null);
  protected readonly failed = signal(false);

  /** T459: `?corrige=`, the wrong invoice opens in the same form. */
  protected readonly wrongId = inject(ActivatedRoute).snapshot.queryParamMap.get('corrige');
  protected readonly wrong = signal<Facture | null>(null);
  private readonly purchase = inject(PurchaseService);

  constructor() { if (this.wrongId) this.reopen(); else if (this.paperId) this.load(); }

  protected reopen(): void {
    this.failed.set(false);
    this.purchase.getFacture(this.wrongId!).subscribe(f => f ? this.wrong.set(f) : this.failed.set(true));
  }

  protected load(): void {
    this.failed.set(false);
    forkJoin([this.entries.detail(this.paperId!), this.entries.options(this.paperId!)]).subscribe({
      next: ([detail, options]) => this.paper.set({ detail, supplierId: options.suggestedPartyId }),
      error: () => this.failed.set(true),
    });
  }

  dirty(): boolean { return this.form()?.dirty() ?? false; }

  protected done(id: string): void {
    this.msgs.add({ severity: 'success', summary: this.wrongId ? 'Facture corrigée' : 'Facture enregistrée', detail: 'Regardez la comparaison, puis validez.' });
    void this.router.navigate(['/stock/factures', id]);
  }
}
