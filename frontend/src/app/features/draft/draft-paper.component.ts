import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';
import { DraftPaper } from './month-papers.api';

const STATE: Record<DraftPaper['state'], { label: string; tone: Tone }> = {
  READY: { label: 'À préparer', tone: 'wait' }, DRAFT: { label: 'Brouillon', tone: 'info' }, NOTHING: { label: 'Rien de nouveau', tone: 'ok' }, LATER: { label: 'Déjà fait', tone: 'ok' },
};
const QTY = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 4 });

/** One contract of « Papiers du mois »: what its next paper holds, line by line, and what is missing (PM2, PM6, PM7). */
@Component({
  selector: 'app-draft-paper',
  imports: [ButtonComponent, IconComponent, MoneyComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let p = paper();
    <article [attr.aria-label]="kind() + ', ' + p.name">
      <header>
        <h2><bdi>{{ p.name }}</bdi><small>{{ kind() }} · {{ p.reference }}</small></h2>
        <hydra-status [tone]="state().tone" [label]="state().label" />
        @if (p.lines.length) { <strong><hydra-money [value]="p.amount" [signed]="p.amount < 0" />&ngsp;<small>{{ p.basis }}</small></strong> }
      </header>
      <p>{{ story() }}</p>
      @if (p.left != null) { <p>@if (p.left < 0) { Il a reçu de trop aujourd'hui : } @else { Reste à lui payer aujourd'hui, sans ce papier : } <b><hydra-money [value]="p.left < 0 ? -p.left : p.left" /></b></p> }
      @if (p.lines.length) {
        <ol>@for (l of p.lines; track $index) {
          <li><span class="what">{{ l.label }}</span><span class="take">{{ l.take > 0 ? '+' : '−' }} {{ qty(l.take) }} {{ l.unit }}</span><small>{{ quantity(l.before) }} → {{ quantity(l.after) }} {{ l.unit }}, à <hydra-money [value]="l.price" /></small><b><hydra-money [value]="l.amount" [signed]="l.amount < 0" /></b></li>
        }</ol>
      }
      @if (why()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ why() }}</p> }
      @if (p.missing.length) {
        <section aria-label="Ce qui manque"><h3>Ce qui manque ({{ p.missing.length }})</h3><ul>@for (m of p.missing; track $index) { <li [class.bad]="m.stops"><hydra-icon [name]="m.stops ? 'refused' : 'late'" /> <span>{{ m.text }}@if (m.stops) { <b>&ngsp;Le papier ne passera pas sans cela.</b> }</span></li> }</ul></section>
      }
      <div class="acts">
        @if (p.state === 'READY') { <hydra-button kind="main" icon="work" label="Préparer le brouillon" [busy]="busy()" (press)="prepare.emit()" /> }
        <hydra-button [kind]="p.state === 'DRAFT' ? 'main' : 'quiet'" icon="open" [label]="p.state === 'DRAFT' ? 'Ouvrir le brouillon' : 'Voir le contrat'" [link]="(p.client ? '/marches/' : '/sous-traitants/') + p.id" [params]="{ onglet: p.client ? 'decomptes' : 'attachements' }" />
      </div>
    </article>
  `,
  styles: `
    article { display: grid; gap: var(--hy-3); grid-template-columns: minmax(0, 1fr); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    header { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); } h2 { flex: 1 1 220px; margin: 0; font-size: var(--hy-text-l); overflow-wrap: anywhere; } h3 { margin: 0 0 var(--hy-1); font-size: var(--hy-text); } h2 small { display: block; }
    strong { font-size: var(--hy-text-l); font-variant-numeric: tabular-nums; } small, p { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; } p { margin: 0; }
    ol, ul { display: grid; margin: 0; padding: 0; list-style: none; } ol li { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: 0 var(--hy-3); padding: var(--hy-2) 0; border-top: 1px solid var(--hy-line); }
    .what { font-weight: 600; overflow-wrap: anywhere; } .take, ol b { text-align: end; font-variant-numeric: tabular-nums; white-space: nowrap; }
    ul { gap: var(--hy-1); } ul li { display: flex; gap: var(--hy-2); align-items: flex-start; color: var(--hy-wait); } ul .bad, p.bad { color: var(--hy-bad); font-weight: 600; } ul span { min-width: 0; overflow-wrap: anywhere; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    @media (min-width: 900px) { ol li { grid-template-columns: minmax(0, 1fr) 260px 130px 140px; } ol li .take { order: 2; } ol li small { order: 1; align-self: center; } ol li b { order: 3; } }
  `,
})
export class DraftPaperComponent {
  readonly paper = input.required<DraftPaper>();
  readonly busy = input(false);
  /** What the server refused, in its words. */
  readonly why = input('');
  readonly prepare = output<void>();
  protected readonly kind = computed(() => this.paper().client ? 'Décompte du client' : 'Attachement du sous-traitant');
  protected readonly state = computed(() => STATE[this.paper().state]);
  protected readonly story = computed(() => {
    const p = this.paper(), one = p.client ? 'décompte' : 'attachement', last = p.last ? `Dernier ${one} : n°${p.last.number}, jusqu'au ${dateText(p.last.end)}.` : `Aucun ${one} avant.`;
    return p.draft ? `Brouillon n°${p.draft.number}, jusqu'au ${dateText(p.draft.end)}. Il ne compte pas tant qu'il n'est pas ${p.client ? 'émis' : 'validé'}.` : last;
  });
  protected qty(v: number): string { return QTY.format(Math.abs(v)); }
  protected quantity(v: number): string { return QTY.format(v); }
}
