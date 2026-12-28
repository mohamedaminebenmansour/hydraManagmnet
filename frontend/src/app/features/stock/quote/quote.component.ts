import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { catchError, map, of, switchMap } from 'rxjs';
import { Unsaved } from '@app/shared/forms/leave.guard';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';
import { Compared, Quote, QuoteApi, QuoteState, quoteLook } from './quote.api';
import { QuoteFormComponent } from './quote-form.component';
import { QuoteSheetComponent } from './quote-sheet.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const TONES: Record<QuoteState, Tone> = { DRAFT: 'wait', CHECKED: 'ok', REPLACED: 'off', CANCELLED: 'off' };

/** A quote (T135): the form while it is a draft, the sheet once it is checked. `?besoin=` starts a new one from a need. */
@Component({
  selector: 'app-quote',
  imports: [LoadingComponent, ErrorComponent, PageComponent, QuoteFormComponent, QuoteSheetComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(window:beforeunload)': 'dirty() && $event.preventDefault()' },
  template: `
    <hydra-page [title]="title()" [sub]="writes() ? 'Recopiez le papier du fournisseur. Rien n\\'est comparé avant « Vérifier ».' : ''">
      @if (quote(); as q) { <hydra-status action [tone]="tones[q.state]" [label]="look(q.state).label" /> }
      @if (failed()) { <hydra-error text="Impossible de lire ce devis." (retry)="again()" /> }
      @else if (!ready()) { <hydra-loading shape="page" /> }
      @else if (writes()) { <app-quote-form [quote]="quote()" [need]="need()" (saved)="done($event)" /> }
      @else if (quote(); as q) { <app-quote-sheet [quote]="q" (changed)="quote.set($event)" /> }
    </hydra-page>
  `,
})
export class QuoteComponent implements Unsaved {
  private readonly api = inject(QuoteApi);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly form = viewChild(QuoteFormComponent);

  protected readonly tones = TONES;
  protected readonly look = quoteLook;
  protected readonly id = signal<string | null>(null);
  protected readonly quote = signal<Quote | null>(null);
  protected readonly need = signal<Compared | null>(null);
  protected readonly ready = signal(false);
  protected readonly failed = signal(false);
  protected readonly writes = computed(() => !this.id() || (this.quote()?.state === 'DRAFT' && this.quote()!.mayWrite));
  protected readonly title = computed(() => { const q = this.quote(); return q ? `Devis ${q.number ?? 'sans numéro'}, ${q.supplierName}` : this.id() ? 'Devis' : 'Nouveau devis'; });

  constructor() {
    this.route.paramMap.pipe(map(p => p.get('id')), switchMap(id => { this.id.set(id); return this.read(id); }), takeUntilDestroyed()).subscribe();
  }

  private read(id: string | null) {
    this.ready.set(false);
    this.failed.set(false);
    this.quote.set(null);
    const from = this.route.snapshot.queryParamMap.get('besoin');
    if (!id && !from) { this.ready.set(true); return of(null); }
    return (id ? this.api.one(id).pipe(map(q => { this.quote.set(q); })) : this.api.compare(from!).pipe(map(n => { this.need.set(n); }))).pipe(
      map(() => { this.ready.set(true); return null; }), catchError(() => { this.failed.set(true); return of(null); }));
  }
  protected again(): void { this.read(this.id()).subscribe(); }

  dirty(): boolean { return this.form()?.touched() ?? false; }

  /** Checked for a need: back to the comparison, where its prices now are. */
  protected done(q: Quote): void {
    if (q.state === 'CHECKED' && q.requestId) void this.router.navigate(['/stock/a-comparer', q.requestId]);
    else if (this.id()) this.quote.set(q);
    else void this.router.navigate(['/stock/devis', q.id], { replaceUrl: true });
  }
}
