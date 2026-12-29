import { ChangeDetectionStrategy, Component, computed, input, model, output, signal } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { IDLES, Idle } from '../site-day.api';
import { idleText, num } from '../site-day-words';
import { DraftWorker, MARKS, crewSay, marked, rained } from './crew-words';
import { CrewMark } from './crew.api';
import { ArabicComponent } from '@app/shared/ui/arabic.component';

/** T216 « Nos gens » on the sheet of the day (PT-10): everybody is proposed present; one touch says who is absent or came half a day. */
@Component({
  selector: 'app-crew-people',
  imports: [ArabicComponent, ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section aria-labelledby="crew-title">
      <header><h3 id="crew-title">Nos gens @if (workers().length) { <small aria-live="polite">{{ say() }}</small> }<hydra-ar [of]="'Nos gens'" /></h3>
        @if (workers().length) { <hydra-button kind="quiet" icon="stop" label="Pluie : 0 h pour tous" (press)="rain()" /><hydra-button kind="quiet" icon="ok" label="Tous présents" [disabled]="!someAway()" why="Tous sont déjà présents." (press)="all()" /> }</header>
      <ul>
        @for (w of workers(); track w.name; let i = $index) {
          <li [class.gone]="w.mark === 'ABSENT'">
            <span class="who"><strong>{{ w.name }}</strong><small>{{ w.trade }}@if (w.mark !== 'ABSENT' && !w.more) { · <button type="button" (click)="patch(i, { more: true })" [attr.aria-label]="'Changer les heures de ' + w.name">{{ w.hours }} h{{ w.idle ? ', ' + idle(w.idle).toLowerCase() : '' }}</button> }</small></span>
            <span class="marks" role="radiogroup" [attr.aria-label]="w.name">
              @for (m of marks; track m.value) {
                <button type="button" role="radio" [attr.aria-checked]="w.mark === m.value" [class]="m.value" [class.on]="w.mark === m.value" (click)="mark(i, m.value)">{{ m.label }}<hydra-ar [of]="m.label" /></button>
              }
            </span>
            @if (w.more && w.mark !== 'ABSENT') {
              <span class="more"><label>Heures <input class="hy-input" inputmode="decimal" [value]="w.hours" (input)="patch(i, { hours: $any($event.target).value })" /></label>
                @if (stopped(w)) { <label>Pourquoi <select class="hy-input" (change)="patch(i, { idle: $any($event.target).value })"><option value="">Choisir…</option>@for (r of idles; track r.value) { <option [value]="r.value" [selected]="r.value === w.idle">{{ r.label }}</option> }</select></label> }
                <hydra-button kind="quiet" icon="remove" label="Retirer de la fiche" (press)="drop(i)" /></span>
            }
          </li>
        }
      </ul>
      @if (adding() || !workers().length) {
        <div class="add">
          <input #n class="hy-input" maxlength="60" aria-label="Nom utilisé sur le chantier" placeholder="Prénom ou surnom" [value]="name()" (input)="name.set(n.value)" (keydown.enter)="$event.preventDefault(); add()" />
          <input #t class="hy-input" maxlength="60" list="crew-trades" aria-label="Son métier" placeholder="Son métier" [value]="trade()" (input)="trade.set(t.value)" (keydown.enter)="$event.preventDefault(); add()" />
          <datalist id="crew-trades">@for (x of trades(); track x) { <option [value]="x"></option> }</datalist>
          <hydra-button icon="add" label="Ajouter" (press)="add()" />
          <small>Le nom et le métier seulement. Pas les ouvriers d'un sous-traitant.</small>
          @if (wrong()) { <p role="alert"><hydra-icon name="refused" /> {{ wrong() }}</p> }
        </div>
      } @else { <div><hydra-button icon="add" label="Ajouter une personne" (press)="adding.set(true)" /></div> }
    </section>
  `,
  styles: `
    section { display: grid; gap: var(--hy-2); }
    header { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-2); }
    h3, p { margin: 0; }
    h3 { font-size: var(--hy-text); }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 500; }
    ul { margin: 0; padding: 0; list-style: none; border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    ul:empty { display: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-1) var(--hy-3); padding: var(--hy-2) var(--hy-3); }
    li + li { border-top: 1px solid var(--hy-line); }
    .who { display: grid; flex: 1 1 130px; min-width: 0; overflow-wrap: anywhere; }
    .gone strong { color: var(--hy-ink-2); text-decoration: line-through; }
    .who button { min-height: 28px; padding: 0 var(--hy-1); border: 0; background: none; color: var(--hy-brand); font: inherit; text-decoration: underline; cursor: pointer; }
    .marks { display: flex; flex: 0 1 auto; border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); overflow: hidden; }
    .marks button { min-height: 48px; padding: 0 var(--hy-3); border: 0; background: var(--hy-surface); color: var(--hy-ink-2); font: 600 var(--hy-text-s)/1.2 var(--hy-font); cursor: pointer; }
    .marks button + button { border-inline-start: 1px solid var(--hy-field-line); }
    .marks .on.PRESENT { background: var(--hy-ok-soft); color: var(--hy-ok); }
    .marks .on.HALF { background: var(--hy-info-soft); color: var(--hy-ink); }
    .marks .on.ABSENT { background: var(--hy-wait-soft); color: var(--hy-wait); }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; }
    .more { display: flex; flex: 1 1 100%; flex-wrap: wrap; align-items: center; gap: var(--hy-3); }
    .more input { width: 72px; text-align: end; } .more select { width: auto; }
    .add { display: grid; grid-template-columns: 1fr 1fr auto; gap: var(--hy-2); align-items: center; }
    .add small, .add p { grid-column: 1 / -1; }
    p { display: flex; gap: var(--hy-1); color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 480px) { li { padding-block: var(--hy-1) var(--hy-2); } .who { display: flex; flex-wrap: wrap; align-items: baseline; column-gap: var(--hy-2); } .marks { flex: 1 1 100%; } .marks button { flex: 1; } .add { grid-template-columns: 1fr; } }
  `,
})
export class CrewPeopleComponent {
  readonly workers = model.required<DraftWorker[]>();
  readonly trades = input<readonly string[]>([]);
  /** The trade of somebody just added: the form takes one off the number typed for it. */
  readonly added = output<string>();
  protected readonly marks = MARKS;
  protected readonly adding = signal(false);
  protected readonly name = signal('');
  protected readonly trade = signal('');
  protected readonly wrong = signal('');
  protected readonly say = computed(() => crewSay(this.workers()));
  protected readonly someAway = computed(() => this.workers().some(w => w.mark !== 'PRESENT' || !!w.idle));

  protected readonly idles = IDLES;
  protected readonly idle = (i: Idle) => idleText(i);
  /** PT-4b: zero hours asks for its reason. */
  protected readonly stopped = (w: DraftWorker) => num(w.hours) === 0;
  protected rain(): void { this.workers.update(all => all.map(rained)); }
  protected mark(i: number, mark: CrewMark): void { this.workers.update(all => all.map((w, x) => x === i ? marked(w, mark) : w)); }
  protected all(): void { this.workers.update(all => all.map(w => w.mark === 'PRESENT' && !w.idle ? w : marked(w, 'PRESENT'))); }
  protected patch(i: number, change: Partial<DraftWorker>): void { this.workers.update(all => all.map((w, x) => x === i ? { ...w, ...change } : w)); }
  protected drop(i: number): void { this.workers.update(all => all.filter((_, x) => x !== i)); }

  protected add(): void {
    const name = this.name().trim(), trade = this.trade().trim();
    if (name.length < 2) { this.wrong.set('Écrivez le nom utilisé sur le chantier.'); return; }
    if (trade.length < 2) { this.wrong.set(`Dites le métier de ${name}.`); return; }
    if (this.workers().some(w => w.name.toLowerCase() === name.toLowerCase())) { this.wrong.set(`${name} est déjà sur la fiche. Ajoutez un surnom si c'est une autre personne.`); return; }
    this.wrong.set('');
    this.name.set('');
    this.adding.set(true);
    this.workers.update(all => [...all, marked({ name, trade, mark: 'PRESENT', hours: '' }, 'PRESENT')]);
    this.added.emit(trade);
  }
}
