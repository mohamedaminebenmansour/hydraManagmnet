import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { serverMessage } from '@app/core/services/bank.service';
import { num, qty } from '@app/features/field/site-day-words';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { CatalogueApi, Choice, Family, FamilyDraft, Impact, Trait, TraitKind, UNITS } from './catalogue.api';

const KINDS: { id: TraitKind; label: string }[] = [{ id: 'NUMBER', label: 'Un nombre' }, { id: 'CHOICE', label: 'Un choix dans une liste' }, { id: 'TEXT', label: 'Un texte' }];
type Flag = 'required' | 'identity' | 'mainSize' | 'inName';
const FLAGS: { key: Flag; label: string }[] = [{ key: 'identity', label: 'Différente = un autre article' }, { key: 'required', label: 'Obligatoire (sinon « à compléter »)' },
  { key: 'inName', label: 'Écrite dans le nom' }, { key: 'mainSize', label: 'Écrite dans le code' }];
const newTrait = (): Trait => ({ id: null, label: '', kind: 'CHOICE', before: '', after: '', choices: [], required: false, identity: false, mainSize: false, inName: true, stopped: false });

/** One family and its characteristics (D259). « Enregistrer » says first what it touches, when it touches something. */
@Component({
  selector: 'app-family-form',
  imports: [ButtonComponent, FieldComponent, IconComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(input)': 'moved()', '(change)': 'moved()' },
  template: `
    <div class="top">
      <hydra-field label="Nom de la famille" for="fa-name"><input #n id="fa-name" class="hy-input" maxlength="60" autocomplete="off" [value]="name()" (input)="name.set(n.value)" /></hydra-field>
      <hydra-field label="Début du code" for="fa-prefix" help="Les codes déjà donnés ne changent pas."><input #p id="fa-prefix" class="hy-input" maxlength="5" autocomplete="off" placeholder="RVA" [value]="prefix()" (input)="prefix.set(p.value.toUpperCase())" /></hydra-field>
      <hydra-field label="Unité proposée" for="fa-unit"><input #u id="fa-unit" class="hy-input" maxlength="20" list="fa-units" [value]="unit()" (input)="unit.set(u.value)" /></hydra-field>
      <datalist id="fa-units">@for (x of units; track x) { <option [value]="x"></option> }</datalist>
    </div>
    <label class="tick"><input #w type="checkbox" [checked]="named()" (change)="named.set(w.checked)" /> Écrire le nom de la famille au début du nom des articles</label>
    <label class="tick"><input #tc type="checkbox" [checked]="toCount()" (change)="toCount.set(tc.checked)" /> À compter à chaque livraison (matériel cher, ou qui disparaît)</label>
    <label class="tick"><input #fl type="checkbox" [checked]="fuel()" (change)="fuel.set(fl.checked)" /> Carburant des engins (les litres sortis du dépôt se comparent aux fiches du jour)</label>
    @if (toCount()) {
      <hydra-field label="Chutes acceptées chez un sous-traitant (%)" for="fa-tol" [optional]="true" help="Vide : le chiffre de l'entreprise (« Contrôles »)."><input #tl id="fa-tol" class="hy-input" inputmode="decimal" autocomplete="off" [value]="tolerance()" (input)="tolerance.set(tl.value)" /></hydra-field>
    }
    <p class="example">Exemple de nom : <strong>{{ example() }}</strong></p>

    <h2>Caractéristiques, dans l'ordre du nom</h2>
    <ol>
      @for (t of traits(); track $index; let i = $index) {
        <li [class.off]="t.stopped">
          <div class="top">
            <hydra-field label="Nom" [for]="'fa-l-' + i"><input #l class="hy-input" maxlength="60" autocomplete="off" [id]="'fa-l-' + i" [value]="t.label" (input)="set(i, { label: l.value })" /></hydra-field>
            <hydra-field label="Forme" [for]="'fa-k-' + i">
              <select #k class="hy-input" [id]="'fa-k-' + i" [disabled]="!!t.id" (change)="set(i, { kind: $any(k.value), mainSize: false })">@for (o of kinds; track o.id) { <option [value]="o.id" [selected]="o.id === t.kind">{{ o.label }}</option> }</select></hydra-field>
            <hydra-field label="Mot avant" [for]="'fa-b-' + i" [optional]="true"><input #b class="hy-input" maxlength="20" placeholder="DN" autocomplete="off" [id]="'fa-b-' + i" [value]="t.before" (input)="set(i, { before: b.value })" /></hydra-field>
            <hydra-field label="Mot après" [for]="'fa-a-' + i" [optional]="true"><input #a class="hy-input" maxlength="20" placeholder=" mm" autocomplete="off" [id]="'fa-a-' + i" [value]="t.after" (input)="set(i, { after: a.value })" /></hydra-field>
          </div>
          @if (t.kind === 'CHOICE') {
            <div class="choices">
              @for (c of t.choices; track $index; let j = $index) {
                <span class="choice" [class.off]="c.stopped"><input #x class="hy-input" maxlength="60" [attr.aria-label]="'Choix ' + (j + 1) + ', ' + t.label" [value]="c.label" (input)="choice(i, j, { label: x.value })" />
                  <hydra-button kind="quiet" [icon]="c.stopped ? 'redo' : 'close'" [label]="c.stopped ? 'Remettre' : 'Retirer'" (press)="dropChoice(i, j)" /></span>
              }
              <hydra-button icon="add" label="Ajouter un choix" (press)="addChoice(i)" />
            </div>
          }
          <div class="flags">
            @for (f of flags; track f.key) {
              @if (f.key !== 'mainSize' || t.kind === 'NUMBER') { <label class="tick"><input #y type="checkbox" [checked]="t[f.key]" (change)="flag(i, f.key, y.checked)" /> {{ f.label }}</label> }
            }
          </div>
          <div class="acts">
            @if (t.stopped) { <hydra-status tone="off" label="Retirée" /> }
            <hydra-button kind="quiet" icon="back" label="Avant" [disabled]="i === 0" (press)="move(i, -1)" />
            <hydra-button kind="quiet" icon="open" label="Après" [disabled]="i === traits().length - 1" (press)="move(i, 1)" />
            <hydra-button kind="quiet" [icon]="t.stopped ? 'redo' : 'remove'" [label]="t.stopped ? 'Remettre' : 'Retirer'" (press)="drop(i)" />
          </div>
        </li>
      }
    </ol>
    <hydra-button icon="add" label="Ajouter une caractéristique" (press)="add()" />

    @if (impact(); as m) {
      <section class="impact" role="status">
        @if (m.clashCount) {
          <p class="bad"><hydra-icon name="refused" /> <span>Impossible : {{ m.clashCount === 1 ? 'deux articles deviendraient le même' : m.clashCount + ' articles deviendraient les mêmes que d\\'autres' }}. Rien n'est changé.</span></p>
          <ul>@for (c of m.clashes; track $index) { <li>{{ c.first }} = {{ c.second }}</li> }</ul>
        } @else {
          <p><hydra-icon name="info" /> <span>Ce changement touche {{ m.items === 1 ? '1 article' : m.items + ' articles' }} de cette famille{{ m.renamed ? ', dont ' + m.renamed + ' à renommer' : '' }}{{ m.nowToComplete ? ', et ' + m.nowToComplete + ' deviendront « à compléter »' : '' }}.</span></p>
          @if (m.examples.length) { <ul>@for (e of m.examples; track $index) { <li>{{ e.before }} → <strong>{{ e.after }}</strong></li> }</ul> }
        }
      </section>
    }
    @if (refused()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ refused() }}</p> }
    <div class="acts">
      <hydra-button kind="main" icon="approve" [label]="impact() ? 'Oui, enregistrer' : 'Enregistrer'" [busy]="busy()" [disabled]="!!impact()?.clashCount" why="Réglez d'abord les articles en double." (press)="save()" />
      <hydra-button label="Annuler" (press)="cancelled.emit()" />
      @if (family()) { <hydra-button kind="quiet" [icon]="stopped() ? 'redo' : 'remove'" [label]="stopped() ? 'Remettre la famille' : 'Ne plus proposer cette famille'" (press)="stopped.set(!stopped()); moved()" /> }
      @if (stopped()) { <hydra-status tone="off" label="Ne sera plus proposée" /> }
    </div>
  `,
  styles: `
    :host { display: grid; justify-items: start; gap: var(--hy-4); min-width: 0; }
    .top { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(170px, 100%), 1fr)); gap: var(--hy-3); align-items: start; width: 100%; }
    .hy-input { width: 100%; }
    h2, p, ol, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    ol { display: grid; gap: var(--hy-3); width: 100%; padding: 0; list-style: none; }
    ol > li { display: grid; gap: var(--hy-2); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    .off { background: var(--hy-ground); }
    .off input { color: var(--hy-ink-2); }
    .choices, .flags, .acts { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-4); }
    .choice { display: flex; align-items: center; flex: 0 1 300px; }
    .tick { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); }
    .example { color: var(--hy-ink-2); }
    .example strong { color: var(--hy-ink); }
    .impact { display: grid; gap: var(--hy-2); width: 100%; padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-ground); }
    .impact p, .bad { display: flex; gap: var(--hy-2); }
    .bad { color: var(--hy-bad); font-weight: 600; }
  `,
})
export class FamilyFormComponent {
  /** null: a new family. */
  readonly family = input<Family | null>(null);
  readonly saved = output<Family[]>();
  readonly cancelled = output<void>();

  private readonly api = inject(CatalogueApi);
  protected readonly units = UNITS;
  protected readonly kinds = KINDS;
  protected readonly flags = FLAGS;
  protected readonly name = signal('');
  protected readonly prefix = signal('');
  protected readonly unit = signal('U');
  protected readonly named = signal(true);
  protected readonly toCount = signal(false);
  protected readonly fuel = signal(false);
  protected readonly tolerance = signal('');
  protected readonly stopped = signal(false);
  protected readonly traits = signal<Trait[]>([]);
  readonly touched = signal(false);
  protected readonly impact = signal<Impact | null>(null);
  protected readonly busy = signal(false);
  protected readonly refused = signal('');

  protected readonly example = computed(() => {
    const parts = this.traits().filter(t => !t.stopped && t.inName).map(t => {
      const value = t.kind === 'NUMBER' ? '100' : t.kind === 'CHOICE' ? t.choices.find(c => !c.stopped)?.label ?? '…' : '…', before = t.before.trim();
      return before + (/^\p{L}?$/u.test(before) ? '' : ' ') + value + t.after;
    });
    const text = [...(this.named() ? [this.name().trim()] : []), ...parts].join(' ').trim() || this.name();
    return text.charAt(0).toUpperCase() + text.slice(1);
  });

  constructor() {
    effect(() => {
      const f = this.family();
      untracked(() => {
        this.name.set(f?.name ?? '');
        this.prefix.set(f?.prefix ?? '');
        this.unit.set(f?.unit ?? 'U');
        this.named.set(f?.named ?? true);
        this.toCount.set(f?.toCount ?? false);
        this.fuel.set(f?.fuel ?? false);
        this.tolerance.set(f?.tolerance == null ? '' : qty(f.tolerance));
        this.stopped.set(f?.stopped ?? false);
        this.traits.set(f ? structuredClone(f.traits) : [{ ...newTrait(), label: 'DN', kind: 'NUMBER', before: 'DN', required: true, identity: true, mainSize: true }]);
        this.touched.set(false);
        this.impact.set(null);
        this.refused.set('');
      });
    });
  }

  /** What was said of the change before is no longer true. */
  protected moved(): void { this.touched.set(true); this.impact.set(null); }

  protected set(i: number, change: Partial<Trait>): void { this.traits.update(all => all.map((t, n) => n === i ? { ...t, ...change } : t)); this.moved(); }
  /** One size only is written in the code. */
  protected flag(i: number, key: Flag, on: boolean): void {
    if (key === 'mainSize' && on) this.traits.update(all => all.map(t => ({ ...t, mainSize: false })));
    this.set(i, { [key]: on });
  }
  protected add(): void { this.traits.update(all => [...all, newTrait()]); this.moved(); }
  /** What was never saved goes away; the rest is stopped (nothing is deleted). */
  protected drop(i: number): void {
    if (this.traits()[i].id) this.set(i, { stopped: !this.traits()[i].stopped });
    else { this.traits.update(all => all.filter((_, n) => n !== i)); this.moved(); }
  }
  protected move(i: number, by: number): void {
    this.traits.update(all => { const next = [...all]; [next[i], next[i + by]] = [next[i + by], next[i]]; return next; });
    this.moved();
  }
  protected choice(i: number, j: number, change: Partial<Choice>): void { this.set(i, { choices: this.traits()[i].choices.map((c, n) => n === j ? { ...c, ...change } : c) }); }
  protected addChoice(i: number): void { this.set(i, { choices: [...this.traits()[i].choices, { key: null, label: '', stopped: false }] }); }
  protected dropChoice(i: number, j: number): void {
    const c = this.traits()[i].choices[j];
    if (c.key) this.choice(i, j, { stopped: !c.stopped });
    else this.set(i, { choices: this.traits()[i].choices.filter((_, n) => n !== j) });
  }

  protected save(): void {
    if (this.busy()) return;
    const text = this.tolerance().trim(), tolerance = text && this.toCount() ? num(text) : null;
    if (tolerance !== null && (tolerance === undefined || Number.isNaN(tolerance) || tolerance < 0 || tolerance > 100)) { this.refused.set('Chutes acceptées : écrivez un nombre de 0 à 100.'); return; }
    const f = this.family(), draft: FamilyDraft = { name: this.name(), prefix: this.prefix(), unit: this.unit(), named: this.named(), toCount: this.toCount(), tolerance, fuel: this.fuel(), order: f?.order ?? null!, stopped: this.stopped(), version: f?.version ?? null,
      traits: this.traits().map(t => ({ ...t, choices: t.choices.filter(c => c.key || c.label.trim()) })) };
    this.busy.set(true);
    this.refused.set('');
    const failed = (e: unknown) => { this.busy.set(false); this.refused.set(serverMessage(e, 'Enregistrement impossible. Réessayez dans un instant.')); };
    const write = () => this.api.saveFamily(f?.id ?? null, draft).subscribe({ next: all => { this.busy.set(false); this.touched.set(false); this.saved.emit(all); }, error: failed });
    if (!f || this.impact()) { write(); return; }
    this.api.look(f.id, draft).subscribe({
      next: m => { if (m.renamed || m.nowToComplete || m.clashCount) { this.busy.set(false); this.impact.set(m); } else write(); },
      error: failed,
    });
  }
}
