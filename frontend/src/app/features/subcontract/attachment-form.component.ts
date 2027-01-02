import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Subject, catchError, debounceTime, of, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { ControlPointsComponent, mayGoOn } from '@app/shared/control-points.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { siteTake } from '@app/shared/forms/site-take';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { AttachmentPrintComponent } from '@app/shared/proof/attachment-print.component';
import { ProofSheetComponent } from '@app/shared/proof/proof-sheet.component';
import { proofText } from '@app/shared/proof/proof.api';
import { Attachment, Detail, Preview, Qty, SubcontractApi } from './subcontract.api';
import { qtyText, readNumber, typedQty } from './subcontract-words';

/**
 * « Nouvel attachement » (spec ST4, ST5): the quantity of the period is typed, line by line. Before saving, the server gives the cumul, its amount
 * and what goes beyond the contract (DS-06). A draft counts nothing; « Valider » freezes it.
 */
@Component({
  selector: 'app-attachment-form',
  imports: [AttachmentPrintComponent, ButtonComponent, ControlPointsComponent, DateInputComponent, FieldComponent, IconComponent, PanelComponent, ProofSheetComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="title()" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <div class="two">
          <hydra-field label="Fin de la période" for="at-end" help="Le dernier jour mesuré. Pas avant l'attachement précédent.">
            <hydra-date-input inputId="at-end" [value]="end()" (valueChange)="setEnd($event)" />
          </hydra-field>
          <div class="period">
            <span>Cette période</span>
            <strong>{{ money(preview()?.periodAmount) }}</strong>
            <small>Cumul après : {{ money(preview()?.afterAmount) }}</small>
          </div>
        </div>
        @if (draft()?.overBy; as who) { <p class="warn"><hydra-icon name="team" /> {{ who }} demande de dépasser le contrat : « {{ draft()?.overReason }} ». Cela ne compte pas encore. Vous le confirmez en validant.</p> }
        @if (asTotal()) { <p class="hint">Écrivez la quantité <strong>juste, depuis le début</strong>. HYDRA calcule la différence, en plus ou en moins. L'ancien attachement ne change pas et reste lisible.</p> }
        @else { <p class="hint">Saisissez la quantité <strong>de la période</strong>. Le cumul est calculé.</p>
          @if (detail()?.validatedCount) { <div><hydra-button kind="quiet" icon="sign" label="Corriger une quantité déjà validée" (press)="correct('')" /></div> } }
        @if (site().length) { <div><hydra-button icon="work" label="Prendre les quantités du chantier" (press)="takeSite()" /></div> }
        @if (preview()?.changes?.length) {
          <div class="changes"><strong>Changé depuis le papier précédent</strong><ul>@for (c of preview()!.changes; track $index) { <li>{{ c }}</li> }</ul></div>
        }
        <ol class="lines">
          @for (l of lines(); track l.contractLineId; let i = $index) {
            <li [class.over]="l.over">
              <span class="what">{{ l.designation }}</span>
              <label class="qty">
                <span class="sr">{{ asTotal() ? 'Quantité juste depuis le début' : 'Quantité de la période' }}, {{ l.designation }}</span>
                @if (asTotal()) {
                  <input class="hy-input num" inputmode="decimal" [value]="totals()[l.contractLineId] ?? plain(l.after)" (input)="typeTotal(l.contractLineId, l.before, $any($event.target).value)" />
                } @else {
                <input class="hy-input num" inputmode="decimal" [value]="typed()[l.contractLineId] ?? ''" placeholder="0"
                       (input)="type(l.contractLineId, $any($event.target).value)" /> }
                <span class="unit">{{ l.unit }}</span>
              </label>
              <span class="cumul">Avant {{ qty(l.before) }} → <strong>{{ qty(l.after) }}</strong> sur {{ qty(l.contractQuantity) }}@if (l.onSite != null) { · accepté sur le chantier {{ qty(l.onSite) }} }
                @if (l.unnamed) { <br />{{ qty(l.unnamed) }} {{ l.unit }} acceptés sans dire qui les a faits : à vérifier. }
                @if (proofs(l); as t) { <br />{{ t }} }</span>
              <span class="amount">{{ money(l.periodAmount) }}</span>
            </li>
          }
        </ol>
        @for (n of preview()?.rock ?? []; track n) { <p class="hint"><hydra-icon name="info" /> {{ n }}</p> }
        @for (w of preview()?.warnings ?? []; track $index) { <p class="warn"><hydra-icon name="late" /> {{ w }}</p> }
        @if (tried()) { @for (e of preview()?.errors ?? []; track $index) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ e }}</p> } }
        @if (canValidate() && points().length) { <hydra-control-points title="Contrôles avant de valider" [points]="points()" [(reason)]="reason" /> }
        @if (draft(); as d) { <app-attachment-print [attachment]="d.id" /> <app-proof-sheet kind="ATTACHMENT" [paper]="d.id" [mark]="open()" /> }
        <hydra-field label="Note" for="at-note" [optional]="true" help="Où le métré a été pris, par qui.">
          <textarea #n id="at-note" class="hy-input" rows="2" maxlength="1000" [value]="note()" (input)="note.set(n.value); dirty.set(true)"></textarea>
        </hydra-field>
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer le brouillon" [busy]="busy()" (press)="save(false)" />
      @if (canValidate()) { <hydra-button foot icon="approve" [label]="draft()?.overBy ? 'Confirmer le dépassement' : 'Enregistrer et valider'" [busy]="busy()" [disabled]="!mayValidate()" why="Répondez aux points de contrôle au-dessus." (press)="save(true)" /> }
      @if (draft()) { <hydra-button foot kind="quiet" icon="remove" label="Abandonner le brouillon" [busy]="busy()" (press)="abandon()" /> }
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); align-items: start; }
    .period { display: grid; gap: 2px; padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-brand-soft); }
    .period span, .period small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .period strong { font-size: var(--hy-text-l); font-variant-numeric: tabular-nums; }
    .hint { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .changes { padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); }
    .changes ul { margin: var(--hy-1) 0 0; padding-inline-start: 20px; }
    .lines { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; }
    .lines li { display: grid; grid-template-columns: minmax(0, 1fr) 150px; gap: var(--hy-1) var(--hy-3); padding: var(--hy-2) var(--hy-3);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .lines li.over { border-color: var(--hy-wait); background: var(--hy-wait-soft); }
    .what { font-weight: 600; align-self: center; }
    .qty { display: flex; align-items: center; gap: var(--hy-1); }
    .num { text-align: end; font-variant-numeric: tabular-nums; }
    .unit { min-width: 28px; color: var(--hy-ink-2); }
    .cumul { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .amount { text-align: end; font-variant-numeric: tabular-nums; font-weight: 600; }
    .warn, .bad { display: flex; gap: var(--hy-2); align-items: flex-start; margin: 0; font-weight: 600; }
    .warn { color: var(--hy-wait); }
    .bad { color: var(--hy-bad); }
    .sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    hydra-button + hydra-button { margin-inline-start: var(--hy-2); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } .lines li { grid-template-columns: 1fr; } .amount { text-align: start; } }
  `,
})
export class AttachmentFormComponent {
  readonly done = output<string[]>();
  private readonly api = inject(SubcontractApi);
  private readonly msgs = inject(MessageService);
  private readonly ask = new Subject<{ id: string; lines: Qty[]; end: string }>();

  protected readonly open = signal(false);
  protected readonly detail = signal<Detail | null>(null);
  protected readonly draft = signal<Attachment | null>(null);
  protected readonly end = signal('');
  protected readonly note = signal('');
  protected readonly typed = signal<Partial<Record<string, string>>>({});
  protected readonly preview = signal<Preview | null>(null);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);
  protected readonly money = (v: number | null | undefined) => moneyText(v ?? 0) + ' TND';
  protected readonly qty = qtyText;
  protected readonly proofs = proofText;

  /** T459: the person writes the right total, and not the difference with a minus sign. */
  protected readonly asTotal = signal(false);
  protected readonly totals = signal<Partial<Record<string, string>>>({});
  protected readonly plain = typedQty;

  correct(paper: string): void {
    this.asTotal.set(true);
    if (paper && !this.note()) this.note.set(`Corrige l'attachement ${paper}`);
  }

  protected typeTotal(id: string, before: number, text: string): void {
    this.totals.update(t => ({ ...t, [id]: text }));
    const right = readNumber(text), change = right === null ? 0 : Math.round((right - before) * 10000) / 10000;
    this.type(id, change ? typedQty(change) : '');
  }

  protected readonly title = computed(() => {
    const d = this.detail(), n = this.draft()?.number ?? ((d?.lastNumber ?? d?.attachments.filter(a => a.status === 'VALIDATED').length ?? 0) + 1);
    return `Attachement n°${n}` + (this.draft() ? ' (brouillon)' : '');
  });
  protected readonly canValidate = computed(() => this.detail()?.rights.validate ?? false);
  protected readonly reason = signal('');
  protected readonly points = computed(() => this.preview()?.points ?? []);
  protected readonly mayValidate = computed(() => mayGoOn(this.points(), this.reason()));
  /** The server's lines, or the contract lines before its first answer. */
  protected readonly lines = computed(() => this.preview()?.lines ?? (this.detail()?.lines ?? []).map(l => ({
    contractLineId: l.id, designation: l.designation, unit: l.unit, unitPrice: l.unitPrice, contractQuantity: l.quantity, before: l.done, period: 0, after: l.done,
    periodAmount: 0, afterAmount: l.doneAmount, over: false, onSite: null as number | null, unnamed: null as number | null, proofs: 0, proved: 0 })));
  private readonly request = computed<Qty[]>(() => Object.entries(this.typed()).map(([id, t]) => ({ contractLineId: id, quantity: readNumber(t ?? '') ?? 0 }))
    .filter(q => q.quantity !== 0));

  constructor() {
    this.ask.pipe(debounceTime(300), switchMap(a => this.api.preview(a.id, a.lines, a.end).pipe(catchError(() => of(null)))), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe(p => { if (p) this.preview.set(p); });
  }

  /** A new attachement, or the open draft of the contract. */
  show(d: Detail, today: string): void {
    const draft = d.attachments.find(a => a.status === 'DRAFT') ?? null;
    this.detail.set(d);
    this.draft.set(draft);
    this.end.set(draft?.periodEnd ?? today);
    this.note.set(draft?.note ?? '');
    this.typed.set(Object.fromEntries((draft?.lines ?? []).map(q => [q.contractLineId, String(q.quantity).replace('.', ',')])));
    this.reason.set(draft?.overReason ?? '');
    this.asTotal.set(false);
    this.totals.set({});
    this.preview.set(null);
    this.tried.set(false);
    this.dirty.set(false);
    this.again();
    this.open.set(true);
  }

  protected type(id: string, text: string): void {
    this.typed.update(t => ({ ...t, [id]: text }));
    this.dirty.set(true);
    this.again();
  }

  /** T114: the last day of the period decides which work of the site counts. */
  protected setEnd(day: string): void {
    this.end.set(day);
    this.dirty.set(true);
    this.again();
  }

  protected readonly site = computed(() => this.lines().filter(l => siteTake(l) !== null));

  /** T114 (QT2): what the site accepted for this subcontractor, minus what is already validated. The person reads it again before saving. */
  protected takeSite(): void {
    this.typed.update(t => ({ ...t, ...Object.fromEntries(this.site().map(l => [l.contractLineId, typedQty(siteTake(l)!)])) }));
    this.dirty.set(true);
    this.again();
  }

  private again(): void {
    const d = this.detail();
    if (d) this.ask.next({ id: d.contract.id, lines: this.request(), end: this.end() });
  }

  protected save(validate: boolean): void {
    this.tried.set(true);
    const d = this.detail()!, draft = this.draft();
    if (!this.end()) { this.msgs.add({ severity: 'warn', summary: 'Date manquante', detail: 'Indiquez la fin de la période (jj/mm/aaaa).' }); return; }
    if (!this.request().length) { this.msgs.add({ severity: 'warn', summary: 'Rien à enregistrer', detail: 'Saisissez au moins une quantité.' }); return; }
    this.busy.set(true);
    const body = { periodEnd: this.end(), note: this.note().trim() || null, lines: this.request() };
    const fail = (e: unknown) => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Attachement non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); };
    const then = (id: string, version: number) => {
      if (!validate) { this.finish([]); return; }
      this.api.validate(id, version, this.reason().trim() || null).subscribe({ next: r => { if (r.waiting) this.msgs.add({ severity: 'warn', summary: 'Une deuxième personne doit confirmer', detail: 'Ce travail dépasse le contrat. Il ne compte pas et n\'est pas à payer avant son accord.', life: 10000 }); this.finish(r.waiting ? [] : r.warnings); }, error: fail });
    };
    // T442: nothing was changed: the second person confirms what the first one wrote, and does not become its author.
    if (draft && validate && !this.dirty()) then(draft.id, draft.version);
    else if (draft) this.api.changeAttachment(draft.id, { ...body, version: draft.version }).subscribe({ next: () => then(draft.id, draft.version + 1), error: fail });
    else this.api.open(d.contract.id, body).subscribe({ next: r => then(r.id, 0), error: fail });
  }

  protected abandon(): void {
    const draft = this.draft();
    if (!draft) return;
    this.busy.set(true);
    this.api.abandon(draft.id, draft.version).subscribe({
      next: () => this.finish([]),
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Impossible', detail: serverMessage(e, 'Réessayez.') }); },
    });
  }

  private finish(warnings: string[]): void {
    this.busy.set(false);
    this.dirty.set(false);
    this.open.set(false);
    this.done.emit(warnings);
  }

  protected readonly day = dateText;
}
