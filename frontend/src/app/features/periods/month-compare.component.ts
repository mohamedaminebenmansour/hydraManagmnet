import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { moneyText } from '@app/shared/ui/money.component';
import { StatusComponent } from '@app/shared/ui/status.component';

export type CompareKind = 'POT_IN' | 'POT_OUT' | 'POT_END' | 'SITE_OUT';
export interface CompareLine {
  kind: CompareKind; refId: string; name: string; hydra: number; excel: number | null; gap: number | null; cause: string | null; state: 'EMPTY' | 'SAME' | 'NAMED' | 'OPEN';
}
export interface MonthComparePage { lines: CompareLine[]; typed: number; open: number; causes: { cause: string; times: number }[] }

const KINDS: Record<CompareKind, string> = { POT_IN: 'Entrées', POT_OUT: 'Sorties', POT_END: 'Solde fin', SITE_OUT: 'Payé pour ce chantier' };
/** Words proposed; the company writes its own, and they come back in the list. */
const CAUSES = ['Oublié dans HYDRA', 'Oublié dans l\'Excel', 'Compté deux fois', 'Pas le même mois', 'Pas la même caisse ou le même chantier', 'Erreur de frappe', 'Annulé puis refait'];

export function compareSentence(p: MonthComparePage): string {
  if (!p.typed) return 'Tapez les totaux de votre Excel : HYDRA montre les écarts.';
  const typed = `${p.typed} ${p.typed > 1 ? 'totaux comparés' : 'total comparé'}`;
  return p.open ? `${typed} : ${p.open} ${p.open > 1 ? 'écarts sans nom' : 'écart sans nom'}.` : `${typed} : pas d'écart sans nom.`;
}

