import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { serverMessage } from '@app/core/services/bank.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { readMoney } from '@app/shared/forms/money-text';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { AddReason, ArticleHandApi, ArticleSection, HandPage, HandResult } from './article-hand.api';

/** What is written in one line, as text: nothing typed is lost, even when it is not a number. */
interface Draft { id: number; no: string; name: string; unit: string; quantity: string; price: string }

const NEW = 'new';
const UNITS = ['ml', 'm3', 'm2', 'u', 'kg', 'ens', 'forfait', 'lot'];

/** T91: « Ajouter un article ». One series, one or several lines (typed, or copied from Excel), and why. The active bordereau never changes: the page says where the lines go. */
@Component({
  selector: 'app-article-add',
  imports: [ButtonComponent, ChoiceComponent, FieldComponent, IconComponent, PanelComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Ajouter un article" [(open)]="open" [dirty]="dirty()">
      <div class="stack">
        <p class="where"><hydra-icon name="info" /> {{ where() }}</p>
        <hydra-field label="Série" for="art-section" [error]="shown() && !path().length ? 'Choisissez la série, ou écrivez la nouvelle.' : ''">
          <hydra-pick inputId="art-section" [options]="options()" [chosen]="chosenLabel()" [invalid]="shown() && !path().length" placeholder="Choisir la série" (picked)="choose($event)" />
        </hydra-field>
        @if (section() === NEW) {
          <hydra-field label="Nom de la nouvelle série" for="art-new"><input id="art-new" class="hy-input" maxlength="200" placeholder="Ex. : Série 300 — Robinetterie" [value]="newName()" (input)="newName.set($any($event.target).value)" /></hydra-field>
        }
        <strong class="ask" aria-hidden="true">Pourquoi cet ajout</strong>
        <hydra-choice label="Pourquoi cet ajout" [options]="reasons" [value]="reason()" (valueChange)="why($event)" />
        <label class="check"><input type="checkbox" [checked]="provisional()" (change)="provisional.set(!provisional())" /> Prix provisoire</label>
        <p class="hint">{{ provisional() ? 'Le client n\\'a pas encore signé ce prix : on peut travailler dessus, mais son montant reste hors du marché jusqu\\'à la signature.'
          : 'À cocher quand le client n\\'a pas encore signé le prix.' }}</p>

        @for (d of lines(); track d.id; let i = $index) {
          <fieldset class="line">
            <legend>{{ lines().length > 1 ? 'Article ' + (i + 1) : 'Article' }}</legend>
            <hydra-field class="no" label="N°" [for]="'art-no-' + d.id" [optional]="true"><input class="hy-input" maxlength="40" [id]="'art-no-' + d.id" [value]="d.no" (input)="set(d.id, { no: val($event) })" /></hydra-field>
            <hydra-field class="name" label="Désignation" [for]="'art-name-' + d.id" [error]="shown() && !d.name.trim() ? 'Écrivez le nom.' : ''">
              <input class="hy-input" maxlength="1000" [id]="'art-name-' + d.id" [value]="d.name" (input)="set(d.id, { name: val($event) })" /></hydra-field>
            <hydra-field label="Unité" [for]="'art-unit-' + d.id" [error]="shown() && !d.unit.trim() ? 'Écrivez l\\'unité.' : ''">
              <input class="hy-input" list="art-units" maxlength="40" [id]="'art-unit-' + d.id" [value]="d.unit" (input)="set(d.id, { unit: val($event) })" /></hydra-field>
            <hydra-field label="Quantité" [for]="'art-qty-' + d.id" [error]="shown() ? wrong(d.quantity, 'la quantité', false) : ''">
              <input class="hy-input num" inputmode="decimal" [id]="'art-qty-' + d.id" [value]="d.quantity" (input)="set(d.id, { quantity: val($event) })" /></hydra-field>
            <hydra-field label="Prix HT" [for]="'art-price-' + d.id" [optional]="provisional()" [error]="shown() ? wrong(d.price, 'le prix', provisional()) : ''">
              <input class="hy-input num" inputmode="decimal" [id]="'art-price-' + d.id" [value]="d.price" (input)="set(d.id, { price: val($event) })" /></hydra-field>
            @if (lines().length > 1) { <hydra-button class="off" kind="quiet" icon="remove" [label]="'Enlever l\\'article ' + (i + 1)" (press)="drop(d.id)" /> }
          </fieldset>
        }
        <datalist id="art-units">@for (u of units; track u) { <option [value]="u"></option> }</datalist>
        <div class="more">
          <hydra-button icon="add" label="Une autre ligne" (press)="another()" />
          <hydra-button icon="document" label="Coller depuis Excel" (press)="pasting.set(!pasting())" />
        </div>
        @if (pasting()) {
          <hydra-field label="Lignes copiées d'Excel" for="art-paste" help="Colonnes, dans cet ordre : n°, désignation, unité, quantité, prix unitaire. Vous les vérifiez avant d'enregistrer.">
            <textarea id="art-paste" class="hy-input" rows="4" #box></textarea>
          </hydra-field>
          <hydra-button icon="document" label="Lire ces lignes" [busy]="reading()" (press)="paste(box.value)" />
        }
        @if (note()) { <p class="hint" role="status">{{ note() }}</p> }
        @if (error()) { <p class="bad" role="alert"><hydra-icon name="late" /> {{ error() }}</p> }
      </div>
      <div foot class="foot">
        <span>{{ lines().length > 1 ? lines().length + ' articles' : '1 article' }}@if (total(); as t) { · <strong>{{ money(t) }} TND HT</strong> }</span>
        <hydra-button kind="main" icon="approve" label="Ajouter au brouillon" [busy]="busy()" (press)="save()" />
      </div>
    </hydra-panel>
  `,
  styles: `
    .stack { display: grid; gap: var(--hy-3); }
    .where { display: flex; gap: var(--hy-2); margin: 0; padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); color: var(--hy-info); }
    .ask { margin-block-end: calc(-1 * var(--hy-2)); }
    .hint { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .check { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); font-weight: 600; cursor: pointer; }
    .check input { inline-size: 20px; block-size: 20px; }
    .check + .hint { margin-block-start: calc(-1 * var(--hy-3)); }
    .line { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--hy-3); margin: 0; padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    legend { padding: 0 var(--hy-1); font-weight: 600; color: var(--hy-ink-2); }
    .name { grid-column: 2 / -1; }
    .num { text-align: end; font-variant-numeric: tabular-nums; }
    .off { grid-column: 1 / -1; justify-self: start; }
    .more { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .bad { display: flex; gap: var(--hy-2); margin: 0; color: var(--hy-bad); font-weight: 600; }
    .foot { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-3); }
    @media (max-width: 480px) { .line { grid-template-columns: minmax(0, 1fr); } .name { grid-column: auto; } }
  `,
})
export class ArticleAddComponent {
  readonly projectId = input.required<string>();
  /** null: the chantier has no bordereau yet. */
  readonly page = input<HandPage | null>(null);
  readonly added = output<HandResult>();

  private readonly api = inject(ArticleHandApi);
  private readonly gone = inject(DestroyRef);

  protected readonly NEW = NEW;
  protected readonly units = UNITS;
  protected readonly money = moneyText;
  protected readonly reasons: ChoiceOption[] = [
    { value: 'FORGOTTEN', label: 'Ligne oubliée', icon: 'redo' }, { value: 'AMENDMENT', label: 'Avenant', icon: 'document' }, { value: 'NEW_PRICE', label: 'Nouveau prix', icon: 'taxes' }];
  protected readonly open = signal(false);
  protected readonly section = signal('');
  protected readonly newName = signal('');
  protected readonly reason = signal<string>('FORGOTTEN');
  protected readonly provisional = signal(false);
  protected readonly lines = signal<Draft[]>([]);
  protected readonly pasting = signal(false);
  protected readonly shown = signal(false);
  protected readonly busy = signal(false);
  protected readonly reading = signal(false);
  protected readonly note = signal('');
  protected readonly error = signal('');
  private next = 0;

  private readonly sections = computed<ArticleSection[]>(() => this.page()?.sections ?? []);
  protected readonly options = computed<PickOption[]>(() => [
    ...this.sections().map((s, i) => ({ id: String(i), label: s.path.join(' / '), detail: s.articles === 1 ? '1 article' : `${s.articles} articles` })),
    { id: NEW, label: 'Nouvelle série…', icon: 'add' as const }]);
  protected readonly chosenLabel = computed(() => this.options().find(o => o.id === this.section())?.label ?? '');
  protected readonly path = computed(() => this.section() === NEW ? [this.newName().trim()].filter(Boolean) : this.sections()[Number(this.section() || -1)]?.path ?? []);
  protected readonly dirty = computed(() => this.lines().some(l => l.name || l.unit || l.quantity || l.price));
  protected readonly total = computed(() => this.lines().reduce((n, l) => n + Math.round((readMoney(l.quantity) || 0) * (readMoney(l.price) || 0) * 1000) / 1000, 0));
  protected readonly where = computed(() => {
    const p = this.page();
    if (!p) return 'Ce chantier n\'a pas encore de bordereau : HYDRA en prépare un, en brouillon.';
    if (p.status === 'DRAFT') return 'L\'article va dans ce brouillon. Rien ne change sur le chantier avant « Activer cette version ».';
    return (p.draftLabel ? `Le bordereau actif ne change pas : l'article va dans le brouillon « ${p.draftLabel} ».` : 'Le bordereau actif ne change pas : HYDRA en prépare une copie en brouillon.')
      + ' Vous l\'activerez ensuite.';
  });

  /** section: the title of the series the person clicked beside; nothing = to choose. */
  start(section?: string): void {
    const i = this.sections().findIndex(s => s.path.join(' / ') === section);
    this.section.set(i >= 0 ? String(i) : this.sections().length ? '' : NEW);
    for (const s of [this.newName, this.note, this.error]) s.set('');
    for (const s of [this.pasting, this.shown, this.provisional]) s.set(false);
    this.reason.set('FORGOTTEN');
    this.lines.set([this.empty(this.proposed())]);
    this.open.set(true);
  }

  protected choose(o: PickOption | null): void {
    const before = this.proposed();
    this.section.set(o?.id ?? '');
    // The number follows the series until the person writes another one.
    this.lines.update(ls => ls.map((l, i) => i === 0 && (!l.no || l.no === before) ? { ...l, no: this.proposed() } : l));
  }

  protected why(reason: string): void {
    this.reason.set(reason);
    this.provisional.set(reason === 'NEW_PRICE');
  }

  protected val(e: Event): string { return (e.target as HTMLInputElement).value; }
  protected set(id: number, change: Partial<Draft>): void { this.lines.update(ls => ls.map(l => l.id === id ? { ...l, ...change } : l)); }
  protected drop(id: number): void { this.lines.update(ls => ls.filter(l => l.id !== id)); }
  protected another(): void { this.lines.update(ls => [...ls, this.empty(after(ls.at(-1)?.no ?? ''))]); }

  protected paste(text: string): void {
    if (!text.trim() || this.reading()) return;
    this.reading.set(true);
    this.api.read(this.projectId(), text).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: rows => {
        this.reading.set(false);
        if (!rows.length) { this.note.set('Aucun article lu dans ce texte.'); return; }
        const read = rows.map(r => ({ id: this.next++, no: r.articleNo ?? '', name: r.designation, unit: r.unit ?? '', quantity: textOf(r.quantity), price: textOf(r.unitPrice) }));
        this.lines.update(ls => [...ls.filter(l => l.name || l.quantity || l.price), ...read]);
        const problems = rows.filter(r => r.problem).length;
        this.note.set((rows.length === 1 ? '1 article lu' : `${rows.length} articles lus`) + (problems ? `, ${problems} à compléter.` : '. Vérifiez, puis enregistrez.'));
        this.shown.set(problems > 0);
        this.pasting.set(false);
      },
      error: e => { this.reading.set(false); this.error.set(serverMessage(e, 'Impossible de lire ce texte. Réessayez.')); },
    });
  }

  protected wrong(text: string, what: string, optional: boolean): string {
    const n = readMoney(text);
    if (n === undefined) return 'Un nombre, avec trois décimales au plus.';
    return n === null && !optional ? `Écrivez ${what}.` : '';
  }

  protected save(): void {
    this.shown.set(true);
    this.error.set('');
    const bad = !this.path().length || this.lines().some(l => !l.name.trim() || !l.unit.trim() || this.wrong(l.quantity, '', false) || this.wrong(l.price, '', this.provisional()));
    if (bad) { this.error.set('Complétez les champs signalés.'); return; }
    this.busy.set(true);
    this.api.add(this.projectId(), {
      versionId: this.page()?.versionId ?? null, section: this.path(), reason: this.reason() as AddReason, provisional: this.provisional(),
      lines: this.lines().map(l => ({ articleNo: l.no.trim() || null, designation: l.name.trim(), unit: l.unit.trim(), quantity: readMoney(l.quantity) ?? null, unitPrice: readMoney(l.price) ?? null })),
    }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: r => { this.busy.set(false); this.open.set(false); this.added.emit(r); },
      error: e => { this.busy.set(false); this.error.set(serverMessage(e, 'L\'article n\'est pas enregistré. Réessayez.')); },
    });
  }

  private proposed(): string { return this.sections()[Number(this.section() || -1)]?.nextNo ?? ''; }
  private empty(no: string): Draft { return { id: this.next++, no, name: '', unit: '', quantity: '', price: '' }; }
}

function textOf(n: number | null): string { return n == null ? '' : String(n).replace('.', ','); }

/** The same step as the number proposed by the server, for the second line of the same entry. */
function after(no: string): string {
  const m = /^(.*?)(\d{1,9})$/.exec(no);
  return m ? m[1] + String(Number(m[2]) + 1).padStart(m[2].length, '0') : '';
}
