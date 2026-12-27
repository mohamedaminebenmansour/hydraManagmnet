import { ChangeDetectionStrategy, Component, computed, input, model } from '@angular/core';
import { EntryArticle } from '@app/core/models/site-entry.model';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { IDLES } from './site-day.api';
import { DraftRow, LENT, hoursOf, newRow, num, qty } from './site-day-words';
import { ArabicComponent } from '@app/shared/ui/arabic.component';

/** T59: the people or the machines of the sheet. A name already used is proposed by the phone's own list; « 8 h pour tous », then only the exceptions. */
@Component({
  selector: 'app-day-rows',
  imports: [ArabicComponent, ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section>
      <header>
        <h3>{{ title() }} @if (rows().length) { <small>{{ total() }} h</small> }<hydra-ar [of]="title()" /></h3>
        @if (rows().length > 1) { <hydra-button kind="quiet" label="8 h pour tous" (press)="all8()" /> }
      </header>
      <datalist [id]="id() + '-names'">@for (n of names(); track n) { <option [value]="n"></option> }</datalist>
      @for (r of rows(); track $index; let i = $index) {
        <div class="row" role="group" [attr.aria-label]="(r.name || (machine() ? 'Engin' : 'Métier')) + ', ligne ' + (i + 1)">
          <input class="hy-input name" maxlength="60" [attr.list]="id() + '-names'" [value]="r.name" [placeholder]="machine() ? 'Pelle, camion…' : 'Maçon, manœuvre…'"
                 [attr.aria-label]="machine() ? 'Engin' : 'Métier'" (input)="patch(i, { name: $any($event.target).value })" />
          <span class="count">
            <button type="button" aria-label="Un de moins" (click)="step(i, -1)">−</button>
            <input class="hy-input" inputmode="numeric" aria-label="Nombre" [value]="r.quantity" (input)="patch(i, { quantity: $any($event.target).value })" />
            <button type="button" aria-label="Un de plus" (click)="step(i, 1)">+</button>
          </span>
          <label class="hours"><input class="hy-input" inputmode="decimal" aria-label="Heures de chacun" [value]="r.hours" (input)="patch(i, { hours: $any($event.target).value })" /> h</label>
          <button type="button" class="drop" [attr.aria-label]="'Retirer ' + (r.name || 'la ligne')" (click)="drop(i)"><hydra-icon name="close" /></button>
          @if (machine() && r.name) {
            <div class="touch" role="group" [attr.aria-label]="r.name + ' aujourd\\'hui'">
              <button type="button" [attr.aria-pressed]="!r.idle && !none(r)" (click)="state(i, '')">A travaillé<hydra-ar [of]="'A travaillé'" /></button>
              @for (x of idles; track x.value) { <button type="button" [attr.aria-pressed]="r.idle === x.value" (click)="state(i, x.value)">{{ idle(x) }}<hydra-ar [of]="idle(x)" /></button> }
            </div>
          }
          @if (!opened(r)) { <button type="button" class="more" (click)="patch(i, { more: true })">{{ moreWords() }}</button> }
          @else {
            @if (machine()) {
              <label class="fuel"><span>Gasoil mis<hydra-ar [of]="'Gasoil mis'" /></span><input class="hy-input" inputmode="decimal" [attr.aria-label]="'Gasoil mis dans ' + (r.name || 'cet engin') + ', en litres'" [value]="r.fuel" (input)="patch(i, { fuel: $any($event.target).value })" /> litres</label>
            }
            @if (teams().length) {
              <select class="hy-input" aria-label="À qui, et pour qui" (change)="patch(i, { team: $any($event.target).value })">
                <option value="">{{ machine() ? 'Notre engin, notre travail' : 'Notre équipe, notre travail' }}</option>
                @for (t of teams(); track t.id) { <option [value]="lent + t.id" [selected]="r.team === lent + t.id">{{ (machine() ? 'Notre engin, prêté à ' : 'Notre équipe, prêtée à ') + t.label }}</option> }
                @for (t of teams(); track t.id) { <option [value]="t.id" [selected]="r.team === t.id">{{ (machine() ? 'Engin de ' : 'Équipe de ') + t.label }}</option> }
              </select>
            }
            @if (!machine()) { <select class="hy-input" aria-label="Arrêt" [value]="r.idle" (change)="patch(i, { idle: $any($event.target).value })">
              <option value="">{{ none(r) ? 'Pourquoi aucune heure ?' : 'Pas d\\'arrêt' }}</option>
              @for (x of idles; track x.value) { <option [value]="x.value" [selected]="r.idle === x.value">{{ x.label }}</option> }
            </select> }
          }
          @if (opened(r) && articles().length > 1) {
            <select class="hy-input" aria-label="Article de cette ligne" [value]="r.article" (change)="patch(i, { article: $any($event.target).value })">
              <option value="">{{ main() ? 'Article du jour' : 'Tout le chantier' }}</option>
              @if (main()) { <option value="NONE" [selected]="r.article === 'NONE'">Tout le chantier</option> }
              @for (a of articles(); track a.key) { @if (a.key !== main()) { <option [value]="a.key" [selected]="r.article === a.key">{{ a.label }}</option> } }
            </select>
          }
        </div>
      }
      @if (absent().length) {
        <div class="known" role="group" aria-label="Engins de la société"><span>Un autre engin, d'une touche :</span>
          @for (n of absent(); track n) { <button type="button" (click)="bring(n)"><hydra-icon name="add" /> <bdi>{{ n }}</bdi></button> }</div>
      }
      <div><hydra-button icon="add" [label]="machine() ? 'Écrire un autre engin' : 'Ajouter un métier'" (press)="add()" /></div>
    </section>
  `,
  styles: `
    section { display: grid; gap: var(--hy-2); }
    header { display: flex; align-items: center; justify-content: space-between; gap: var(--hy-2); }
    h3 { margin: 0; font-size: var(--hy-text); }
    small { color: var(--hy-ink-2); font-weight: 500; }
    .row { display: grid; grid-template-columns: minmax(0, 1fr) auto 86px var(--hy-touch); gap: var(--hy-2); align-items: center; padding: var(--hy-2); border: 1px solid var(--hy-line);
      border-radius: var(--hy-r); }
    .row select { grid-column: 1 / -1; min-width: 0; width: 100%; text-overflow: ellipsis; }
    .count { display: flex; }
    .count input { width: 52px; text-align: center; padding: 0; border-radius: 0; }
    .count button, .drop { width: var(--hy-touch); min-height: var(--hy-touch); border: 1px solid var(--hy-field-line); background: var(--hy-surface); color: var(--hy-ink);
      font: 600 var(--hy-text-l)/1 var(--hy-font); cursor: pointer; }
    .count button:first-child { border-radius: var(--hy-r) 0 0 var(--hy-r); border-inline-end: 0; }
    .count button:last-child { border-radius: 0 var(--hy-r) var(--hy-r) 0; border-inline-start: 0; }
    .drop { border: 0; color: var(--hy-ink-2); }
    .more { grid-column: 1 / -1; justify-self: start; min-height: var(--hy-touch); padding: 0 var(--hy-1); border: 0; background: none; color: var(--hy-brand); font: 600 var(--hy-text-s)/1.2 var(--hy-font); cursor: pointer; }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .touch, .known { display: flex; grid-column: 1 / -1; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    .known span { flex: 1 1 100%; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .touch button, .known button { display: inline-flex; align-items: center; justify-content: center; gap: var(--hy-1); min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line);
      border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text)/1.2 var(--hy-font); cursor: pointer; }
    .touch button { flex: 1 1 auto; }
    .touch [aria-pressed=true] { border-color: var(--hy-brand); background: var(--hy-brand); color: var(--hy-on-brand); }
    .touch [aria-pressed=true]:not(:first-child) { border-color: var(--hy-wait); background: var(--hy-wait-soft); color: var(--hy-wait); }
    .hours { display: flex; align-items: center; gap: var(--hy-1); }
    .hours input { width: 64px; text-align: end; }
    .fuel { grid-column: 1 / -1; display: flex; align-items: center; gap: var(--hy-2); }
    .fuel input { width: 96px; text-align: end; }
    .touch ~ .more { grid-column: 1 / -1; }
    @media (max-width: 520px) { .row { grid-template-columns: auto auto minmax(0, 1fr); } .name { grid-column: 1 / 3; grid-row: 1; } .drop { grid-column: 3; grid-row: 1; justify-self: end; } .more { grid-column: 3; text-align: start; } }
  `,
})
export class DayRowsComponent {
  readonly id = input.required<string>();
  readonly machine = input(false);
  /** T216: our people have their own list above; here are those without a name, the subcontractors, and the stops. */
  readonly named = input(false);
  protected readonly title = computed(() => this.machine() ? 'Engins' : this.named() ? 'Autres personnes, sans nom' : 'Personnes');
  protected readonly idle = (x: (typeof IDLES)[number]) => x.value === 'RAIN' ? 'Arrêt pluie' : x.label;
  readonly names = input<readonly string[]>([]);
  readonly articles = input<readonly EntryArticle[]>([]);
  /** The subcontractors of the chantier. */
  readonly teams = input<readonly { id: string; label: string }[]>([]);
  /** The article of the day, '' = none. */
  readonly main = input('');
  readonly rows = model.required<DraftRow[]>();
  protected readonly idles = IDLES;
  protected readonly lent = LENT;
  protected readonly total = computed(() => qty(hoursOf(this.rows())));

  protected none(r: DraftRow): boolean { return num(r.hours) === 0; }
  /** The usual row stays on two lines of a phone; the exception shows its two choices. */
  protected opened(r: DraftRow): boolean { return !!(r.more || r.article || r.fuel || r.team) || !this.machine() && (!!r.idle || this.none(r)); }
  protected readonly moreWords = computed(() => {
    const words = [...(this.machine() ? ['gasoil'] : ['arrêt']), ...(this.teams().length ? ['pour un sous-traitant'] : []), ...(this.articles().length > 1 ? ['autre article'] : [])].join(', ');
    return words[0].toUpperCase() + words.slice(1);
  });
  /** T227: the machines the company knows and that are not on this sheet: one touch instead of a name to write. */
  protected readonly absent = computed(() => {
    const here = new Set(this.rows().map(r => r.name.trim().toLowerCase()));
    return this.machine() ? this.names().filter(n => !here.has(n.trim().toLowerCase())).slice(0, 12) : [];
  });
  protected bring(name: string): void { this.rows.update(all => [...all.filter(r => r.name.trim()), { ...newRow(), name }]); }
  /** Stopped = the usual 8 hours become zero; hours that somebody typed stay (a half day). Back to work = 8 again when it was zero. */
  protected state(i: number, idle: DraftRow['idle']): void {
    const h = this.rows()[i].hours;
    this.patch(i, { idle, hours: idle && h === '8' ? '0' : !idle && num(h) === 0 ? '8' : h });
  }
  protected add(): void { this.rows.update(all => [...all, newRow()]); }
  protected drop(i: number): void { this.rows.update(all => all.filter((_, x) => x !== i)); }
  protected all8(): void { this.rows.update(all => all.map(r => r.idle ? r : { ...r, hours: '8' })); }
  protected patch(i: number, change: Partial<DraftRow>): void { this.rows.update(all => all.map((r, x) => x === i ? { ...r, ...change } : r)); }
  protected step(i: number, by: number): void { this.patch(i, { quantity: String(Math.max(1, (num(this.rows()[i].quantity) || 0) + by)) }); }
}
