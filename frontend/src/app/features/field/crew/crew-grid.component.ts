import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { qty } from '../site-day-words';
import { CrewCell, CrewDay, CrewMonth, CrewRow } from './crew.api';
import { cellSay, cellText, dayLetter, dayNumber, dayShort, isSunday } from './crew-words';

/** T214: the month as in the notebook of the chantier: one line per trade, one column per day. A press on a day opens it. */
@Component({
  selector: 'app-crew-grid',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="scroll"><table>
      <caption class="sr">Personnes par métier et par jour</caption>
      <thead><tr><th scope="col" class="who">Métier</th>
        @for (d of page().days; track d.day) {
          <th scope="col" [class.sun]="sunday(d.day)" [class.miss]="d.missing"><button type="button" [title]="d.missing ? short(d.day) + ' : pas de fiche, touchez pour l\\'écrire' : short(d.day)"
            [attr.aria-label]="short(d.day) + (d.missing ? ', pas de fiche' : '')" (click)="pick.emit(d)"><small>{{ letter(d.day) }}</small>{{ number(d.day) }}@if (d.missing) { <em>!</em> }</button></th>
        }
        <th scope="col" class="end">Journées</th><th scope="col" class="end">Heures</th></tr></thead>
      <tbody>
        @for (r of page().rows; track r.name + r.team) {
          <tr><th scope="row" class="who">{{ r.name }}@if (r.team) { <small>{{ r.team }}</small> }</th>
            @for (d of page().days; track d.day) {
              <td [class.sun]="sunday(d.day)" [class.miss]="d.missing" [class.idle]="!!cell(r, d)?.idle" [title]="cell(r, d) ? say(r, d, cell(r, d)) : ''">{{ text(cell(r, d)) }}</td>
            }
            <td class="end">{{ num(r.personDays) }}</td><td class="end">{{ num(r.hours) }}</td></tr>
        }
      </tbody>
      <tfoot><tr><th scope="row" class="who">Total</th>
        @for (d of page().days; track d.day) { <td [class.sun]="sunday(d.day)" [class.miss]="d.missing">{{ total(d) }}</td> }
        <td class="end">{{ num(page().personDays) }}</td><td class="end">{{ num(page().hours) }}</td></tr></tfoot>
    </table></div>
    <p class="key"><span><i class="miss"></i> Pas de fiche ce jour</span><span><i class="idle"></i> Des personnes sans travail (pluie, panne, attente)</span></p>
  `,
  styles: `
    .scroll { overflow-x: auto; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    table { width: 100%; border-collapse: collapse; font-variant-numeric: tabular-nums; }
    th, td { padding: var(--hy-2) 1px; border-bottom: 1px solid var(--hy-line); text-align: center; font-size: var(--hy-text-s); min-width: 23px; }
    td + td, th + th { border-inline-start: 1px solid var(--hy-line); }
    tfoot th, tfoot td { border-bottom: 0; font-weight: 700; }
    .who { position: sticky; inset-inline-start: 0; min-width: 130px; padding: var(--hy-2) var(--hy-3); background: var(--hy-surface); text-align: start; overflow-wrap: anywhere; }
    .who small { display: block; font-weight: 400; color: var(--hy-ink-2); }
    .end { padding: var(--hy-2); text-align: end; font-weight: 700; }
    .sun { background: var(--hy-ground); color: var(--hy-ink-2); }
    .miss { background: var(--hy-wait-soft); color: var(--hy-wait); }
    .idle { background: var(--hy-info-soft); }
    button { display: grid; width: 100%; padding: var(--hy-1) 0; border: 0; background: none; color: inherit; font: inherit; font-weight: 700; cursor: pointer; }
    button small { font-weight: 400; }
    button em { font-style: normal; }
    button:focus-visible { outline: 3px solid var(--hy-focus); }
    .key { display: flex; flex-wrap: wrap; gap: var(--hy-2) var(--hy-4); margin: var(--hy-2) 0 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .key span { display: flex; align-items: center; gap: var(--hy-1); }
    .key i { width: 16px; height: 16px; border: 1px solid var(--hy-line); }
    .sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
  `,
})
export class CrewGridComponent {
  readonly page = input.required<CrewMonth>();
  readonly pick = output<CrewDay>();
  protected readonly sunday = isSunday;
  protected readonly letter = dayLetter;
  protected readonly number = dayNumber;
  protected readonly short = dayShort;
  protected readonly num = qty;
  protected readonly text = cellText;
  protected readonly say = cellSay;
  protected cell(r: CrewRow, d: CrewDay): CrewCell | undefined { return r.cells.find(c => c.day === d.day); }
  /** The rows in view, so the foot is always the sum of what is read above it. */
  protected total(d: CrewDay): string { const n = this.page().rows.reduce((s, r) => s + (this.cell(r, d)?.people ?? 0), 0); return n ? qty(n) : ''; }
}
