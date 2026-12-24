import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { SiteEntryService } from '@app/core/services/site-entry.service';
import { PAPERS, SiteEntry, SiteEntryDetail, entryLook, kindOf, resultOf, warningLabel } from '@app/core/models/site-entry.model';
import { HistoryComponent } from '@app/shared/history/history.component';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { FieldDecisionComponent } from './field-decision.component';
import { FieldEntryDialogComponent } from './field-entry-dialog.component';

/** V1.8 (D148) — one entry: the paper on the left, the decision on the right, so nobody types from memory. */
@Component({
    selector: 'app-field-detail',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [HistoryComponent, RouterLink, ButtonModule, LoadErrorComponent, FieldDecisionComponent, FieldEntryDialogComponent],
    template: `
    <a class="back" [routerLink]="'/terrain'" [queryParams]="{ status: 'PENDING' }"><i class="pi pi-arrow-left" aria-hidden="true"></i> Saisies à vérifier</a>
    @if (data(); as d) {
      @let e = d.entry;
      @let k = look(e.status);
      <header>
        <h1><i class="pi" [class]="kind(e.kind).icon" aria-hidden="true"></i> {{ kind(e.kind).label }}</h1>
        <span class="chip" [style.--c]="k.color" [style.--s]="k.soft"><i class="pi" [class]="k.icon" aria-hidden="true"></i> {{ k.label }}</span>
        <span class="muted">{{ e.projectName }}</span>
      </header>
      @if (e.warnings.length) {
        <p class="warn"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> À regarder : {{ words(e.warnings) }}</p>
      }
      <div class="two">
        <section class="card">
          @for (m of d.media; track m.id) {
            <figure>
              @if (m.mimeType === 'application/pdf') {
                <a [href]="m.url" target="_blank" rel="noopener"><i class="pi pi-file-pdf" aria-hidden="true"></i> Ouvrir le PDF</a>
              } @else if (m.mimeType.startsWith('audio/')) {
                <audio controls preload="none" [src]="m.url" aria-label="Message vocal"></audio>
              } @else {
                <a [href]="m.url" target="_blank" rel="noopener" aria-label="Ouvrir la photo en grand"><img [src]="m.url" alt="Photo de la saisie" /></a>
              }
              <figcaption>
                @if (m.imported) { <i class="pi pi-upload" aria-hidden="true"></i> Importée }
                @else if (m.mimeType.startsWith('audio/')) { <i class="pi pi-microphone" aria-hidden="true"></i> Dit sur place }
                @else { <i class="pi pi-camera" aria-hidden="true"></i> Prise sur place }
              </figcaption>
            </figure>
          } @empty { <p class="none"><i class="pi pi-image" aria-hidden="true"></i> Aucune photo</p> }
          <dl>
            @for (f of facts(); track f.label) { <div><dt>{{ f.label }}</dt><dd>{{ f.value }}</dd></div> }
          </dl>
        </section>
        <section class="card">
          @if (d.batch?.id && d.batch?.status === 'DRAFT') {
            <h2>Dans un relevé</h2>
            <p>Ce ticket se vérifie avec les autres tickets de la caisse « {{ d.batch?.potName }} ».</p>
            <p><a [routerLink]="['/tresorerie/releves', d.batch?.id]">Ouvrir le relevé de caisse</a></p>
          } @else if (e.status === 'PENDING' && e.canCheck) {
            @if (d.batch && !d.batch.id) {
              <p class="tip">Plusieurs tickets de la caisse « {{ d.batch.potName }} » ? Vérifiez-les ensemble dans un
                <a routerLink="/tresorerie/releves">relevé de caisse</a> : un seul visa et une recharge du même montant.</p>
            }
            <h2>Vérifier</h2>
            <app-field-decision [entry]="e" (decided)="data.set($event)" />
          } @else if (e.status === 'PENDING') {
            <h2>En attente</h2>
            <p>Cette saisie attend la vérification du bureau. Elle ne change encore rien.</p>
          } @else {
            <h2>Décision</h2>
            <p>{{ e.status === 'ACCEPTED' ? 'Acceptée' : 'Refusée' }} par {{ e.decidedByName }}, le {{ at(e.decidedAt) }}.
              @if (e.sameChecker) { <span class="muted">Saisie et vérifiée par la même personne.</span> }</p>
            @if (e.refuseReason) { <p class="warn">Motif : {{ e.refuseReason }}</p> }
            @if (e.refuseVoice) { <audio controls preload="none" [src]="'/api/field-entries/' + e.id + '/answer-voice'" aria-label="Motif dit avec la voix"></audio> }
            @if (d.batch?.id && d.batch?.number) { <p>Vérifié dans le relevé <a [routerLink]="['/tresorerie/releves', d.batch?.id]">{{ d.batch?.number }}</a>.</p> }
            @if (result(); as r) {
              <p class="result"><i class="pi pi-arrow-right" aria-hidden="true"></i>
                @if (r.link) { <a [routerLink]="r.link">{{ r.label }}</a> } @else { <strong>{{ r.label }}</strong> }</p>
            }
            @if (e.correctedById) { <p><a [routerLink]="['/terrain', e.correctedById]">Voir la correction</a></p> }
            @else if (correctable()) {
              <button pButton type="button" label="Corriger" icon="pi pi-pencil" [outlined]="true" (click)="correcting.set(true)"></button>
            }
          }
          @if (e.correctsId) { <p class="muted">Corrige <a [routerLink]="['/terrain', e.correctsId]">une saisie précédente</a>.</p> }
        </section>
      </div>
      <hydra-history kind="SITE_ENTRY" [id]="e.id" [mark]="e" />
      <app-field-entry-dialog [(visible)]="correcting" [corrects]="e" (saved)="open($event)" />
    } @else if (error()) {
      <app-load-error (retry)="load()" />
    } @else {
      <p><i class="pi pi-spin pi-spinner" aria-hidden="true"></i> Chargement…</p>
    }
  `,
    styles: [`
    .back { color: #475569; text-decoration: none; font-weight: 600; font-size: 14px; }
    header { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; margin: 8px 0 12px; }
    h1 { margin: 0; font-size: 22px; font-weight: 800; } h2 { margin: 0 0 14px; font-size: 17px; }
    .muted { color: #64748b; }
    .chip { display: inline-flex; align-items: center; gap: 5px; padding: 3px 10px; border-radius: 999px; font-size: 12px; font-weight: 700; background: var(--s); color: var(--c); }
    .two { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); gap: 16px; align-items: start; }
    .card { background: #fff; border: 1px solid #e2e8f0; border-radius: 14px; padding: 18px; }
    figure { margin: 0 0 12px; } figure img { max-width: 100%; max-height: 420px; border-radius: 10px; display: block; border: 1px solid #e2e8f0; }
    audio { width: 100%; } figcaption { margin-top: 4px; color: #64748b; font-size: 13px; }
    .none { padding: 24px; text-align: center; background: #f8fafc; border-radius: 10px; color: #64748b; }
    dl { margin: 0; display: grid; grid-template-columns: 1fr 1fr; gap: 10px; } dt { color: #64748b; font-size: 12px; } dd { margin: 0; font-weight: 600; overflow-wrap: anywhere; }
    .tip { margin: 0 0 14px; padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); color: var(--hy-ink); }
    .warn { padding: 10px 12px; border-radius: 8px; background: #fffbeb; color: #92400e; }
    .result { padding: 12px; border-radius: 8px; background: #f0fdf4; }
    @media (max-width: 900px) { .two { grid-template-columns: minmax(0, 1fr); } }
  `]
})
export class FieldDetailComponent {
  private entries = inject(SiteEntryService);
  private router = inject(Router);
  private destroyRef = inject(DestroyRef);
  private id = '';

