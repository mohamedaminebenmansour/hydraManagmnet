import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { SiteEntryService } from '@app/core/services/site-entry.service';
import { ARRIVED, Arrival, PAPERS, SiteEntry, SiteEntryDetail, entryLook, stateOf, kindOf, resultOf, warningLabel } from '@app/core/models/site-entry.model';
import { HistoryComponent } from '@app/shared/history/history.component';
import { EntryMediaComponent } from '@app/shared/entry-media.component';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { DossierLinkComponent } from '@app/shared/chain/dossier-link.component';
import { HeldByComponent } from '@app/shared/proof/held-by.component';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { ArrivalProblemComponent } from './arrival-problem.component';
import { Refusal, RefusalComponent } from '@app/shared/refusal.component';
import { FieldDecisionComponent } from './field-decision.component';
import { FieldEntryDialogComponent } from './field-entry-dialog.component';
import { serverMessage } from '@app/core/services/bank.service';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** V1.8 (D148) — one entry: the paper on the left, the decision on the right, so nobody types from memory. */
@Component({
    selector: 'app-field-detail',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [RefusalComponent, LoadingComponent, PageComponent, ButtonComponent, ReasonButtonComponent, ArrivalProblemComponent, EntryMediaComponent, HistoryComponent, RouterLink, LoadErrorComponent, FieldDecisionComponent, FieldEntryDialogComponent, DossierLinkComponent, HeldByComponent],
    template: `
        @if (data(); as d) {
      @let e = d.entry;
      @let k = look(state(e));
      <hydra-page [title]="kind(e.kind).label" [sub]="e.projectName || ''">
        <hydra-button action [label]="onlyPapers ? 'Mes papiers' : 'Saisies à vérifier'" icon="back" kind="quiet" link="/terrain" [params]="onlyPapers ? {} : { status: 'PENDING' }" />
      </hydra-page>
      <div class="state">
        <span class="chip" [style.--c]="k.color" [style.--s]="k.soft"><i class="pi" [class]="k.icon" aria-hidden="true"></i> {{ k.label }}</span>
        @if (e.kind === 'PAPER' || e.kind === 'CASH' || e.kind === 'RECEPTION' || (e.kind === 'WORK' && e.status === 'ACCEPTED')) { <app-dossier-link kind="ENTRY" [id]="e.id" /> }
      </div>
      @if (e.warnings.length) {
        <p class="warn"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> À regarder : {{ words(e.warnings) }}</p>
      }
      @if (d.arrival?.problem; as p) { <app-arrival-problem [problem]="p" /> }
      @if (e.kind === 'WORK' && !onlyPapers) { <app-held-by [entry]="e.id" [mark]="e" /> }
      <div class="two">
        <section class="card">
          <app-entry-media [media]="d.media" />
          <dl>
            @for (f of facts(); track f.label) { <div><dt>{{ f.label }}</dt><dd>{{ f.value }}</dd></div> }
          </dl>
        </section>
        <section class="card" [class.answer]="e.status !== 'PENDING' && e.status !== 'NOTED'">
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
            @if (d.checker && !d.checker.me) { <p class="tip">C'est {{ d.checker.name }} qui vérifie les travaux de ce chantier. Vous pouvez aussi le faire.</p> }
            <app-field-decision [entry]="e" [arrival]="d.arrival ?? null" (decided)="data.set($event)" (moved)="again()" />
          } @else if (e.status === 'PENDING') {
            <h2>En attente</h2>
            <p>@if (e.kind === 'PAPER') { Le papier est arrivé. Cette page vous dira ce qu'il est devenu. } @else { Cette saisie attend {{ d.checker ? 'la vérification de ' + d.checker.name : e.mine ? 'une autre personne : on ne vérifie pas sa propre saisie' : 'la vérification du bureau' }}. Elle ne change encore rien. }</p>
          } @else if (e.status === 'NOTED') {
            <h2>Rien à vérifier</h2>
            <p>Le chantier dit où le rocher commence ou finit. Ce repère n'a pas de quantité : personne n'a à l'accepter. Le rocher se mesure dans « <a routerLink="/avancement" [queryParams]="{ chantier: e.projectId, vue: 'rocher' }">Avancement, Rocher</a> ».</p>
            @if (e.canCheck) {
              @if (refusing()) { <app-refusal to="entry" [busy]="cancelling()" (refused)="refuse($event)" (back)="refusing.set(false)" /> }
              @else { <hydra-button label="Refuser…" icon="close" (press)="refusing.set(true)" /> }
            }
          } @else {
            <h2>Décision</h2>
            <p>{{ e.cancels ? 'Annulée' : e.status === 'ACCEPTED' ? 'Acceptée' : 'Refusée' }} par {{ e.decidedByName }}, le {{ at(e.decidedAt) }}.
              @if (e.sameChecker && !e.cancels) { <span class="muted">Saisie et vérifiée par la même personne.</span> }</p>
            @if (e.refuseReason) { <p class="warn">Motif : {{ e.refuseReason }}</p> }
            @if (e.refuseVoice) { <audio controls preload="none" [src]="'/api/field-entries/' + e.id + '/answer-voice'" aria-label="Motif dit avec la voix"></audio> }
            @if (e.refuseVoiceErased) { <p class="muted">Son supprimé, après le délai choisi par l'entreprise.</p> }
            @if (d.batch?.id && d.batch?.number) { <p>Vérifié dans le relevé <a [routerLink]="['/tresorerie/releves', d.batch?.id]">{{ d.batch?.number }}</a>.</p> }
            @if (result(); as r) {
              <p class="result" [class.gone]="e.cancels || e.cancelled"><i class="pi pi-arrow-right" aria-hidden="true"></i>
                @if (e.kind === 'PAPER') { Devenu : } @if (r.link) { <a [routerLink]="r.link">{{ r.label }}</a> } @else { <strong>{{ r.label }}</strong> }</p>
            }
            @if (e.correctedById) { <p><a [routerLink]="['/terrain', e.correctedById]">{{ e.cancelled ? "Voir l'annulation et son motif" : 'Voir la correction' }}</a></p> }
            @else if (correctable()) {
              <hydra-button label="Corriger" icon="sign" (press)="correcting.set(true)" />
            }
            @if (d.canCancel) {
              <hydra-reason-button inputId="entry-cancel" label="Annuler cette quantité" ask="Pourquoi ? La saisie reste visible, sa quantité ne compte plus." [ready]="why" [busy]="cancelling()" (confirmed)="cancel($event)" />
            }
          }
          @if (e.correctsId) { <p class="muted">{{ e.cancels ? 'Annule' : 'Corrige' }} <a [routerLink]="['/terrain', e.correctsId]">une saisie précédente</a>.</p> }
        </section>
      </div>
      <hydra-history kind="SITE_ENTRY" [id]="e.id" [mark]="e" />
      <app-field-entry-dialog [(visible)]="correcting" [corrects]="e" (saved)="open($event)" />
    } @else if (error()) {
      <app-load-error (retry)="load()" />
    } @else {
      <hydra-loading shape="page" />
    }
  `,
    styles: [`
    .state { display: flex; align-items: center; gap: var(--hy-3); flex-wrap: wrap; margin: 0 0 var(--hy-3); }
    h2 { margin: 0 0 14px; font-size: var(--hy-text-l); }
    .muted { color: var(--hy-ink-2); }
    .chip { display: inline-flex; align-items: center; gap: 5px; padding: 3px 10px; border-radius: 999px; font-size: var(--hy-text-s); font-weight: 700; background: var(--s); color: var(--c); }
    .two { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); gap: var(--hy-4); align-items: start; }
    .card { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); padding: 18px; }
    @media (min-width: 901px) { .two > .card:first-child { position: sticky; top: var(--hy-4); } } /* the photo stays beside the fields that are read on it */
    app-entry-media { margin-bottom: var(--hy-3); }
    audio { width: 100%; }
    dl { margin: 0; display: grid; grid-template-columns: 1fr 1fr; gap: 10px; } dt { color: var(--hy-ink-2); font-size: var(--hy-text-s); } dd { margin: 0; font-weight: 600; overflow-wrap: anywhere; }
    .tip { margin: 0 0 14px; padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); color: var(--hy-ink); }
    .warn i, .result i { margin-inline-end: var(--hy-2); }
    .warn { padding: 10px var(--hy-3); border-radius: var(--hy-r-s); background: var(--hy-wait-soft); color: var(--hy-wait); }
    .result { padding: var(--hy-3); border-radius: var(--hy-r-s); background: var(--hy-ok-soft); } .gone { background: var(--hy-info-soft); }
    @media (max-width: 900px) { .two { grid-template-columns: minmax(0, 1fr); } .answer { order: -1; } }
  `]
})
export class FieldDetailComponent {
  private entries = inject(SiteEntryService);
  private router = inject(Router);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);
  private id = '';

  readonly look = entryLook;
  readonly state = stateOf;
  readonly kind = kindOf;
  data = signal<SiteEntryDetail | null>(null);
  error = signal(false);
  correcting = signal(false);
  readonly refusing = signal(false);
  readonly cancelling = signal(false);
  /** The usual reasons, one press. */
  readonly why = ['Saisie en double', 'Mauvais chantier'];
  private readonly auth = inject(AuthService);
  readonly onlyPapers = !this.auth.can(PERM.FIELD_CREATE);
  /** What it became; the link only for who may open that page. */
  result = computed(() => {
    const e = this.data()?.entry, r = e ? resultOf(e) : null;
    const right = e?.factureId ? PERM.INVOICE_READ : e?.blId ? PERM.STOCK_VIEW : PERM.CASH_READ;
    return r && { ...r, link: this.auth.can(right) ? r.link : null };
  });
  correctable = computed(() => { const e = this.data()?.entry; return !!e && (e.status === 'REFUSED' || e.kind === 'WORK'); });
  facts = computed(() => { const e = this.data()?.entry; return e ? factsOf(e, this.data()?.arrival) : []; });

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

  /** T148: the kind of the paper changed. If it is now for somebody else, back to the list, and it is said. */
  again(): void {
    this.entries.detail(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => this.data.set(d),
      error: () => {
        this.msgs.add({ severity: 'success', summary: 'Papier transmis', detail: 'La personne qui s\'en occupe le verra dans « Mes actions ».' });
        void this.router.navigate(['/terrain']);
      },
    });
  }

  open(d: SiteEntryDetail): void {
    void this.router.navigate(['/terrain', d.entry.id]);
  }

  /** T292: nothing is erased; the page shows the cancellation, which names the first entry. */
  cancel(reason: string): void {
    this.cancelling.set(true);
    this.entries.cancel(this.id, reason).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => {
        this.cancelling.set(false);
        this.msgs.add({ severity: 'success', summary: 'Quantité annulée', detail: 'Elle ne compte plus. Le prochain papier la reprend si un papier la comptait déjà.' });
        this.open(d);
      },
      error: err => {
        this.cancelling.set(false);
        this.msgs.add({ severity: 'error', summary: 'Quantité non annulée', detail: serverMessage(err, 'Réessayez dans un instant.'), life: 8000 });
      },
    });
  }

  /** T415: the mark of a rock is accepted by nobody; a wrong one is refused here. */
  refuse(why: Refusal): void {
    this.cancelling.set(true);
    this.entries.refuse(this.id, why).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => { this.cancelling.set(false); this.refusing.set(false); this.data.set(d); },
      error: err => {
        this.cancelling.set(false);
        this.msgs.add({ severity: 'error', summary: 'Repère non refusé', detail: serverMessage(err, 'Réessayez dans un instant.'), life: 8000 });
      },
    });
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
export function factsOf(e: SiteEntry, arrival?: Arrival | null): { label: string; value: string }[] {
  const rows: [string, string | null][] = [
    ['Sur le chantier le', when(e.capturedAt)],
    ['Dit sur le chantier', arrival?.said ? ARRIVED[arrival.said] : null],
    ['Commande reconnue', arrival?.order ?? null],
    ['Reçue au bureau le', when(e.receivedAt)],
    ['Saisie par', e.authorName],
    ['Envoyée par', e.reportedBy],
    [e.kind === 'CASH' ? 'Payé à' : 'Fournisseur', e.partyName],
    ['N° du papier', e.paperRef],
    ['Papier', e.paperKind ? PAPERS[e.paperKind] : null],
    ['Quantité', e.quantity == null ? null : `${e.quantity.toLocaleString('fr-FR')} ${e.uom ?? ''}`.trim()],
    ['Montant', e.amount == null ? null : `${e.amount.toLocaleString('fr-FR', { minimumFractionDigits: 3 })} TND`],
    ['Position', e.lat == null ? null : `${e.lat}, ${e.lng}${e.accuracyM == null ? '' : ` (± ${e.accuracyM} m)`}`],
    [e.cancels ? 'Motif' : 'Note', e.note],
  ];
  return rows.filter((r): r is [string, string] => !!r[1]).map(([label, value]) => ({ label, value }));
}
