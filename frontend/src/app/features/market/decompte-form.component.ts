import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Subject, catchError, debounceTime, of, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { ControlPointsComponent, mayGoOn } from '@app/shared/control-points.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { siteTake } from '@app/shared/forms/site-take';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { proofText } from '@app/shared/proof/proof.api';
import { DecompteRow, Detail, MarketApi, Preview, Qty } from './market.api';
import { figureLines, qtyText, readNumber, typedQty } from './market-words';

/**
 * « Nouveau décompte » (spec MK1, MK4, MK5): the quantity of the period is typed per article, from the signed attachement. Before saving, the server
 * gives the cumul, what goes beyond the market and the lines A–J down to the net (DS-06). A draft counts nothing; « Émettre » freezes it.
 */
@Component({
  selector: 'app-decompte-form',
  imports: [ButtonComponent, ControlPointsComponent, DateInputComponent, FieldComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="title()" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <div class="two">
          <hydra-field label="Fin de la période" for="dc-end" help="Le dernier jour de l'attachement. Pas avant le décompte précédent.">
            <hydra-date-input inputId="dc-end" [value]="end()" (valueChange)="setEnd($event)" />
          </hydra-field>
          <hydra-field label="N° donné par le client" for="dc-ref" [optional]="true" help="S'il numérote autrement.">
            <input #r id="dc-ref" class="hy-input" maxlength="40" [value]="clientRef()" (input)="clientRef.set(r.value); dirty.set(true)" />
          </hydra-field>
        </div>
        <p class="hint">Saisissez la quantité <strong>de la période</strong>, comme sur l'attachement signé. Le cumul est calculé. Une erreur se corrige par une quantité négative.</p>
        @if (signed().length) { <div><hydra-button icon="document" label="Prendre les quantités du papier signé" (press)="takeSigned()" /></div> }
        @if (site().length) { <div><hydra-button icon="work" label="Prendre les quantités du chantier" (press)="takeSite()" /></div> }
        @if (preview()?.changes?.length) {
          <div class="changes"><strong>Changé depuis le papier précédent</strong><ul>@for (c of preview()!.changes; track $index) { <li>{{ c }}</li> }</ul></div>
        }
        <ol class="lines">
          @for (l of lines(); track l.key) {
            <li [class.over]="l.over">
              <span class="what">@if (l.articleNo) { <b>{{ l.articleNo }}</b> } {{ l.designation }}</span>
              <label class="qty">
                <span class="sr">Quantité de la période, {{ l.designation }}</span>
                <input class="hy-input num" inputmode="decimal" [value]="typed()[l.key] ?? ''" placeholder="0" (input)="type(l.key, $any($event.target).value)" />
                <span class="unit">{{ l.unit }}</span>
              </label>
              <span class="cumul">Avant {{ qty(l.before) }} → <strong>{{ qty(l.after) }}</strong> {{ l.gone ? '(plus dans le bordereau)' : 'sur ' + qty(l.marketQuantity) }}@if (l.onSite != null) { · accepté sur le chantier {{ qty(l.onSite) }} }
                @if (proofs(l); as t) { <br />{{ t }} }</span>
              <span class="amount">{{ money(l.periodAmount) }}</span>
            </li>
          }
        </ol>
        @for (n of preview()?.rock ?? []; track n) { <p class="hint"><hydra-icon name="info" /> {{ n }}</p> }
        @for (w of preview()?.warnings ?? []; track $index) { <p class="warn"><hydra-icon name="late" /> {{ w }}</p> }
        @if (tried()) { @for (e of preview()?.errors ?? []; track $index) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ e }}</p> } }
        @if (canIssue() && points().length) { <hydra-control-points title="Contrôles avant d'émettre" [points]="points()" [(reason)]="reason" /> }
        @if (preview(); as p) {
          <table class="calc" aria-label="Calcul du décompte">
            <tbody>
              @for (f of figures(); track f.letter) {
                <tr [class.strong]="f.strong"><th scope="row"><span class="letter">{{ f.letter }}</span> {{ f.minus ? '− ' : '' }}{{ f.label }}</th><td>{{ money(f.amount) }}</td></tr>
              }
            </tbody>
          </table>
        }
        <hydra-field label="Note" for="dc-note" [optional]="true" help="Attachement signé par qui, le combien.">
          <textarea #n id="dc-note" class="hy-input" rows="2" maxlength="1000" [value]="note()" (input)="note.set(n.value); dirty.set(true)"></textarea>
        </hydra-field>
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer le brouillon" [busy]="busy()" (press)="save(false)" />
      @if (canIssue()) { <hydra-button foot icon="send" label="Enregistrer et émettre" [busy]="busy()" [disabled]="!mayIssue()" why="Répondez aux points de contrôle au-dessus." (press)="save(true)" /> }
      @if (draft()) { <hydra-button foot kind="quiet" icon="remove" label="Abandonner le brouillon" [busy]="busy()" (press)="abandon()" /> }
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); align-items: start; }
    .hint { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .changes { padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); }
    .changes ul { margin: var(--hy-1) 0 0; padding-inline-start: 20px; }
    .lines { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; }
    .lines li { display: grid; grid-template-columns: minmax(0, 1fr) 150px; gap: var(--hy-1) var(--hy-3); padding: var(--hy-2) var(--hy-3);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .lines li.over { border-color: var(--hy-wait); background: var(--hy-wait-soft); }
    .what { font-weight: 600; align-self: center; }
    .what b { color: var(--hy-ink-2); margin-inline-end: var(--hy-1); }
    .qty { display: flex; align-items: center; gap: var(--hy-1); }
    .num { text-align: end; font-variant-numeric: tabular-nums; }
    .unit { min-width: 28px; color: var(--hy-ink-2); }
    .cumul { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .amount { text-align: end; font-variant-numeric: tabular-nums; font-weight: 600; }
    .warn, .bad { display: flex; gap: var(--hy-2); align-items: flex-start; margin: 0; font-weight: 600; }
    .warn { color: var(--hy-wait); }
    .bad { color: var(--hy-bad); }
    .calc { width: 100%; border-collapse: collapse; }
    .calc th, .calc td { padding: var(--hy-1) var(--hy-3); border-bottom: 1px solid var(--hy-line); text-align: start; font-weight: 400; }
    .calc td { text-align: end; white-space: nowrap; font-variant-numeric: tabular-nums; }
    .calc tr.strong th, .calc tr.strong td { font-weight: 700; background: var(--hy-ground); }
    .letter { display: inline-block; width: 18px; color: var(--hy-ink-2); }
    .sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    hydra-button + hydra-button { margin-inline-start: var(--hy-2); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } .lines li { grid-template-columns: 1fr; } .amount { text-align: start; } }
  `,
})
export class DecompteFormComponent {
  readonly done = output<string[]>();
  private readonly api = inject(MarketApi);
  private readonly msgs = inject(MessageService);
  private readonly ask = new Subject<{ id: string; lines: Qty[]; end: string }>();

  protected readonly open = signal(false);
  protected readonly detail = signal<Detail | null>(null);
  protected readonly draft = signal<DecompteRow | null>(null);
  protected readonly end = signal('');
  protected readonly clientRef = signal('');
  protected readonly note = signal('');
  protected readonly typed = signal<Partial<Record<string, string>>>({});
  protected readonly preview = signal<Preview | null>(null);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);
  protected readonly money = (v: number | null | undefined) => moneyText(v ?? 0) + ' TND';
  protected readonly qty = qtyText;
  protected readonly proofs = proofText;

  protected readonly title = computed(() => {
    const d = this.detail(), n = this.draft()?.number ?? (Math.max(0, ...(d?.decomptes ?? []).filter(x => x.status === 'ISSUED').map(x => x.number)) + 1);
    return `Décompte n°${n}` + (this.draft() ? ' (brouillon)' : '');
  });
  protected readonly canIssue = computed(() => this.detail()?.rights.issue ?? false);
  protected readonly reason = signal('');
  /** The cumul of the paper signed for this draft (PF5). */
  protected readonly signed = signal<readonly Qty[]>([]);
  protected readonly points = computed(() => this.preview()?.points ?? []);
  protected readonly mayIssue = computed(() => mayGoOn(this.points(), this.reason()));
  protected readonly figures = computed(() => { const p = this.preview(); return p ? figureLines(p.figures) : []; });
  /** The server's lines, or the market lines before its first answer. */
  protected readonly lines = computed(() => this.preview()?.lines ?? (this.detail()?.lines ?? []).map(l => ({
    key: l.key, articleNo: l.articleNo, designation: l.designation, unit: l.unit, unitPrice: l.unitPrice, marketQuantity: l.quantity, before: l.done, period: 0,
    after: l.done, periodAmount: 0, afterAmount: l.doneAmount, over: false, gone: l.gone, onSite: null as number | null, proofs: 0, proved: 0 })));
  private readonly request = computed<Qty[]>(() => Object.entries(this.typed()).map(([key, t]) => ({ key, quantity: readNumber(t ?? '') ?? 0 }))
    .filter(q => q.quantity !== 0 && !Number.isNaN(q.quantity)));

  constructor() {
    this.ask.pipe(debounceTime(300), switchMap(a => this.api.preview(a.id, a.lines, a.end).pipe(catchError(() => of(null)))), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe(p => { if (p) this.preview.set(p); });
  }

  /** A new décompte, or the open draft of the market. */
  show(d: Detail, today: string, signed: readonly Qty[] = []): void {
    const draft = d.decomptes.find(x => x.status === 'DRAFT') ?? null;
    this.detail.set(d);
    this.draft.set(draft);
    this.end.set(draft?.periodEnd ?? today);
    this.clientRef.set(draft?.clientRef ?? '');
    this.note.set(draft?.note ?? '');
    this.typed.set(Object.fromEntries((d.draft ?? []).map(q => [q.key, String(q.quantity).replace('.', ',')])));
    this.signed.set(signed);
    this.reason.set('');
    this.preview.set(null);
    this.tried.set(false);
    this.dirty.set(false);
    this.ask.next({ id: d.market.id, lines: this.request(), end: this.end() });
    this.open.set(true);
  }

  /** T85 (TX5): the last day of the period decides the rates, so the figures come back with it. */
  protected setEnd(day: string): void {
    this.end.set(day);
    this.dirty.set(true);
    const d = this.detail();
    if (d) this.ask.next({ id: d.market.id, lines: this.request(), end: day });
  }

  protected type(key: string, text: string): void {
    this.typed.update(t => ({ ...t, [key]: text }));
    this.dirty.set(true);
    this.ask.next({ id: this.detail()!.market.id, lines: this.request(), end: this.end() });
  }

  /** PF5: the quantity of the period = the signed cumul minus what is already billed. An article the paper does not name keeps what is typed. */
  protected takeSigned(): void {
    const before = new Map(this.lines().map(l => [l.key, l.before]));
    this.typed.update(t => ({ ...t, ...Object.fromEntries(this.signed().map(q => [q.key, typedQty(q.quantity - (before.get(q.key) ?? 0))])) }));
    this.dirty.set(true);
    this.ask.next({ id: this.detail()!.market.id, lines: this.request(), end: this.end() });
  }

  /** T114: the articles where the site accepted more than what is billed, until the last day of the period. */
  protected readonly site = computed(() => this.lines().filter(l => siteTake(l) !== null));

  /** T114 (QT1): proposed, then read again by the person; a line the site says nothing about keeps what is typed. */
  protected takeSite(): void {
    this.typed.update(t => ({ ...t, ...Object.fromEntries(this.site().map(l => [l.key, typedQty(siteTake(l)!)])) }));
    this.dirty.set(true);
    this.ask.next({ id: this.detail()!.market.id, lines: this.request(), end: this.end() });
  }

  protected save(issue: boolean): void {
    this.tried.set(true);
    const d = this.detail()!, draft = this.draft();
    if (!this.end()) { this.msgs.add({ severity: 'warn', summary: 'Date manquante', detail: 'Indiquez la fin de la période (jj/mm/aaaa).' }); return; }
    if (!this.request().length) { this.msgs.add({ severity: 'warn', summary: 'Rien à enregistrer', detail: 'Saisissez au moins une quantité.' }); return; }
    this.busy.set(true);
    const body = { periodEnd: this.end(), clientRef: this.clientRef().trim() || null, note: this.note().trim() || null, lines: this.request() };
    const fail = (e: unknown) => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Décompte non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); };
    const then = (id: string, version: number) => {
      if (!issue) { this.finish([]); return; }
      this.api.issue(id, version, this.reason().trim() || null).subscribe({ next: r => this.finish(r.warnings), error: fail });
    };
    if (draft) this.api.changeDecompte(draft.id, { ...body, version: draft.version }).subscribe({ next: () => then(draft.id, draft.version + 1), error: fail });
    else this.api.open(d.market.id, { ...body, version: null }).subscribe({ next: r => then(r.id, 0), error: fail });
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
}
