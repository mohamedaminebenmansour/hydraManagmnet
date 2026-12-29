import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { qty } from '../site-day-words';
import { CrewDay, CrewPersonRow, CrewPersons } from './crew.api';
import { dayLetter, dayNumber, isSunday, markSay, markText, personSay } from './crew-words';

/** T217: the month of each of our people. A grid on a computer, one line per person on a phone; printed, it has a place to sign. */
@Component({
  selector: 'app-crew-persons',
  imports: [ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="scroll"><table>
      <caption class="sr">Présence de chaque personne, jour par jour</caption>
      <thead><tr><th scope="col" class="who">Nom</th>
        @for (d of days(); track d.day) { <th scope="col" [class.sun]="sunday(d.day)"><small>{{ letter(d.day) }}</small>{{ number(d.day) }}</th> }
        <th scope="col" class="end">Jours</th><th scope="col" class="end">Absent</th><th scope="col" class="end">Heures</th><th scope="col" class="sign">Signature</th></tr></thead>
      <tbody>
        @for (p of page().items; track p.id) {
          <tr><th scope="row" class="who">{{ p.name }}<small>{{ p.trade }}</small></th>
            @for (d of days(); track d.day) { <td [class.sun]="sunday(d.day)" [class.half]="of(p, d) === 0.5" [class.gone]="text(p, d.day) === 'A'" [title]="say(p, d.day)">{{ text(p, d.day) }}</td> }
            <td class="end">{{ num(p.days) }}</td><td class="end">{{ p.absences || '' }}</td><td class="end">{{ num(p.hours) }}</td><td class="sign"></td></tr>
        }
      </tbody>
    </table></div>
    <ul>@for (p of page().items; track p.id) { <li><strong>{{ p.name }}</strong><small>{{ p.trade }}</small><span>{{ line(p) }}</span></li> }</ul>
    <p class="key"><span>1 : présent</span><span><i class="half"></i> ½ : demi-journée</span><span><i class="gone"></i> A : absent</span><span>HYDRA compte les jours et les heures. Il ne calcule ni salaire ni heures supplémentaires.</span></p>
    @if (page().total > page().size) {
      <div class="pages"><hydra-button icon="back" label="Avant" [disabled]="!page().page" (press)="go.emit(page().page - 1)" /><span>Page {{ page().page + 1 }} sur {{ pages() }}</span>
        <hydra-button icon="open" label="Après" [disabled]="page().page + 1 >= pages()" (press)="go.emit(page().page + 1)" /></div>
    }
  `,
  styles: `
    .scroll { overflow-x: auto; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    table { width: 100%; border-collapse: collapse; font-variant-numeric: tabular-nums; }
    th, td { min-width: 23px; padding: var(--hy-2) 1px; border-bottom: 1px solid var(--hy-line); text-align: center; font-size: var(--hy-text-s); }
    td + td, th + th { border-inline-start: 1px solid var(--hy-line); }
    tbody tr:last-child > * { border-bottom: 0; }
    th small { display: block; color: var(--hy-ink-2); font-weight: 400; }
    .who { position: sticky; inset-inline-start: 0; min-width: 130px; padding: var(--hy-2) var(--hy-3); background: var(--hy-surface); text-align: start; overflow-wrap: anywhere; }
    .end { padding: var(--hy-2); text-align: end; font-weight: 700; }
    .sun { background: var(--hy-ground); color: var(--hy-ink-2); }
    .half { background: var(--hy-info-soft); }
    .gone { background: var(--hy-wait-soft); color: var(--hy-wait); font-weight: 700; }
    .sign, ul { display: none; }
    ul { margin: 0; padding: 0; list-style: none; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    li { display: flex; flex-wrap: wrap; align-items: baseline; gap: 0 var(--hy-2); padding: var(--hy-3); }
    li + li { border-top: 1px solid var(--hy-line); }
    li span { flex: 1 1 100%; }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .key, .key span, .pages { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-4); }
    .key { margin: var(--hy-2) 0 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .key span { gap: var(--hy-1); }
    .key i { width: 16px; height: 16px; border: 1px solid var(--hy-line); }
    .pages { margin-top: var(--hy-3); }
    .sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    @media (max-width: 900px) { .scroll { display: none; } ul { display: block; } }
    @media print { .scroll { display: block; overflow: visible; } .sign { display: table-cell; min-width: 110px; } ul, .pages { display: none; } tr { break-inside: avoid; } }
  `,
})
export class CrewPersonsComponent {
  readonly page = input.required<CrewPersons>();
  readonly days = input.required<readonly CrewDay[]>();
  readonly go = output<number>();
  protected readonly sunday = isSunday;
  protected readonly letter = dayLetter;
  protected readonly number = dayNumber;
  protected readonly num = qty;
  protected readonly text = markText;
  protected readonly say = markSay;
  protected readonly line = personSay;
  protected of(p: CrewPersonRow, d: CrewDay): number | undefined { return p.marks.find(m => m.day === d.day)?.days; }
  protected pages(): number { return Math.ceil(this.page().total / this.page().size); }
}
