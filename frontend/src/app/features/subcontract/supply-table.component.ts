import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { PickComponent } from '@app/shared/forms/pick.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { SUPPLY_FROM, SUPPLY_KINDS, SUPPLY_WHO, SupplyApi, SupplyKind, SupplyModel, SupplyPage, SupplyPlace, SupplyTerm, SupplyWho } from './supply.api';
import { readNumber } from './subcontract-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

interface Row { kind: SupplyKind; itemId: string | null; label: string; who: SupplyWho; price: string; unit: string }
type Level = 'contract' | 'site' | 'company';

/** T165 (QA-1 to QA-6) « Qui apporte quoi »: six lines, four ready tables, and an article apart when its price is agreed. The same table for the contract, the chantier and the company. */
@Component({
  selector: 'app-supply-table',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, IconComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Qui apporte quoi</h2>
    @if (failed()) { <hydra-error text="Impossible de lire qui apporte quoi." (retry)="load()" /> }
    @else if (page(); as p) {
      @if (p.canSite || p.canCompany) {
        <div class="levels" role="group" aria-label="Pour qui est ce tableau">
          @for (l of levels(); track l.code) { <button type="button" [attr.aria-pressed]="level() === l.code" (click)="turn(l.code)">{{ l.label }}</button> }
        </div>
      }
      <p class="hint">{{ sentence() }}</p>
      @if (p.canEdit) {
        <div class="models" role="group" aria-label="Tableaux prêts">
          @for (m of p.models; track m.code) { <button type="button" (click)="use(m)"><strong>{{ m.label }}</strong> <span>{{ m.hint }}</span></button> }
        </div>
      }
      @if (p.canEdit || p.from) {
        <ul>
          @for (r of rows(); track r.kind + r.itemId; let i = $index) {
            <li [class.item]="r.itemId">
              <span class="what"><hydra-icon [name]="icon(r.kind)" /> {{ r.label }}</span>
              @if (p.canEdit) {
                <select class="hy-input" [attr.aria-label]="'Qui apporte : ' + r.label" (change)="patch(i, { who: $any($event.target).value })">
                  @for (w of who; track w.value) { <option [value]="w.value" [selected]="w.value === r.who">{{ w.label }}</option> }
                </select>
                @if (priced(r)) {
                  <span class="price">
                    <input class="hy-input" inputmode="decimal" placeholder="Prix" [attr.aria-label]="'Prix convenu : ' + r.label" [value]="r.price" (input)="patch(i, { price: $any($event.target).value })" />
                    TND par
                    @if (r.itemId) { {{ r.unit }} } @else { <input class="hy-input unit" maxlength="12" [attr.aria-label]="'Prix par, ' + r.label" [value]="r.unit" (input)="patch(i, { unit: $any($event.target).value })" /> }
                  </span>
                } @else if (r.who === 'DEDUCT') { <small>Au dernier prix d'achat, ou au prix de l'article ajouté.</small> }
                @if (r.itemId) { <hydra-button kind="quiet" icon="remove" label="Retirer" (press)="drop(i)" /> }
              } @else { <strong [class.wait]="r.who === 'ASK'">{{ said(r) }}</strong> }
            </li>
          }
        </ul>
      }
      @if (p.canEdit) {
        <hydra-pick inputId="supply-item" [options]="items()" placeholder="Ajouter un article à part (ciment, sable…)" emptyText="Aucun article du stock." (picked)="$event && add($event.id)" />
        <div class="acts">
          <hydra-button icon="ok" label="Enregistrer le tableau" [busy]="busy()" [disabled]="!dirty()" why="Rien n'a changé." (press)="save()" />
          @if (p.own && !p.onPaper) { <hydra-button kind="quiet" icon="redo" [label]="backWord()" [busy]="busy()" (press)="clear()" /> }
        </div>
      }
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    h2, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    .hint, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .levels { display: flex; flex-wrap: wrap; gap: var(--hy-1); }
    .levels button, .models button { min-height: var(--hy-touch); padding: var(--hy-1) var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface);
      color: var(--hy-ink); font: inherit; cursor: pointer; }
    .levels button[aria-pressed='true'] { border-color: var(--hy-brand); background: var(--hy-brand-soft); color: var(--hy-brand-strong); font-weight: 600; }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .models { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: var(--hy-2); }
    .models button { display: grid; gap: var(--hy-1); align-content: start; padding: var(--hy-3); text-align: start; }
    .models button:hover { border-color: var(--hy-brand); }
    .models span { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    ul { display: grid; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: 160px 180px minmax(0, 1fr) auto; gap: var(--hy-1) var(--hy-3); align-items: center; padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    .what { display: flex; gap: var(--hy-2); align-items: center; min-width: 0; font-weight: 600; overflow-wrap: anywhere; }
    .item .what { padding-inline-start: var(--hy-3); font-weight: 500; }
    .price { display: flex; flex-wrap: wrap; gap: var(--hy-1) var(--hy-2); align-items: center; }
    .price input { width: 110px; text-align: end; font-variant-numeric: tabular-nums; }
    .price .unit { width: 80px; text-align: start; }
    .wait { color: var(--hy-wait); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-3); }
    @media (max-width: 640px) { li { grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); } .price, small, li hydra-button { grid-column: 1 / -1; } }
  `,
})
export class SupplyTableComponent {
  readonly contract = input.required<string>();
  readonly project = input.required<string>();
  /** Read again when the page is read again (signed, signature taken back). */
  readonly mark = input<unknown>();
  readonly changed = output<void>();
  private readonly api = inject(SupplyApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);

  protected readonly who = SUPPLY_WHO;
  protected readonly level = signal<Level>('contract');
  protected readonly page = signal<SupplyPage | null>(null);
  protected readonly rows = signal<Row[]>([]);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly dirty = signal(false);

  protected readonly levels = computed<{ code: Level; label: string }[]>(() => [
    { code: 'contract', label: 'Ce contrat' }, ...(this.page()?.canSite ? [{ code: 'site' as const, label: 'Tout le chantier' }] : []), ...(this.page()?.canCompany ? [{ code: 'company' as const, label: 'Toute l\'entreprise' }] : []),
  ]);
  protected readonly items = computed(() => { const taken = new Set(this.rows().map(r => r.itemId)); return (this.page()?.items ?? []).filter(i => !taken.has(i.id)).map(i => ({ id: i.id, label: i.name, detail: i.unit })); });
  protected readonly sentence = computed(() => {
    const p = this.page()!, level = this.level();
    if (level !== 'contract') return `Compte pour les contrats non signés ${level === 'site' ? 'de ce chantier' : 'de toute l\'entreprise'} qui n'ont pas leur propre tableau. Un contrat signé garde le sien.`;
    if (p.frozen) return 'Le contrat est signé : ce tableau ne change plus. Une sortie de stock à son nom propose la bonne décision toute seule.';
    if (p.onPaper) return 'Le contrat est signé et ce tableau est vide : la règle unique du contrat compte. Vous pouvez recopier une fois ce que dit le papier.';
    if (!p.from) return 'Rien n\'est écrit : la règle unique du contrat compte. Choisissez un tableau prêt, puis changez les lignes.';
    return `Tableau qui compte aujourd'hui : ${SUPPLY_FROM[p.from]}. Il est figé à la signature.`;
  });
  protected readonly backWord = computed(() => (this.level() === 'company' ? 'Effacer la règle de l\'entreprise' : this.level() === 'site' ? 'Revenir à la règle de l\'entreprise' : 'Revenir à la règle du chantier'));

  constructor() { effect(() => { this.contract(); this.mark(); untracked(() => this.load()); }); }

  private place(): SupplyPlace { return this.level() === 'contract' ? { contractId: this.contract() } : this.level() === 'site' ? { projectId: this.project() } : {}; }

  protected load(): void {
    this.failed.set(false);
    this.api.read(this.place()).subscribe({
      next: p => {
        this.page.set(p);
        const main = SUPPLY_KINDS.map(k => {
          const t = p.terms.find(x => x.kind === k.kind && !x.itemId);
          return { kind: k.kind, itemId: null, label: k.label, who: t?.who ?? 'ASK' as SupplyWho, price: typed(t?.price), unit: t?.unit ?? k.per };
        });
        const apart = p.terms.filter(t => t.itemId).map(t => ({ kind: t.kind, itemId: t.itemId, label: t.itemName ?? 'Article', who: t.who, price: typed(t.price), unit: t.unit ?? p.items.find(i => i.id === t.itemId)?.unit ?? '' }));
        this.rows.set([main[0], ...apart, ...main.slice(1)]);
        this.dirty.set(false);
      },
      error: () => this.failed.set(true),
    });
  }

  protected icon(kind: SupplyKind) { return SUPPLY_KINDS.find(k => k.kind === kind)!.icon; }
  /** One price for « Matériel » as a whole means nothing: the price is said per article. */
  protected priced(r: Row): boolean { return r.who === 'DEDUCT' && (r.kind !== 'MATERIAL' || !!r.itemId); }
  protected said(r: Row): string {
    const word = SUPPLY_WHO.find(w => w.value === r.who)!.label;
    return r.who !== 'DEDUCT' ? word : r.price ? `${word}, ${moneyText(readNumber(r.price))} TND par ${r.unit}` : `${word}, ${r.kind === 'MATERIAL' || r.kind === 'FUEL' ? 'au dernier prix d\'achat' : 'prix à convenir'}`;
  }

  protected async turn(level: Level): Promise<void> {
    if (level === this.level()) return;
    if (this.dirty() && !await this.asker.ask({ title: 'Quitter sans enregistrer ?', text: 'Ce que vous avez changé dans ce tableau est perdu.', yes: 'Oui, quitter' })) return;
    this.level.set(level);
    this.load();
  }

  protected use(m: SupplyModel): void {
    this.rows.update(all => all.map(r => (r.itemId ? r : { ...r, who: m.who[r.kind] ?? 'ASK' })));
    this.dirty.set(true);
  }

  protected patch(i: number, change: Partial<Row>): void { this.rows.update(all => all.map((r, x) => (x === i ? { ...r, ...change } : r))); this.dirty.set(true); }
  protected drop(i: number): void { this.rows.update(all => all.filter((_, x) => x !== i)); this.dirty.set(true); }

  protected add(id: string): void {
    const item = this.page()!.items.find(i => i.id === id)!;
    this.rows.update(all => [all[0], { kind: 'MATERIAL', itemId: id, label: item.name, who: 'DEDUCT', price: '', unit: item.unit }, ...all.slice(1)]);
    this.dirty.set(true);
  }

  protected save(): void {
    const terms: SupplyTerm[] = [];
    for (const r of this.rows()) {
      const price = this.priced(r) && r.price.trim() ? readNumber(r.price) : null;
      if (this.priced(r) && r.price.trim() && (price == null || price <= 0)) { this.msgs.add({ severity: 'warn', summary: 'Prix à corriger', detail: `« ${r.label} » : écrivez un prix, par exemple 12,500.` }); return; }
      terms.push({ kind: r.kind, itemId: r.itemId, itemName: null, who: r.who, price, unit: price == null ? null : r.unit.trim() || null });
    }
    void this.send(terms, 'Tableau enregistré');
  }

  protected async clear(): Promise<void> {
    if (await this.asker.ask({ title: this.backWord() + ' ?', text: 'Le tableau écrit ici est effacé. Ce qui est déjà décidé ne change pas.', yes: 'Oui, l\'effacer', danger: true })) void this.send([], 'Tableau effacé');
  }

  private async send(terms: SupplyTerm[], done: string): Promise<void> {
    if (this.page()!.onPaper && !await this.asker.ask({ title: 'Recopier le contrat signé ?', text: 'Ce tableau ne changera plus : vérifiez-le avec le papier.', yes: 'Oui, c\'est ce que dit le papier' })) return;
    this.busy.set(true);
    this.api.save(this.place(), terms, this.page()!.rev).subscribe({
      next: () => { this.busy.set(false); this.msgs.add({ severity: 'success', summary: done }); this.load(); this.changed.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}

function typed(price: number | null | undefined): string { return price == null ? '' : String(price).replace('.', ','); }
