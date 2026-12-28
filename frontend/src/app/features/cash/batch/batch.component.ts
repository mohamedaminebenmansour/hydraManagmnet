import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { HistoryComponent } from '@app/shared/history/history.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { BatchApi, BatchDetail, BatchLine, Change } from './batch.api';
import { BatchLinesComponent } from './batch-lines.component';
import { REFILL_LOOK, STATUS_LOOK, afterRefill, day } from './batch-words';
import { BatchLineDialogComponent } from './line-dialog.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * T25 one relevé (docs/modules/cash/caisse-chantier.md §4.2): the tickets of one box (or of one person's advance) checked together,
 * then validated once: one payment per retained ticket and one refill of the same total. The server computes every total and every check.
 */
@Component({
  selector: 'app-cash-batch',
  imports: [LoadingComponent, HistoryComponent, BatchLineDialogComponent, BatchLinesComponent, ButtonComponent, ErrorComponent, FieldComponent, IconComponent, MoneyComponent,
    PageComponent, PanelComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page [title]="title()" [sub]="sub()">
      @if (d()?.canValidate || (d()?.head?.status === 'DRAFT' && d()?.canEdit)) {
        <hydra-button action kind="main" icon="approve" label="Valider le relevé" (press)="openValidate()" />
      }
      @if (failed()) { <hydra-error text="Impossible de lire ce relevé." (retry)="load()" /> }
      @else if (d(); as d) {
        <div class="stack">
          <p class="back"><a routerLink="/tresorerie/releves"><i class="pi pi-arrow-left" aria-hidden="true"></i> Tous les relevés</a>
            <span class="state" [style.color]="look().color" [style.background]="look().soft"><i [class]="'pi ' + look().icon" aria-hidden="true"></i>{{ look().label }}</span>
            @if (d.head.status === 'VALIDATED') {
              <span class="state" [style.color]="refill().color" [style.background]="refill().soft"><i [class]="'pi ' + refill().icon" aria-hidden="true"></i>{{ refill().label }}</span>
            }
          </p>

          @if (d.head.status === 'VALIDATED') {
            <section class="block done" aria-label="Recharge">
              <p><strong>Validé le {{ dayText(d.head.validatedAt) }} par {{ d.head.validatedBy }}.</strong>
                {{ kept() }} paiement{{ kept() > 1 ? 's' : '' }} enregistré{{ kept() > 1 ? 's' : '' }}, retenu {{ money(d.retainedTotal) }} TND.</p>
              @if (d.refillMovementId) {
                <p>Recharge de {{ money(d.head.refillAmount ?? 0) }} TND : {{ refill().label.toLowerCase() }}, <a [routerLink]="['/tresorerie/operations', d.refillMovementId]">voir l'opération</a>.</p>
              }
              @if (d.canSendRefill) {
                <hydra-button kind="main" icon="send" label="Envoyer la recharge" [busy]="busy() === 'refill'" (press)="sendRefill()" />
              }
            </section>
          }

          <section class="figures" aria-label="Chiffres du relevé">
            <div><span>Tickets</span><strong><hydra-money [value]="d.ticketTotal" [unit]="true" /></strong><small>{{ d.lines.length }} ticket{{ d.lines.length > 1 ? 's' : '' }}</small></div>
            <div class="main"><span>Retenu</span><strong><hydra-money [value]="d.retainedTotal" [unit]="true" /></strong><small>{{ kept() }} retenu{{ kept() > 1 ? 's' : '' }}</small></div>
            <div><span>Refusé ou réduit</span><strong><hydra-money [value]="d.refusedTotal" [unit]="true" /></strong><small>rendu au porteur</small></div>
            @if (d.head.kind === 'BOX') {
              <div><span>En caisse</span><strong><hydra-money [value]="d.balance" [unit]="true" /></strong>
                <small>{{ d.floatAmount == null ? 'sans fonds fixe' : 'fonds fixe ' + money(d.floatAmount) }}</small></div>
            } @else {
              <div><span>Avance ouverte</span><strong><hydra-money [value]="d.openAdvance" [unit]="true" /></strong><small>{{ d.head.partyName }}</small></div>
            }
          </section>

          @if (d.aboveCap && d.head.status === 'DRAFT') {
            <p class="notice" role="note"><hydra-icon name="late" /><span>
              {{ d.aboveCap }} ticket{{ d.aboveCap > 1 ? 's' : '' }} du terrain dépasse{{ d.aboveCap > 1 ? 'nt' : '' }} le plafond de {{ money(d.cap) }} TND :
              {{ d.aboveCap > 1 ? 'ils restent' : 'il reste' }} dans les <a routerLink="/terrain" [queryParams]="{ kind: 'CASH' }">saisies de terrain</a>, à vérifier un par un.</span></p>
          }

          <section aria-labelledby="rc-t" class="block">
            <div class="bar">
              <h2 id="rc-t">Les tickets</h2>
              @if (d.canEdit) {
                @if (d.head.kind === 'BOX') { <hydra-button icon="redo" label="Reprendre les tickets du terrain" [busy]="busy() === 'collect'" (press)="collect()" /> }
                <hydra-button icon="add" label="Ajouter un ticket" (press)="dialog()?.show()" />
              }
            </div>
            <app-batch-lines [lines]="d.lines" [deliveries]="d.deliveries ?? {}" [natures]="d.natures" [edit]="d.canEdit" (changed)="change($event.line, $event.change)" (removed)="remove($event)" />
          </section>

          <div class="two">
            <section aria-labelledby="rc-f" class="block">
              <h2 id="rc-f">Photos des papiers</h2>
              <p class="note">Pour les tickets tapés au bureau : une photo de la pile suffit.</p>
              @if (d.files.length) {
                <ul class="files">
                  @for (f of d.files; track f.documentId) {
                    <li><a [routerLink]="['/documents', f.documentId]"><hydra-icon name="document" /> {{ f.title }}</a>
                      @if (d.canEdit) { <button type="button" class="icon" [attr.aria-label]="'Retirer ' + f.title" (click)="removeFile(f.documentId)"><hydra-icon name="remove" /></button> }
                    </li>
                  }
                </ul>
              } @else { <p class="note">Aucune photo.</p> }
              @if (d.canEdit) {
                <label class="upload">
                  <input type="file" multiple accept=".pdf,.png,.jpg,.jpeg,.webp,image/*" (change)="upload($any($event.target))" />
                  <hydra-icon name="photo" /> {{ busy() === 'files' ? 'Envoi…' : 'Ajouter des photos' }}
                </label>
              }
            </section>

            @if (d.head.status === 'DRAFT') {
            <section aria-labelledby="rc-c" class="block">
              <h2 id="rc-c">Avant de valider</h2>
              <ul class="checks">
                @for (c of d.checks; track c.code) {
                  <li [class.ko]="!c.ok"><hydra-icon [name]="c.ok ? 'ok' : 'late'" /> {{ c.text }}</li>
                }
              </ul>
            </section>
            }
          </div>


          @if (d.head.status === 'DRAFT' && d.canEdit) {
            <p class="end"><hydra-button kind="quiet" icon="refused" label="Abandonner ce relevé" (press)="cancelOpen.set(true)" /></p>
          }
          <hydra-history kind="BATCH" [id]="d.head.id" [mark]="d" />
        </div>

        <app-batch-line-dialog [batchId]="d.head.id" [cap]="d.cap" [natures]="d.natures" (saved)="d$.set($event)" />
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>

    <hydra-panel title="Valider le relevé" [(open)]="validateOpen">
      @if (d(); as d) {
        <div class="form">
          <p class="lead">{{ kept() }} ticket{{ kept() > 1 ? 's' : '' }} retenu{{ kept() > 1 ? 's' : '' }} pour <strong>{{ money(d.retainedTotal) }} TND</strong>.
            @if (refused()) { {{ refused() }} refusé{{ refused() > 1 ? 's' : '' }} : le porteur verra le motif. }</p>
          @if (!d.canValidate) {
            <ul class="checks">@for (c of bad(); track c.code) { <li class="ko"><hydra-icon name="late" /> {{ c.text }}</li> }</ul>
          } @else if (d.head.kind === 'BOX') {
            <label class="check"><input type="checkbox" [checked]="refillOn()" (change)="refillOn.set(!refillOn())" />
              Recharger la caisse du même montant ({{ money(d.retainedTotal) }} TND)</label>
            @if (refillOn()) {
              <hydra-field label="L'argent vient de" for="rc-src" [error]="triedValidate() && !source() ? 'Choisissez d\\'où vient la recharge.' : ''">
                <select #s id="rc-src" class="hy-input" (change)="source.set(s.value)">
                  <option value="">Choisir…</option>
                  @for (x of d.sources; track x.potId) { <option [value]="x.potId" [selected]="x.potId === source()">{{ x.name }}</option> }
                </select>
              </hydra-field>
              <p class="note">{{ after() }}</p>
              <label class="check"><input type="checkbox" [checked]="sendNow()" (change)="sendNow.set(!sendNow())" /> Envoyer la recharge maintenant</label>
              @if (sendNow() && d.retainedTotal > d.selfPostLimit) {
                <p class="note"><hydra-icon name="info" /> Au-dessus de {{ money(d.selfPostLimit) }} TND, une deuxième personne envoie la recharge :
                  elle attendra dans « Mes actions ».</p>
              }
            } @else { <p class="note">La caisse gardera {{ money(d.balance - d.retainedTotal) }} TND.</p> }
          } @else {
            <p class="note">Les tickets justifient l'avance de {{ d.head.partyName }} : il restera {{ money((d.openAdvance ?? 0) - d.retainedTotal) }} TND à justifier ou à rendre.</p>
          }
        </div>
      }
      <hydra-button foot kind="main" icon="approve" label="Valider" [disabled]="!d()?.canValidate" [why]="!d() ? '' : bad().length ? 'Réglez les points marqués ci-dessus.' : 'Votre rôle ne valide pas les relevés.'" [busy]="busy() === 'validate'" (press)="validate()" />
    </hydra-panel>

    <hydra-panel title="Abandonner ce relevé" [(open)]="cancelOpen">
      <p>Les tickets du terrain retournent dans les saisies à vérifier ; les tickets tapés et les photos sont supprimés.</p>
      <hydra-button foot kind="danger" icon="refused" label="Abandonner" [busy]="busy() === 'cancel'" (press)="cancel()" />
    </hydra-panel>
  `,
  styles: `
    .stack, .block { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .stack { gap: var(--hy-5); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    .back { display: flex; flex-wrap: wrap; gap: var(--hy-3); align-items: center; margin: 0; }
    .back a { display: inline-flex; gap: var(--hy-1); align-items: center; }
    .state { display: inline-flex; gap: 6px; align-items: center; padding: 3px var(--hy-2); border-radius: var(--hy-r-s); font-weight: 600; font-size: var(--hy-text-s); }
    .figures { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: var(--hy-3); }
    .figures div { display: grid; gap: 2px; padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .figures .main { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    .figures span, .figures small, .note { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .figures strong { font-size: var(--hy-text-l); }
    .notice { display: flex; gap: var(--hy-2); align-items: flex-start; margin: 0; padding: var(--hy-3) var(--hy-4); border-radius: var(--hy-r-l);
      background: var(--hy-wait-soft); color: var(--hy-ink); }
    .notice hydra-icon { color: var(--hy-wait); }
    .bar { display: flex; flex-wrap: wrap; gap: var(--hy-2); align-items: center; }
    .bar h2 { margin-inline-end: auto; }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-5); align-items: start; }
    .two .block { padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .note { margin: 0; display: flex; gap: var(--hy-1); align-items: center; }
    .files, .checks { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--hy-2); }
    .files li { display: flex; align-items: center; gap: var(--hy-2); justify-content: space-between; }
    .files a { display: inline-flex; gap: var(--hy-1); align-items: center; overflow-wrap: anywhere; }
    .checks li { display: flex; gap: var(--hy-2); align-items: flex-start; }
    .checks li hydra-icon { color: var(--hy-ok); flex: none; }
    .checks li.ko { color: var(--hy-ink); font-weight: 600; }
    .checks li.ko hydra-icon { color: var(--hy-wait); }
    .upload { display: flex; gap: var(--hy-2); align-items: center; min-height: var(--hy-touch); padding: var(--hy-2) var(--hy-3); border: 1px dashed var(--hy-field-line);
      border-radius: var(--hy-r); color: var(--hy-brand-strong); font-weight: 600; cursor: pointer; }
    .upload:hover { background: var(--hy-brand-soft); }
    .upload:focus-within { outline: 3px solid var(--hy-focus); }
    .upload input { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    .icon { width: 40px; height: 40px; border: 0; border-radius: var(--hy-r-s); background: transparent; color: var(--hy-ink-2); cursor: pointer; }
    .icon:hover { background: var(--hy-bad-soft); color: var(--hy-bad); }
    .done { padding: var(--hy-4); border-radius: var(--hy-r-l); background: var(--hy-ok-soft); }
    .done p { margin: 0; }
    .end { margin: 0; }
    .form { display: grid; gap: var(--hy-4); }
    .lead { margin: 0; font-size: var(--hy-text-l); }
    .check { display: flex; gap: var(--hy-2); align-items: center; min-height: var(--hy-touch); font-weight: 600; }
    .check input { width: 22px; height: 22px; }
    @media (max-width: 860px) { .figures { grid-template-columns: 1fr 1fr; } .two { grid-template-columns: minmax(0, 1fr); } }
  `,
})
export class CashBatchComponent {
  private readonly api = inject(BatchApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly dialog = viewChild(BatchLineDialogComponent);

  protected readonly d$ = signal<BatchDetail | null>(null);
  protected readonly d = this.d$.asReadonly();
  protected readonly failed = signal(false);
  protected readonly busy = signal<string | null>(null);
  protected readonly validateOpen = signal(false);
  protected readonly cancelOpen = signal(false);
  protected readonly refillOn = signal(true);
  protected readonly sendNow = signal(true);
  protected readonly source = signal('');
  protected readonly triedValidate = signal(false);
  protected readonly dayText = day;
  protected readonly money = moneyText;
  private id = '';

  protected readonly title = computed(() => {
    const h = this.d()?.head;
    if (!h) return 'Relevé de caisse';
    const n = h.number ?? 'Relevé en préparation';
    return h.kind === 'ADVANCE' ? `${n} · avance de ${h.partyName}` : `${n} · ${h.potName}`;
  });
  protected readonly sub = computed(() => {
    const d = this.d();
    if (!d) return '';
    return d.head.kind === 'ADVANCE' ? `Tickets qui justifient l'avance · ${d.head.projectName}`
      : `${d.head.holderName ?? 'Sans porteur'} · ${d.head.projectName} · créé le ${day(d.head.createdOn)}`;
  });
  protected readonly look = computed(() => STATUS_LOOK[this.d()?.head.status ?? 'DRAFT']);
  protected readonly refill = computed(() => REFILL_LOOK[this.d()?.head.refill ?? 'NONE']);
  protected readonly kept = computed(() => (this.d()?.lines ?? []).filter(l => l.retained).length);
  protected readonly refused = computed(() => (this.d()?.lines ?? []).filter(l => !l.retained).length);
  protected readonly bad = computed(() => (this.d()?.checks ?? []).filter(c => !c.ok));
  protected readonly after = computed(() => { const d = this.d(); return d ? afterRefill(d.balance, d.floatAmount) : ''; });

  constructor() {
    this.route.paramMap.pipe(takeUntilDestroyed()).subscribe(p => { this.id = p.get('id') ?? ''; this.load(); });
  }

  load(): void {
    this.failed.set(false);
    this.api.detail(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => { this.d$.set(d); this.source.set(d.refillFromPotId ?? ''); },
      error: () => { this.d$.set(null); this.failed.set(true); },
    });
  }

  protected change(line: BatchLine, change: Change): void { this.run(null, this.api.change(this.id, line.id, change), 'Ticket non enregistré'); }

  protected remove(line: BatchLine): void { this.run(null, this.api.remove(this.id, line.id), 'Ticket non retiré'); }

  protected collect(): void { this.run('collect', this.api.collect(this.id), 'Tickets non repris'); }

  protected removeFile(documentId: string): void { this.run(null, this.api.removeFile(this.id, documentId), 'Photo non retirée'); }

  protected upload(input: HTMLInputElement): void {
    const files = Array.from(input.files ?? []);
    input.value = '';
    if (files.length) this.run('files', this.api.addFiles(this.id, files), 'Photos non envoyées');
  }

  protected openValidate(): void { this.triedValidate.set(false); this.validateOpen.set(true); }

  protected validate(): void {
    const d = this.d();
    if (!d) return;
    this.triedValidate.set(true);
    const box = d.head.kind === 'BOX';
    if (box && this.refillOn() && !this.source()) return;
    this.busy.set('validate');
    this.api.validate(this.id, { refill: box && this.refillOn(), fromPotId: box && this.refillOn() ? this.source() : null, sendNow: box && this.refillOn() && this.sendNow() })
      .subscribe({
        next: r => {
          this.busy.set(null);
          this.validateOpen.set(false);
          this.msgs.add({ severity: 'success', summary: `Relevé ${r.number} validé`, detail: `${r.payments} paiement${r.payments > 1 ? 's' : ''} enregistré${r.payments > 1 ? 's' : ''}.` });
          r.warnings.forEach(w => this.msgs.add({ severity: 'warn', summary: 'Recharge', detail: w, life: 10_000 }));
          this.load();
        },
        error: err => { this.busy.set(null); this.msgs.add({ severity: 'error', summary: 'Relevé non validé', detail: serverMessage(err, 'Réessayez.') }); this.load(); },
      });
  }

  protected sendRefill(): void {
    this.busy.set('refill');
    this.api.refill(this.id).subscribe({
      next: () => { this.busy.set(null); this.msgs.add({ severity: 'success', summary: 'Recharge envoyée', detail: 'Le porteur la confirme à réception.' }); this.load(); },
      error: err => { this.busy.set(null); this.msgs.add({ severity: 'error', summary: 'Recharge non envoyée', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  protected cancel(): void {
    this.busy.set('cancel');
    this.api.cancel(this.id).subscribe({
      next: () => { this.busy.set(null); this.cancelOpen.set(false); void this.router.navigate(['/tresorerie/releves']); },
      error: err => { this.busy.set(null); this.msgs.add({ severity: 'error', summary: 'Abandon impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  /** Every change answers the whole relevé, so totals and checks always come from the server. */
  private run(key: string | null, call: Observable<BatchDetail>, failure: string): void {
    if (key) this.busy.set(key);
    call.subscribe({
      next: d => { this.busy.set(null); this.d$.set(d); },
      error: err => { this.busy.set(null); this.msgs.add({ severity: 'error', summary: failure, detail: serverMessage(err, 'Réessayez.') }); this.load(); },
    });
  }
}
