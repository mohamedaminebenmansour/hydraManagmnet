import { ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { longDay, qty, todayInTunis } from '../field/site-day-words';
import { monthName, monthPlus } from '../field/workforce.component';
import { ContractMonth, ContractSiteApi, SiteDay, SiteDone, SiteLine } from './site.api';

const STOP = { BREAKDOWN: 'en panne', WAITING: 'en attente', RAIN: 'arrêt, pluie' } as const;

/** « 4 Poseur, 8 h », « Pelle 1, 6 h », « Pelle 1, en panne ». */
export function lineSay(l: SiteLine): string {
  const what = l.machine && l.quantity === 1 ? l.name : `${qty(l.quantity)} ${l.name}`;
  return `${what}, ${l.idle ? STOP[l.idle] : l.machine || l.quantity === 1 ? qty(l.hours) + ' h' : qty(l.hours) + ' h en tout'}`;
}
export function doneSay(w: SiteDone): string { return `${qty(w.quantity)} ${w.unit.toLowerCase()} : ${w.label}`; }
/** SC4: no sheet is said, never « absent ». */
export function emptySay(d: SiteDay): string { return d.what === 'NO_SHEET' ? 'Pas de fiche' : 'Une fiche, rien d\'écrit sur lui'; }

/** T352 (sur-le-chantier.md) « Sur le chantier », on the page of a contract: his people by trade, his machines, what was accepted, day by day. Facts only, no judgement. */
@Component({
  selector: 'app-contract-site',
  imports: [ButtonComponent, EmptyComponent, ErrorComponent, LoadingComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire ce mois." (retry)="load(asked())" /> }
    @else if (read(); as p) {
      <div class="month" role="group" aria-label="Mois">
        <hydra-button icon="back" label="Avant" [disabled]="p.month <= p.firstMonth" (press)="load(plus(p.month, -1))" /><strong aria-live="polite">{{ name(p.month) }}</strong>
        <hydra-button icon="open" label="Après" [disabled]="p.month >= now" (press)="load(plus(p.month, 1))" />
      </div>
      @if (p.summary) { <p class="sum">{{ p.summary }}</p> }
      @else { <hydra-empty icon="team" text="Rien d'écrit sur lui ce mois-ci. Ses hommes et ses engins viennent des fiches du jour." /> }
      @if (p.people.length || p.machines.length || p.works.length) {
        <div class="parts">
          @if (p.people.length) {
            <section aria-label="Ses hommes"><h2>Ses hommes</h2>
              <table><thead><tr><th scope="col">Métier</th><th scope="col" class="n">Jours</th><th scope="col" class="n">Présences</th><th scope="col" class="n">Heures</th></tr></thead>
                <tbody>@for (r of p.people; track r.name) { <tr><th scope="row"><bdi>{{ r.name }}</bdi>@for (s of r.stops; track s) { <small>{{ s }}</small> }</th><td class="n">{{ r.worked }}</td><td class="n">{{ num(r.people!) }}</td><td class="n">{{ num(r.hours) }}</td></tr> }</tbody></table></section>
          }
          @if (p.machines.length) {
            <section aria-label="Ses engins"><h2>Ses engins</h2>
              <table><thead><tr><th scope="col">Engin</th><th scope="col" class="n">Jours</th><th scope="col" class="n">Heures</th></tr></thead>
                <tbody>@for (r of p.machines; track r.name) { <tr><th scope="row"><bdi>{{ r.name }}</bdi>@for (s of r.stops; track s) { <small>{{ s }}</small> }</th><td class="n">{{ r.worked }}</td><td class="n">{{ num(r.hours) }}</td></tr> }</tbody></table></section>
          }
          @if (p.works.length) {
            <section aria-label="Son travail accepté"><h2>Son travail accepté</h2>
              <table><thead><tr><th scope="col">Travail</th><th scope="col" class="n">Quantité</th></tr></thead>
                <tbody>@for (w of p.works; track $index) { <tr><th scope="row"><bdi>{{ w.label }}</bdi></th><td class="n">{{ num(w.quantity) }} {{ w.unit.toLowerCase() }}</td></tr> }</tbody></table></section>
          }
        </div>
      }
      @if (p.summary) {
        <section aria-label="Jour par jour"><h2>Jour par jour</h2>
          <ul>@for (d of p.days; track d.first) {
            <li [class.none]="d.what !== 'HIM'">
              @if (d.what === 'HIM') {
                @if (p.sheets) { <a [routerLink]="['/fiches', p.projectId, d.first]">{{ long(d.first) }}</a> } @else { <b>{{ long(d.first) }}</b> }
                <span>@for (l of d.lines; track $index) { <span class="one">{{ line(l) }}</span> } @for (w of d.works; track $index) { <span class="one ok">{{ done(w) }}</span> }</span>
              } @else { <span>{{ d.first === d.last ? long(d.first) : 'Du ' + day(d.first) + ' au ' + day(d.last) }}</span> <span>{{ empty(d) }}</span> }
            </li>
          }</ul></section>
        <p class="hint">Lu dans les fiches du jour et dans les quantités acceptées. Rien n'est déduit d'ici. Notre matériel prêté est dans « Déductions ».</p>
      }
    } @else { <hydra-loading /> }
  `,
  styles: `
    :host, section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); align-content: start; }
    h2, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    .month { display: flex; gap: var(--hy-2); align-items: center; }
    .month strong { min-width: 9em; text-align: center; }
    .sum { font-size: var(--hy-text-l); font-weight: 700; }
    .parts { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 320px), 1fr)); gap: var(--hy-5) var(--hy-6); }
    table { width: 100%; border-collapse: collapse; }
    th, td { padding: var(--hy-2) var(--hy-1); border-bottom: 1px solid var(--hy-line); text-align: start; font-weight: 500; overflow-wrap: anywhere; }
    thead th, small, .hint, .none { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    small { display: block; }
    .n { text-align: end; font-variant-numeric: tabular-nums; white-space: nowrap; }
    ul { padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(150px, 220px) minmax(0, 1fr); gap: var(--hy-1) var(--hy-4); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    .one { display: block; overflow-wrap: anywhere; }
    .ok { font-weight: 600; }
    a { color: var(--hy-brand-strong); font-weight: 600; }
    @media (max-width: 560px) { li { grid-template-columns: minmax(0, 1fr); } li a { min-height: var(--hy-touch); display: inline-flex; align-items: center; } .month { justify-content: space-between; } .month strong { min-width: 0; } }
  `,
})
export class ContractSiteComponent {
  readonly contract = input.required<string>();
  private readonly api = inject(ContractSiteApi);
  private request?: Subscription;
  protected readonly now = todayInTunis().slice(0, 7);
  protected readonly read = signal<ContractMonth | null>(null);
  protected readonly failed = signal(false);
  protected readonly asked = signal<string | null>(null);
  protected readonly name = monthName;
  protected readonly plus = monthPlus;
  protected readonly num = qty;
  protected readonly day = dateText;
  protected readonly long = longDay;
  protected readonly line = lineSay;
  protected readonly done = doneSay;
  protected readonly empty = emptySay;

  constructor() { effect(() => { this.contract(); untracked(() => { this.read.set(null); this.load(null); }); }); }

  /** The old month stays on the screen until the new one is there. */
  protected load(month: string | null): void {
    this.asked.set(month);
    this.failed.set(false);
    this.request?.unsubscribe();
    this.request = this.api.month(this.contract(), month).subscribe({ next: p => this.read.set(p), error: () => this.failed.set(true) });
  }
}
