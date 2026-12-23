import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { LineRow, LinesEditorComponent, lineRequests } from './lines-editor.component';
import { Article, ContractLine, Detail, SubcontractApi } from './subcontract.api';
import { lineErrors, qtyText, readNumber } from './subcontract-words';

/** One existing line with what the avenant does to it, calculated as the person types. */
interface Move { line: ContractLine; typed: string; delta: number | null; after: number; belowDone: boolean; amount: number }

/**
 * « Avenant » (spec ST13): once an attachement is validated, the contract changes only here. A quantity moved on a line (plus or minus,
 * never below what is validated) and new lines; the price of a line never changes (a new price is a new line). Final once saved.
 */
@Component({
  selector: 'app-amendment-form',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, IconComponent, LinesEditorComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="'Avenant n°' + number()" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <div class="two">
          <hydra-field label="Signé le" for="am-date" [error]="tried() && !signedOn() ? 'Indiquez la date de l\\'avenant.' : null">
            <hydra-date-input inputId="am-date" [value]="signedOn()" (valueChange)="signedOn.set($event); dirty.set(true)" />
          </hydra-field>
          <div class="change" [class.minus]="change() < 0">
            <span>Le contrat passe de</span>
            <strong>{{ money(before()) }} → {{ money(before() + change()) }}</strong>
            <small>{{ change() >= 0 ? '+' : '−' }}{{ money(abs(change())) }} {{ basis() }}</small>
          </div>
        </div>
        <hydra-field label="Objet" for="am-object" [error]="tried() && object().trim().length < 2 ? 'Dites l\\'objet de l\\'avenant.' : null"
                     help="Par exemple : « Extension du réseau vers le douar », « Ajout de 4 regards ».">
          <input #o id="am-object" class="hy-input" maxlength="300" [value]="object()" (input)="object.set(o.value); dirty.set(true)" />
        </hydra-field>

        <h3>Quantités des lignes du contrat</h3>
        <p class="hint">Tapez ce que l'avenant <strong>ajoute</strong> (ou retire, avec un moins). Le prix d'une ligne ne change pas : un nouveau prix est une nouvelle ligne.</p>
        <ol class="moves">
          @for (m of moves(); track m.line.id) {
            <li [class.bad]="m.belowDone" [class.moved]="m.delta">
              <span class="what">{{ m.line.code ? m.line.code + ' — ' : '' }}{{ m.line.designation }}</span>
              <label class="qty">
                <span class="sr">Quantité ajoutée ou retirée, {{ m.line.designation }}</span>
                <input class="hy-input num" inputmode="decimal" placeholder="0" [value]="m.typed" (input)="type(m.line.id, $any($event.target).value)" />
                <span class="unit">{{ m.line.unit }}</span>
              </label>
              <span class="cumul">Contrat {{ qty(m.line.quantity) }} → <strong>{{ qty(m.after) }}</strong> · validé {{ qty(m.line.done) }}</span>
              <span class="amount">{{ m.delta ? (m.amount >= 0 ? '+' : '−') + money(abs(m.amount)) : '' }}</span>
              @if (m.belowDone) { <p class="err" role="alert"><hydra-icon name="refused" /> Moins que le cumul validé ({{ qty(m.line.done) }} {{ m.line.unit }}).</p> }
            </li>
          }
        </ol>

        <h3>Nouvelles lignes</h3>
        <app-lines-editor [rows]="added()" (rowsChange)="added.set($event); dirty.set(true)" [errors]="addedErrors()" [first]="(detail()?.lines?.length ?? 0) + 1"
                          [min]="0" addLabel="Ajouter une nouvelle ligne" [articles]="articles()" />
        @if (tried() && empty()) { <p class="err" role="alert"><hydra-icon name="refused" /> Un avenant change au moins une quantité ou ajoute une ligne.</p> }
        <p class="hint">Un avenant enregistré ne se modifie plus : une erreur se corrige par l'avenant suivant.</p>
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer l'avenant" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); align-items: start; }
    .change { display: grid; gap: 2px; padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-brand-soft); }
    .change span, .change small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .change strong { font-size: var(--hy-text-l); font-variant-numeric: tabular-nums; }
    h3 { margin: var(--hy-2) 0 0; font-size: var(--hy-text); }
    .hint { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .moves { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; }
    .moves li { display: grid; grid-template-columns: minmax(0, 1fr) 160px; gap: var(--hy-1) var(--hy-3); padding: var(--hy-2) var(--hy-3);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .moves li.moved { border-color: var(--hy-brand); }
    .moves li.bad { border-color: var(--hy-bad); background: var(--hy-bad-soft); }
    .what { font-weight: 600; align-self: center; }
    .qty { display: flex; align-items: center; gap: var(--hy-1); }
    .num { text-align: end; font-variant-numeric: tabular-nums; }
    .unit { min-width: 28px; color: var(--hy-ink-2); }
    .cumul { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .amount { text-align: end; font-variant-numeric: tabular-nums; font-weight: 600; }
    .err { grid-column: 1 / -1; display: flex; gap: var(--hy-2); margin: 0; color: var(--hy-bad); font-weight: 600; }
    .sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } .moves li { grid-template-columns: 1fr; } .amount { text-align: start; } }
  `,
})
export class AmendmentFormComponent {
  readonly saved = output<void>();
  private readonly api = inject(SubcontractApi);
  private readonly msgs = inject(MessageService);

  protected readonly open = signal(false);
  protected readonly detail = signal<Detail | null>(null);
  protected readonly signedOn = signal('');
  protected readonly object = signal('');
  protected readonly typed = signal<Partial<Record<string, string>>>({});
  protected readonly added = signal<LineRow[]>([]);
  protected readonly articles = signal<Article[]>([]);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);

  protected readonly number = computed(() => (this.detail()?.amendments.reduce((n, a) => Math.max(n, a.number), 0) ?? 0) + 1);
  protected readonly basis = computed(() => this.detail()?.contract.priceBasis ?? 'TTC');
  protected readonly before = computed(() => (this.detail()?.lines ?? []).reduce((n, l) => n + l.amount, 0));
  protected readonly moves = computed<Move[]>(() => (this.detail()?.lines ?? []).map(line => {
    const typed = this.typed()[line.id] ?? '';
    const delta = readNumber(typed);
    const after = line.quantity + (delta ?? 0);
    return { line, typed, delta: delta || null, after, belowDone: after < line.done || after <= 0, amount: Math.round((delta ?? 0) * line.unitPrice * 1000) / 1000 };
  }));
  private readonly newLines = computed(() => lineRequests(this.added()));
  protected readonly addedErrors = computed(() => (this.tried() ? lineErrors(this.newLines()) : {}));
  /** Change of the contract amount, in its basis. */
  protected readonly change = computed(() => this.moves().reduce((n, m) => n + m.amount, 0)
    + this.newLines().reduce((n, l) => n + Math.round((l.quantity ?? 0) * (l.unitPrice ?? 0) * 1000) / 1000, 0));
  protected readonly empty = computed(() => !this.moves().some(m => m.delta) && !this.added().length);

  show(d: Detail, today: string): void {
    this.detail.set(d);
    this.signedOn.set(today);
    this.object.set('');
    this.typed.set({});
    this.added.set([]);
    this.articles.set([]);
    this.api.articles(d.contract.projectId).subscribe({ next: a => this.articles.set(a ?? []), error: () => undefined });
    this.tried.set(false);
    this.dirty.set(false);
    this.open.set(true);
  }

  protected type(id: string, text: string): void {
    this.typed.update(t => ({ ...t, [id]: text }));
    this.dirty.set(true);
  }

  protected save(): void {
    this.tried.set(true);
    const d = this.detail();
    if (!d || !this.signedOn() || this.object().trim().length < 2 || this.empty() || this.moves().some(m => m.belowDone)
        || Object.keys(lineErrors(this.newLines())).length) {
      this.msgs.add({ severity: 'warn', summary: 'Avenant incomplet', detail: 'Complétez les champs en rouge.' });
      return;
    }
    this.busy.set(true);
    this.api.amend(d.contract.id, {
      signedOn: this.signedOn(), object: this.object().trim(), version: d.contract.version, lines: this.newLines(),
      deltas: this.moves().filter(m => m.delta).map(m => ({ contractLineId: m.line.id, quantity: m.delta! })),
    }).subscribe({
      next: () => {
        this.busy.set(false);
        this.dirty.set(false);
        this.open.set(false);
        this.msgs.add({ severity: 'success', summary: `Avenant n°${this.number()} enregistré`, detail: 'Le contrat et le compte sont à jour.' });
        this.saved.emit();
      },
      error: e => {
        this.busy.set(false);
        this.msgs.add({ severity: 'error', summary: 'Avenant non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 });
      },
    });
  }

  protected money(v: number | null | undefined): string { return moneyText(v ?? 0); }
  protected qty(v: number): string { return qtyText(v); }
  protected abs(v: number): number { return Math.abs(v); }
}
