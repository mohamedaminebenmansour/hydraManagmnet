import { CdkDrag, CdkDragDrop, CdkDropList, CdkDropListGroup } from '@angular/cdk/drag-drop';
import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { ForecastLine, ForecastPlan, Move } from './forecast.api';
import { SOURCES, axis, day, lineNote, shortMoney, weekState, weekText } from './forecast-words';

/** Cards shown under a week; the others are in the lines of the week. */
const CARDS = 3;

/**
 * The 13 weeks as a picture (docs/modules/cash/prevision-13-semaines.md §4.1, PV11): one column per week, the minimum as a line, the lowest week named.
 * A card dragged to another week, or moved with the buttons, asks for a trial. It decides nothing: the page asks the server, and nothing is stored.
 */
@Component({
  selector: 'app-forecast-chart',
  imports: [ButtonComponent, CdkDrag, CdkDropList, CdkDropListGroup, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './forecast-chart.component.html',
  styleUrl: './forecast-chart.component.scss',
})
export class ForecastChartComponent {
  /** What is drawn: the forecast, or the trial. */
  readonly plan = input.required<ForecastPlan>();
  /** The forecast itself: its balances stay as a mark behind a trial. */
  readonly real = input.required<ForecastPlan>();
  readonly busy = input(false);
  readonly move = output<Move>();
  readonly week = output<number>();

  protected readonly picked = signal<string | null>(null);
  private readonly pointed = signal<number | null>(null);

  protected readonly known = computed(() => this.plan().start != null);
  protected readonly trial = computed(() => this.plan() !== this.real());
  protected readonly ticks = computed(() => axis([...this.plan().weeks, ...this.real().weeks].map(w => w.end ?? 0).concat(this.plan().minimum)));
  private readonly span = computed(() => { const t = this.ticks(); return { lo: t[0], size: t.at(-1)! - t[0] }; });
  protected readonly columns = computed(() => {
    const p = this.plan(), zero = this.at(0);
    return p.weeks.map((w, i) => {
      const at = this.at(w.end ?? 0), before = this.real().weeks[i].end;
      const lines = p.lines.filter(l => l.week === w.n && !l.noAmount).sort((a, b) => (b.in ?? b.out ?? 0) - (a.in ?? a.out ?? 0));
      return {
        ...w, low: p.low?.week === w.n, state: weekState(w.end, p.low), bottom: Math.min(at, zero), height: Math.abs(at - zero), under: at < zero,
        before: this.trial() && before != null && before !== w.end ? this.at(before) : null, cards: lines.slice(0, CARDS), more: lines.length - CARDS,
        say: `Semaine ${w.n}, ${weekText(w.from, w.to)} : entrées ${moneyText(w.in)}, sorties ${moneyText(w.out)}, fin de semaine ${moneyText(w.end)} TND`,
      };
    });
  });
  /** The week pointed at, else the lowest one: its exact figures are written above the picture. */
  protected readonly told = computed(() => this.columns()[(this.pointed() ?? this.plan().low?.week ?? 1) - 1]);
  protected readonly movable = computed(() => this.plan().lines.filter(l => l.movable));
  protected readonly line = computed(() => this.movable().find(l => l.key === this.picked()) ?? null);

  protected readonly money = moneyText;
  protected readonly short = shortMoney;
  protected readonly dates = weekText;
  protected readonly day = day;

  /** Height of an amount in the picture, in %. */
  protected at(amount: number): number {
    const { lo, size } = this.span();
    return ((amount - lo) / size) * 100;
  }

  protected point(week: number | null): void { this.pointed.set(week); }

  protected pick(key: string): void { this.picked.set(key || null); }

  /** On a card there is room for « FA-101 », not for « Facture FA-101 »; the whole name is in its title. */
  protected name(l: ForecastLine): string { return l.source === 'FACTURE' ? l.label.replace(/^Facture /, '') : l.source === 'ORDER' ? l.label.replace(/ sans facture/, '') : l.label; }

  protected sayLine(l: ForecastLine): string {
    const note = lineNote(l);
    return `${l.label}${l.who ? ', ' + l.who : ''} : ${l.in != null ? 'entrée' : 'sortie'} ${moneyText(l.in ?? l.out)} TND, ${SOURCES[l.source]}${note ? ', ' + note : ''}`
      + (l.movable ? '' : ', date fixe');
  }

  protected drop(e: CdkDragDrop<number, number, ForecastLine>): void {
    if (e.container === e.previousContainer) return;
    this.to(e.item.data, e.container.data);
  }

  protected to(l: ForecastLine, week: number): void {
    if (this.busy() || week < 1 || week > this.plan().weeks.length) return;
    this.picked.set(l.key);
    this.move.emit({ key: l.key, week });
  }
}