/** T160 (docs/modules/period/vrai-mois.md): the first months are kept in HYDRA and in the Excel; each difference gets a name. */
@Component({
  selector: 'app-month-compare',
  imports: [ButtonComponent, MoneyInputComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (page(); as p) {
      @if (p.lines.length) {
        <h2>HYDRA et votre Excel</h2>
        @if (!open() && !p.typed) {
          <p class="hint">Pour les premiers mois : comparez avec le fichier de votre bureau avant de l'abandonner.</p>
          <div><hydra-button icon="compare" label="Comparer avec mon Excel" (press)="open.set(true)" /></div>
        } @else {
          <p class="say" [class.wait]="p.open" [class.ok]="p.typed && !p.open">{{ sentence() }}</p>
          <datalist id="mc-causes">@for (c of causes(); track c) { <option [value]="c"></option> }</datalist>
          @for (g of groups(); track g.id) {
            <section [attr.aria-label]="g.name">
              <h3>{{ g.name }}</h3>
              @for (l of g.lines; track l.kind) {
                @let gap = gapOf(l);
                <div class="line">
                  <span class="what">{{ kinds[l.kind] }}<small>HYDRA : {{ money(l.hydra) }}</small></span>
                  <label class="excel"><span class="sr">Votre Excel, {{ g.name }}, {{ kinds[l.kind] }}</span><hydra-money-input [inputId]="'mc-' + l.kind + l.refId" placeholder="Votre Excel" [value]="excelOf(l)" (valueChange)="type(l, $event)" /></label>
                  <span class="gap">@if (gap === null) { } @else if (gap === 0) { <hydra-status tone="ok" label="Pareil" /> } @else { <b>{{ gap > 0 ? '+' : '−' }}{{ money(abs(gap)) }}</b> }</span>
                  @if (gap) {
                    <label class="cause"><span class="sr">Nom de l'écart</span>
                      <input #c class="hy-input" list="mc-causes" maxlength="120" placeholder="D'où vient l'écart ?" [value]="causeOf(l)" (input)="name(l, c.value)" /></label>
                    @if (l.state === 'OPEN' && l.cause && !changes().has(key(l))) { <small class="old">Le chiffre de HYDRA a changé depuis : vérifiez ce nom, puis enregistrez.</small> }
                  }
                </div>
              }
            </section>
          }
          <p class="hint">Écart = votre Excel moins HYDRA. Rien n'est corrigé tout seul : corrigez l'opération, l'écart disparaît.</p>
          @if (p.causes.length) {
            <section class="top"><h3>Ce qui revient le plus souvent</h3><p class="hint">Tous les mois ensemble. À corriger dans cet ordre.</p>
              <ol>@for (c of p.causes; track c.cause) { <li>{{ c.cause }} <b>{{ c.times }}</b></li> }</ol></section>
          }
          <div class="save"><hydra-button kind="main" icon="ok" label="Enregistrer la comparaison" [busy]="busy()" [disabled]="!toSend().length" why="Écrivez au moins un chiffre de votre Excel." (press)="save()" /></div>
        }
      }
    }
  `,
  styles: `
    h2 { margin: var(--hy-4) 0 0; font-size: var(--hy-text); }
    h3 { margin: 0; font-size: var(--hy-text-m); }
    p { margin: var(--hy-1) 0 var(--hy-2); }
    .hint, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    small { display: block; }
    .say { font-weight: 600; }
    .wait, .old { color: var(--hy-wait); }
    .ok { color: var(--hy-ok); }
    section { margin-bottom: var(--hy-3); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    .line { display: grid; grid-template-columns: minmax(150px, 1fr) 170px 140px minmax(180px, 1.4fr); gap: var(--hy-1) var(--hy-3); align-items: center; padding: var(--hy-2) 0; }
    .line + .line { border-top: 1px solid var(--hy-line); }
    .gap { text-align: end; font-variant-numeric: tabular-nums; white-space: nowrap; }
    .old { grid-column: 1 / -1; }
    .sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    .excel, .cause { position: relative; min-width: 0; }
    .cause input { width: 100%; }
    ol { margin: 0; padding-inline-start: var(--hy-5); }
    @media (max-width: 760px) { .line { grid-template-columns: minmax(0, 1fr) 150px; } .gap { grid-column: 1; text-align: start; } .cause { grid-column: 1 / -1; } }
  `,
})
export class MonthCompareComponent {
  readonly month = input.required<string>();
  readonly saved = output<void>();
  private readonly http = inject(HttpClient);
  private readonly msgs = inject(MessageService);
  protected readonly page = signal<MonthComparePage | null>(null);
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly changes = signal(new Map<string, { excel: number | null; cause: string }>());
  protected readonly kinds = KINDS;
  protected readonly money = moneyText;
  protected readonly abs = Math.abs;
  protected readonly sentence = computed(() => this.page() ? compareSentence(this.page()!) : '');
  protected readonly causes = computed(() => [...new Set([...(this.page()?.causes ?? []).map(c => c.cause), ...CAUSES])]);
  protected readonly groups = computed(() => {
    const out: { id: string; name: string; lines: CompareLine[] }[] = [];
    for (const l of this.page()?.lines ?? []) {
      const last = out.at(-1);
      if (last?.id === l.refId) last.lines.push(l); else out.push({ id: l.refId, name: l.name, lines: [l] });
    }
    return out;
  });
  protected readonly toSend = computed(() => (this.page()?.lines ?? []).filter(l => this.changes().has(this.key(l)))
    .map(l => { const c = this.changes().get(this.key(l))!; return { kind: l.kind, refId: l.refId, excel: c.excel, cause: c.cause.trim() || null }; }));

  constructor() {
    effect(() => { this.http.get<MonthComparePage>('/api/periods/compare', { params: { month: this.month() } }).subscribe({ next: p => this.page.set(p), error: () => this.page.set(null) }); });
  }

  protected key(l: CompareLine): string { return l.kind + l.refId; }
  protected excelOf(l: CompareLine): number | null { const c = this.changes().get(this.key(l)); return c ? c.excel : l.excel; }
  protected causeOf(l: CompareLine): string { return this.changes().get(this.key(l))?.cause ?? l.cause ?? ''; }
  /** Thousandths, so that 0.1 + 0.2 never makes a false difference. */
  protected gapOf(l: CompareLine): number | null { const e = this.excelOf(l); return e === null ? null : (Math.round(e * 1000) - Math.round(l.hydra * 1000)) / 1000; }
  protected type(l: CompareLine, excel: number | null): void { if (excel !== this.excelOf(l)) this.change(l, { excel, cause: this.causeOf(l) }); }
  protected name(l: CompareLine, cause: string): void { this.change(l, { excel: this.excelOf(l), cause }); }
  private change(l: CompareLine, v: { excel: number | null; cause: string }): void { this.changes.update(m => new Map(m).set(this.key(l), v)); }

  protected save(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.http.put<MonthComparePage>('/api/periods/compare', { month: this.month(), lines: this.toSend() }).subscribe({
      next: p => { this.busy.set(false); this.changes.set(new Map()); this.page.set(p); this.msgs.add({ severity: 'success', summary: 'Comparaison enregistrée', detail: compareSentence(p) }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Pas enregistré', detail: serverMessage(e, 'Réessayez.') }); },
    });
  }
}
