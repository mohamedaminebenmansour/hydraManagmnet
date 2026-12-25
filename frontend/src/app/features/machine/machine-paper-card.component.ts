import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { serverMessage } from '@app/core/services/bank.service';
import { todayInTunis } from '@app/features/field/site-day-words';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { MachineApi, PaperCard, PaperKind, PaperLine, PaperWhat, WHAT, hoursLine } from './machine.api';

interface Draft { machineId: string; what: PaperWhat; hours: string; from: string; to: string; amount: number | null }

/** « 60 », « 7,5 » → a number; empty → null; anything else → NaN. */
function read(text: string): number | null { const t = text.replace(/\s/g, '').replace(',', '.'); return t ? Number(t) : null; }

/** T171 (EN6, EN8) « Quel engin ? » on an invoice or a cash payment: the machine, what for, and the hours of the renter against ours. */
@Component({
  selector: 'app-machine-paper-card',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, IconComponent, MoneyInputComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (card(); as c) {
      @if (c.lines.length || (c.canWrite && c.machines.length)) {
        <section aria-label="Engin"><h2>Engin</h2>
          @if (!editing()) {
            @if (c.lines.length) {
              <ul>
                @for (l of c.lines; track l.machineId) {
                  <li [class.gap]="(l.gap ?? 0) > 0"><strong>{{ l.name }} · {{ what[l.what] }}{{ l.amount === null ? '' : ' · ' + money(l.amount) + ' HT' }}</strong>
                    @if (l.hours !== null) { <span><hydra-icon [name]="(l.gap ?? 0) > 0 ? 'late' : 'ok'" /> {{ hours(l) }}</span> }</li>
                }
              </ul>
            } @else if (hired()) { <p>Ce fournisseur vous loue {{ hired() }}. Dites quel engin est sur ce papier, et combien d'heures.</p> }
            @else { <p>Une pièce, une réparation, du carburant ou une location ? Dites pour quel engin.</p> }
            @if (c.canWrite) { <hydra-button kind="quiet" [icon]="c.lines.length ? 'sign' : 'add'" [label]="c.lines.length ? 'Changer' : 'Dire quel engin'" (press)="open(c)" /> }
          } @else {
            @for (d of drafts(); track $index; let i = $index) {
              <div class="one">
                <hydra-field label="Engin" [for]="'mp-m' + i"><select #m [id]="'mp-m' + i" class="hy-input" (change)="set(i, { machineId: m.value })"><option value="" [selected]="!d.machineId">Choisir</option>
                  @for (x of c.machines; track x.id) { <option [value]="x.id" [selected]="x.id === d.machineId">{{ x.name }}</option> }</select></hydra-field>
                <hydra-field label="Pour" [for]="'mp-w' + i"><select #w [id]="'mp-w' + i" class="hy-input" (change)="set(i, { what: $any(w.value) })">
                  @for (k of kinds; track k) { <option [value]="k" [selected]="k === d.what">{{ what[k] }}</option> }</select></hydra-field>
                @if (kind() === 'FACTURE' && d.what === 'RENT') {
                  <hydra-field label="Heures sur la facture" [for]="'mp-h' + i"><input #h [id]="'mp-h' + i" class="hy-input" inputmode="decimal" autocomplete="off" [readOnly]="c.frozen" [value]="d.hours" (input)="set(i, { hours: h.value })" /></hydra-field>
                  <hydra-field label="Du" [for]="'mp-f' + i"><hydra-date-input [inputId]="'mp-f' + i" [value]="d.from" (valueChange)="set(i, { from: $event })" /></hydra-field>
                  <hydra-field label="Au" [for]="'mp-t' + i"><hydra-date-input [inputId]="'mp-t' + i" [value]="d.to" (valueChange)="set(i, { to: $event })" /></hydra-field>
                }
                @if (drafts().length > 1) { <hydra-field label="Sa part, hors taxe" [for]="'mp-a' + i"><hydra-money-input [inputId]="'mp-a' + i" [value]="d.amount" (valueChange)="set(i, { amount: $event })" /></hydra-field> }
                <hydra-button class="out" kind="quiet" icon="close" label="Retirer" (press)="drop(i)" />
              </div>
            }
            <hydra-button kind="quiet" icon="add" [label]="drafts().length ? 'Un autre engin' : 'Ajouter un engin'" (press)="more()" />
            @if (c.frozen) { <p>La facture est validée : les heures ne changent plus.</p> }
            @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
            <div class="bar"><hydra-button label="Ne rien changer" (press)="editing.set(false)" /><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save()" /></div>
          }
        </section>
      }
    }
  `,
  styles: `
    section { display: grid; grid-template-columns: minmax(0, 1fr); justify-items: start; gap: var(--hy-3); padding: var(--hy-4) var(--hy-5); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2, p, ul { margin: 0; padding: 0; }
    h2 { font-size: var(--hy-text-l); }
    p { color: var(--hy-ink-2); }
    ul { display: grid; gap: var(--hy-3); list-style: none; }
    li { display: grid; gap: var(--hy-1); }
    li span { display: flex; gap: var(--hy-2); }
    .gap span { color: var(--hy-wait); font-weight: 600; }
    .one { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); align-items: end; gap: var(--hy-3); width: 100%; padding-bottom: var(--hy-3); border-bottom: 1px solid var(--hy-line); }
    .out { justify-self: start; }
    .bad { display: flex; gap: var(--hy-2); color: var(--hy-bad); font-weight: 600; }
    .bar { display: flex; flex-wrap: wrap; gap: var(--hy-3); }
    @media (max-width: 640px) { section { padding: var(--hy-4); } }
  `,
})
export class MachinePaperCardComponent {
  readonly kind = input.required<PaperKind>();
  readonly docId = input.required<string>();
  /** The day of the paper: the month before it is proposed for the hours. */
  readonly day = input<string | null | undefined>(null);
  readonly version = input<unknown>();
  readonly changed = output<void>();
  private readonly api = inject(MachineApi);
  protected readonly card = signal<PaperCard | null>(null);
  protected readonly drafts = signal<Draft[]>([]);
  protected readonly editing = signal(false);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly what = WHAT;
  protected readonly kinds = Object.keys(WHAT) as PaperWhat[];
  protected readonly money = moneyText;
  protected readonly hours = hoursLine;
  protected readonly hired = computed(() => this.card()?.machines.filter(m => m.hiredHere).map(m => m.name).join(', ') ?? '');

  constructor() {
    effect(() => {
      const kind = this.kind(), id = this.docId();
      this.version();
      untracked(() => { if (!this.editing()) this.api.paper(kind, id).subscribe({ next: c => { if (this.docId() === id) this.card.set(c); }, error: () => this.card.set(null) }); });
    });
  }

  protected open(c: PaperCard): void {
    this.problem.set('');
    this.drafts.set(c.lines.map(l => ({ machineId: l.machineId, what: l.what, hours: l.hours === null ? '' : String(l.hours).replace('.', ','), from: l.from ?? '', to: l.to ?? '', amount: l.amount })));
    if (!c.lines.length) {
      const hired = c.machines.filter(m => m.hiredHere);
      if (hired.length) hired.forEach(m => this.more(m.id)); else this.more();
    }
    this.editing.set(true);
  }

  protected more(machineId = ''): void {
    const [y, m] = (this.day() || todayInTunis()).split('-').map(Number), hired = this.card()?.machines.some(x => x.id === machineId && x.hiredHere);
    // A renter bills the month that ends with the date of the paper.
    this.drafts.update(l => [...l, { machineId, what: hired ? 'RENT' : 'REPAIR', hours: '', from: `${y}-${String(m).padStart(2, '0')}-01`, to: this.day()?.slice(0, 10) || todayInTunis(), amount: null }]);
  }
  protected set(i: number, change: Partial<Draft>): void { this.drafts.update(l => l.map((d, n) => n === i ? { ...d, ...change } : d)); }
  protected drop(i: number): void { this.drafts.update(l => l.filter((_, n) => n !== i)); }

  protected save(): void {
    const several = this.drafts().length > 1;
    const lines: PaperLine[] = this.drafts().map(d => {
      const hours = this.kind() === 'FACTURE' && d.what === 'RENT' ? read(d.hours) : null;
      return { machineId: d.machineId, what: d.what, hours, from: hours === null ? null : d.from || null, to: hours === null ? null : d.to || null, amount: several ? d.amount : null };
    });
    const wrong = lines.some(l => !l.machineId) ? 'Choisissez l\'engin, ou retirez la ligne.' : lines.some(l => l.hours !== null && !(l.hours > 0)) ? 'Les heures sont un nombre, par exemple 60 ou 7,5.'
      : lines.some(l => l.hours !== null && (!l.from || !l.to)) ? 'Dites du quel jour au quel jour.' : several && lines.some(l => !l.amount) ? 'Dites la part de chaque engin.' : '';
    this.problem.set(wrong);
    if (wrong || this.busy()) return;
    this.busy.set(true);
    this.api.name(this.kind(), this.docId(), lines).subscribe({
      next: c => { this.busy.set(false); this.card.set(c); this.editing.set(false); this.changed.emit(); },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Pas enregistré. Réessayez.')); },
    });
  }
}