  readonly look = entryLook;
  readonly kind = kindOf;
  data = signal<SiteEntryDetail | null>(null);
  error = signal(false);
  correcting = signal(false);
  result = computed(() => { const d = this.data(); return d ? resultOf(d.entry) : null; });
  correctable = computed(() => { const e = this.data()?.entry; return !!e && (e.status === 'REFUSED' || e.kind === 'WORK'); });
  facts = computed(() => { const e = this.data()?.entry; return e ? factsOf(e) : []; });

  constructor() {
    inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.id = p.get('id') ?? '';
      this.load();
    });
  }

  load(): void {
    this.error.set(false);
    this.data.set(null);
    this.entries.detail(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => this.data.set(d),
      error: () => this.error.set(true),
    });
  }

  open(d: SiteEntryDetail): void {
    void this.router.navigate(['/terrain', d.entry.id]);
  }

  words(codes: string[]): string {
    return codes.map(warningLabel).join(' · ');
  }

  at = when;
}

function when(iso: string | null): string {
  return iso ? new Date(iso).toLocaleString('fr-FR', { dateStyle: 'short', timeStyle: 'short' }) : '—';
}

/** Only what was written: an empty field is not shown. */
export function factsOf(e: SiteEntry): { label: string; value: string }[] {
  const rows: [string, string | null][] = [
    ['Sur le chantier le', when(e.capturedAt)],
    ['Reçue au bureau le', when(e.receivedAt)],
    ['Saisie par', e.authorName],
    ['Envoyée par', e.reportedBy],
    [e.kind === 'CASH' ? 'Payé à' : 'Fournisseur', e.partyName],
    ['N° du papier', e.paperRef],
    ['Papier', e.paperKind ? PAPERS[e.paperKind] : null],
    ['Quantité', e.quantity == null ? null : `${e.quantity.toLocaleString('fr-FR')} ${e.uom ?? ''}`.trim()],
    ['Montant', e.amount == null ? null : `${e.amount.toLocaleString('fr-FR', { minimumFractionDigits: 3 })} TND`],
    ['Position', e.lat == null ? null : `${e.lat}, ${e.lng}${e.accuracyM == null ? '' : ` (± ${e.accuracyM} m)`}`],
    ['Note', e.note],
  ];
  return rows.filter((r): r is [string, string] => !!r[1]).map(([label, value]) => ({ label, value }));
}
