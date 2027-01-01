import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { addDays, longDay, qty, todayInTunis } from './site-day-words';
import { monthName, monthPlus } from './workforce.component';
import { Tab, TabsComponent } from '@app/shared/ui/tabs.component';
import { ReportColumnsComponent } from './report-columns.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** One quantity: counted, or apart because nobody checked it yet. */
export interface ReportPiece { entryId: string; day: string; number: string | null; article: string; unit: string | null; quantity: number | null; where: string | null }

/** The columns of « Travaux faits », in the order and with the words of the company (T377). */
export type ReportColumnKey = 'NUMBER' | 'ARTICLE' | 'UNIT' | 'PLANNED' | 'BEFORE' | 'DONE' | 'SINCE' | 'LEFT' | 'PART';
export interface ReportColumn { key: ReportColumnKey; label: string; number: boolean }
/** What the sheets of the day say: the hours day by day, the rain, what was broken. */
export interface ReportSaid {
  days: { day: string; peopleHours: number; machineHours: number }[];
  conditions: { family: string; label: string; days: string[] }[];
  idle: { kind: string; name: string; reason: string; days: string[] }[];
}
type Work = MonthReport['works'][number];

/** Mirrors tn.hydra.report.SiteReport, for a day, a week or a month. */
export interface MonthReport {
  company: string; projectId: string; project: string; client: string | null; month: string; waiting: number; sheets: number; peopleHours: number; machineHours: number; daysStopped: number;
  works: { article: string; unit: string | null; month: number; since: number; planned: number | null; number?: string | null }[];
  hours: { kind: 'PEOPLE' | 'MACHINE'; name: string; hours: number }[];
  stops: { cause: string; from: string; to: string | null; place: string | null; days: number }[];
  tests: { name: string; article: string; day: string; conform: boolean }[] | null;
  materials: { item: string; unit: string; quantity: number }[] | null;
  photos: { url: string; title: string; day: string; proof?: string }[];
  pieces?: ReportPiece[]; waits?: ReportPiece[]; closed?: { day: string; by: string; at: string }[];
  said?: ReportSaid; columns?: ReportColumn[];
}

const WEEK = 'semaine-', NAMES = { DAY: 'Jour', WEEK: 'Semaine', MONTH: 'Mois' } as const;
/** The address of the week of this day: its Monday. */
function weekOf(day: string): string { return WEEK + addDays(day, -((new Date(day + 'T12:00:00Z').getUTCDay() + 6) % 7)); }

/** T245, T376, T377 « Rapport » (docs/modules/field/rapport-du-mois.md): the day, the week or the month of a chantier on paper, for the client or the direction. Nobody types it. Read only, no amount. */
@Component({
  selector: 'app-month-report',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, IconComponent, PageComponent, ReportColumnsComponent, RouterLink, TabsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page [title]="title()" [sub]="data()?.project ?? ''">
      <div ngProjectAs="[action]" class="noprint acts">
        <a class="file main" [href]="file('pdf')" target="_blank" rel="noopener"><hydra-icon name="pdf" /> PDF</a>
        <a class="file" [href]="file('excel')"><hydra-icon name="export" /> Excel</a>
        <hydra-button icon="document" label="Imprimer" [disabled]="!data()" why="Le rapport arrive." (press)="print()" />
      </div>
      <hydra-tabs class="noprint" label="Rapport" [tabs]="tabs()" [current]="kind()" />
      <nav [attr.aria-label]="'Changer de ' + unit()">
        <hydra-button icon="back" [label]="step(-1)" (press)="go(-1)" />
        @if (period() < last()) { <hydra-button icon="open" [label]="step(1)" (press)="go(1)" /> }
        @if (kind() === 'DAY') { <hydra-button kind="quiet" [link]="'/fiches/' + site() + '/' + period()" label="La journée" /> }
        <hydra-button kind="quiet" link="/fiches" [params]="{ projectId: site() }" label="Toutes les fiches" />
      </nav>
      @if (failed()) { <hydra-error text="Impossible de lire ce rapport." (retry)="load()" /> }
      @else if (data(); as d) {
        <p class="head"><strong>{{ d.company }}</strong>@if (d.client) { <span>Client : {{ d.client }}</span> }</p>
        @if (kind() === 'DAY') { <p class="none">{{ d.closed?.length ? 'Journée finie, dit par ' + d.closed![0].by + ' à ' + d.closed![0].at + '.' : "Personne n'a encore dit que la journée est finie." }}</p> }
        @if (d.waiting) { <p class="wait noprint"><hydra-icon name="late" /> {{ d.waiting }} quantité{{ d.waiting > 1 ? 's' : '' }} envoyée{{ d.waiting > 1 ? 's' : '' }} {{ these() }} n'{{ d.waiting > 1 ? 'ont' : 'a' }} pas encore été acceptée{{ d.waiting > 1 ? 's' : '' }} : {{ d.waiting > 1 ? 'elles ne sont pas comptées' : 'elle n\\'est pas comptée' }}.</p> }
        <section><div class="title"><h2>Travaux faits</h2>@if (settings) { <hydra-button class="noprint" kind="quiet" icon="filter" label="Colonnes" (press)="gear()?.show()" /> }</div>
          @if (d.works.length) {
            <div class="scroll"><table><thead><tr>@for (c of columns(); track c.key) { <th scope="col" [class.n]="c.number">{{ c.label }}</th> }</tr></thead>
              <tbody>@for (w of d.works; track $index) { <tr>@for (c of columns(); track c.key) { <td [class.n]="c.number" [class.name]="c.key === 'ARTICLE'" [class.done]="c.key === 'DONE'" [attr.data-t]="c.label">{{ value(c.key, w) }}</td> }</tr> }</tbody></table></div>
          } @else { <p class="none">Aucune quantité acceptée {{ these() }}.</p> }
        </section>
        @if (kind() === 'DAY' && d.pieces?.length) {
          <section><h2>Où</h2><ul>@for (x of d.pieces; track x.entryId) { <li><span>{{ x.article }}<small>{{ placed(x) }}</small></span><b>{{ num(x.quantity!) }} {{ x.unit }}</b></li> }</ul></section>
        }
        @if (kind() !== 'DAY' && days().length) {
          <section><h2>Jour par jour</h2>
            @for (j of days(); track j.day) {
              <article><h3><a [routerLink]="'/rapport/' + site() + '/' + j.day">{{ weekday(j.day) }}</a>@if (j.said) { <small>{{ j.said }}</small> }</h3>
                @if (j.pieces.length) { <ul>@for (x of j.pieces; track x.entryId) { <li><span>{{ x.article }}<small>{{ x.where ?? 'endroit pas dit' }}</small></span><b>{{ num(x.quantity!) }} {{ x.unit }}</b></li> }</ul> }</article>
            }
          </section>
        }
        @if (d.waits?.length) {
          <section class="apart"><h2><hydra-icon name="late" /> À vérifier, pas compté</h2>
            <ul>@for (x of d.waits; track x.entryId) { <li><span>{{ x.article }}<small>{{ placed(x) }}</small></span><b>{{ x.quantity == null ? 'photo ou note' : num(x.quantity) + ' ' + (x.unit ?? '') }}</b></li> }</ul>
            @if (checks) { <a class="noprint" routerLink="/terrain" [queryParams]="{ projectId: site(), status: 'PENDING' }">Ouvrir les saisies à vérifier</a> }</section>
        }
        <section><h2>Personnes et engins</h2>
          @if (d.sheets) { <p>@if (kind() !== 'DAY') { {{ d.sheets }} jour{{ d.sheets > 1 ? 's' : '' }} avec une fiche : }<strong>{{ num(d.peopleHours) }} heures</strong> de travail, <strong>{{ num(d.machineHours) }} heures</strong> d'engins.</p>
            <ul class="two">@for (h of d.hours; track $index) { <li><span>{{ h.name }}</span><b>{{ num(h.hours) }} h</b></li> }</ul> }
          @else { <p class="none">Aucune fiche du jour {{ these() }}.</p> }
        </section>
        @if (weather().length) {
          <section><h2>Pluie, pannes et conditions</h2>
            <ul>@for (w of weather(); track $index) { <li><span>{{ w.what }}@if (kind() !== 'DAY') { <small>{{ w.when }}</small> }</span>@if (kind() !== 'DAY') { <b>{{ w.days }} j</b> }</li> }</ul></section>
        }
        <section><h2>Arrêts</h2>
          @if (d.stops.length) { <p><strong>{{ d.daysStopped }} jour{{ d.daysStopped > 1 ? 's' : '' }}</strong> d'arrêt {{ these() }}.</p>
            <ul>@for (s of d.stops; track $index) { <li><span>{{ s.cause }}{{ s.place ? ', ' + s.place : '' }}<small>{{ s.to ? 'du ' + day(s.from) + ' au ' + day(s.to) : 'depuis le ' + day(s.from) }}</small></span><b>{{ s.days }} j</b></li> }</ul> }
          @else { <p class="none">Aucun arrêt {{ these() }}.</p> }
        </section>
        @if (d.tests; as t) {
          <section><h2>Essais</h2>
            @if (t.length) { <ul>@for (x of t; track $index) { <li><span>{{ x.name }}<small>{{ x.article }}{{ x.article ? ' · ' : '' }}{{ day(x.day) }}</small></span><b [class.bad]="!x.conform">{{ x.conform ? 'Conforme' : 'Non conforme' }}</b></li> }</ul> }
            @else { <p class="none">Aucun essai {{ these() }}.</p> }
          </section>
        }
        @if (d.materials?.length) {
          <section><h2>Matériel reçu</h2><ul class="two">@for (m of d.materials; track $index) { <li><span>{{ m.item }}</span><b>{{ num(m.quantity) }} {{ m.unit }}</b></li> }</ul></section>
        }
        @if (d.photos.length) {
          <section><h2>Photos</h2><div class="photos">@for (p of d.photos; track p.url) { <figure><img [src]="p.url" [alt]="p.title || 'Photo du chantier'" /><figcaption>{{ day(p.day) }}{{ p.title ? ' · ' + p.title : '' }}@if (p.proof) { <small>{{ p.proof }}</small> }</figcaption></figure> }</div></section>
        }
      } @else { <hydra-loading shape="page" /> }
      @if (settings) { <app-report-columns (saved)="load()" /> }
    </hydra-page>
  `,
  styles: `
    nav { display: flex; flex-wrap: wrap; gap: var(--hy-2); margin-bottom: var(--hy-4); }
    p, h2, ul, figure { margin: 0; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    hydra-tabs { display: block; margin-bottom: var(--hy-3); }
    .file { display: inline-flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-4); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font-weight: 600; text-decoration: none; }
    .main { border-color: var(--hy-brand); background: var(--hy-brand); color: var(--hy-on-brand); }
    a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    .apart { border-style: dashed; }
    .apart a { color: var(--hy-brand); font-weight: 600; }
    .head { display: flex; flex-wrap: wrap; gap: var(--hy-1) var(--hy-4); margin-bottom: var(--hy-3); }
    .wait { display: flex; gap: var(--hy-2); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-ink); }
    section { display: grid; gap: var(--hy-2); margin-top: var(--hy-3); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2 { font-size: var(--hy-text-l); }
    .none, small, figcaption { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    small { display: block; }
    .bad { color: var(--hy-bad); }
    ul { padding: 0; list-style: none; }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(260px, 100%), 1fr)); gap: 0 var(--hy-5); }
    li { display: flex; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    li b, td { white-space: nowrap; font-variant-numeric: tabular-nums; }
    table { width: 100%; border-collapse: collapse; }
    .title { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-2); }
    .scroll { overflow-x: auto; }
    th, td { padding: var(--hy-2); border-bottom: 1px solid var(--hy-line); text-align: start; }
    .n { text-align: end; }
    .name { min-width: 180px; white-space: normal; overflow-wrap: anywhere; }
    .done { font-weight: 700; }
    article { display: grid; gap: var(--hy-1); padding-top: var(--hy-2); }
    h3 { display: flex; flex-wrap: wrap; align-items: baseline; gap: var(--hy-1) var(--hy-3); margin: 0; font-size: var(--hy-text-m, 1rem); }
    h3 a { color: var(--hy-brand); }
    h3 small { font-weight: 400; }
    article ul { padding-inline-start: var(--hy-3); border-inline-start: 3px solid var(--hy-line); }
    thead th { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    .photos { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: var(--hy-3); }
    img { display: block; width: 100%; height: 150px; object-fit: cover; border-radius: var(--hy-r); }
    @media screen and (max-width: 640px) {
      thead { display: none; }
      tr { display: grid; padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
      td { display: flex; justify-content: space-between; gap: var(--hy-3); padding: 2px 0; border: 0; }
      .name { order: -1; font-weight: 600; text-align: end; }
      td::before { flex: none; content: attr(data-t); color: var(--hy-ink-2); font-weight: 400; }
    }
    @media print { nav, .noprint { display: none; } section { padding: var(--hy-2) 0; border: 0; } li, tr, figure { break-inside: avoid; } h2 { break-after: avoid; } .photos { grid-template-columns: repeat(3, 1fr); } }
  `,
})
export class MonthReportComponent {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;
  protected readonly checks = inject(AuthService).can(PERM.FIELD_CHECK);
  private readonly today = todayInTunis();
  protected readonly site = signal('');
  protected readonly gear = viewChild(ReportColumnsComponent);
  protected readonly settings = inject(AuthService).can(PERM.ORG_SETTINGS);
  /** « 2026-03 » is a month, « semaine-2026-03-09 » a week, « 2026-03-10 » a day: the same address as the server. */
  protected readonly period = signal(this.today.slice(0, 7));
  protected readonly kind = computed<'DAY' | 'WEEK' | 'MONTH'>(() => this.period().length === 7 ? 'MONTH' : this.period().startsWith(WEEK) ? 'WEEK' : 'DAY');
  protected readonly last = computed(() => this.kind() === 'MONTH' ? this.today.slice(0, 7) : this.kind() === 'WEEK' ? weekOf(this.today) : this.today);
  protected readonly unit = computed(() => NAMES[this.kind()].toLowerCase());
  protected readonly title = computed(() => {
    const p = this.period();
    return this.kind() === 'MONTH' ? 'Rapport de ' + monthName(p) : this.kind() === 'DAY' ? 'Rapport du ' + longDay(p) : `Rapport de la semaine du ${dateText(p.slice(WEEK.length))} au ${dateText(addDays(p.slice(WEEK.length), 6))}`;
  });
  /** From a month to a day or a week: today when it is in it, else its last day. */
  protected readonly tabs = computed<Tab[]>(() => {
    const p = this.period(), from = p.replace(WEEK, ''), at = '/rapport/' + this.site() + '/';
    const end = this.kind() === 'MONTH' ? addDays(monthPlus(from, 1) + '-01', -1) : this.kind() === 'WEEK' ? addDays(from, 6) : from, day = end < this.today ? end : this.today;
    return [{ key: 'DAY', label: 'Jour', link: at + day }, { key: 'WEEK', label: 'Semaine', link: at + weekOf(day) }, { key: 'MONTH', label: 'Mois', link: at + from.slice(0, 7) }];
  });
  /** Without columns from the server: what the report said before T377. */
  protected readonly columns = computed<ReportColumn[]>(() => this.data()?.columns ?? [{ key: 'ARTICLE', label: 'Article', number: false }, { key: 'DONE', label: this.these(true), number: true }, { key: 'SINCE', label: 'Depuis le début', number: true },
    { key: 'PLANNED', label: 'Prévu', number: true }]);
  /** The days where something was said or made. */
  protected readonly days = computed(() => {
    const d = this.data(), all = new Map<string, { day: string; said: string; pieces: ReportPiece[] }>();
    const at = (day: string) => { if (!all.has(day)) { all.set(day, { day, said: '', pieces: [] }); } return all.get(day)!; };
    for (const x of d?.said?.days ?? []) {
      const words = [x.peopleHours ? `${qty(x.peopleHours)} h de travail` : '', x.machineHours ? `${qty(x.machineHours)} h d'engins` : ''];
      const why = [...(d!.said!.conditions.filter(c => c.days.includes(x.day)).map(c => c.label)), ...(d!.said!.idle.filter(c => c.days.includes(x.day)).map(c => `${c.name} : ${c.reason.toLowerCase()}`))];
      at(x.day).said = [...words, ...why].filter(Boolean).join(' · ');
    }
    for (const x of d?.pieces ?? []) { at(x.day).pieces.push(x); }
    return [...all.values()].sort((a, b) => a.day.localeCompare(b.day));
  });
  protected readonly weather = computed(() => {
    const said = this.data()?.said, when = (days: string[]) => days.map(d => dateText(d).slice(0, 5)).join(', ');
    return said ? [...said.conditions.map(c => ({ what: c.label, when: when(c.days), days: c.days.length })), ...said.idle.map(x => ({ what: `${x.name} : ${x.reason.toLowerCase()}`, when: when(x.days), days: x.days.length }))] : [];
  });
  protected readonly data = signal<MonthReport | null>(null);
  protected readonly failed = signal(false);
  protected readonly num = qty;
  protected readonly day = dateText;

  constructor() {
    inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const asked = p.get('month') ?? '', day = asked.replace(WEEK, ''), good = /^\d{4}-(0[1-9]|1[0-2])(-(0[1-9]|[12]\d|3[01]))?$/.test(day) && day <= (day.length === 7 ? this.today.slice(0, 7) : this.today);
      this.site.set(p.get('projectId') ?? '');
      this.period.set(asked.startsWith(WEEK) ? weekOf(good && day.length === 10 ? day : this.today) : good ? day : day.length === 10 ? this.today : this.today.slice(0, 7));
      this.load();
    });
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.failed.set(false);
    this.data.set(null);
    const month = this.kind() === 'MONTH';
    this.request = this.http.get<MonthReport>(month ? '/api/site-days/month' : '/api/site-days/report', { params: { projectId: this.site(), [month ? 'month' : 'period']: this.period() } }).pipe(takeUntilDestroyed(this.gone))
      .subscribe({ next: d => this.data.set(d), error: () => this.failed.set(true) });
  }

  protected these(first = false): string { const w = this.kind() === 'WEEK' ? 'cette semaine' : this.kind() === 'MONTH' ? 'ce mois' : 'ce jour'; return first ? w[0].toUpperCase() + w.slice(1) : w; }
  protected step(by: number): string { return NAMES[this.kind()] + (by < 0 ? " d'avant" : " d'après"); }
  protected weekday(day: string): string { return longDay(day).replace(/ \d{4}$/, ''); }
  protected placed(x: ReportPiece): string { return [this.kind() === 'DAY' ? '' : dateText(x.day), x.where ?? 'endroit pas dit'].filter(Boolean).join(' · '); }
  protected file(kind: 'pdf' | 'excel'): string { return `/api/site-days/report/${kind}?projectId=${this.site()}&period=${this.period()}`; }
  protected go(by: number): void {
    const p = this.period();
    void this.router.navigate(['/rapport', this.site(), this.kind() === 'MONTH' ? monthPlus(p, by) : this.kind() === 'WEEK' ? WEEK + addDays(p.slice(WEEK.length), 7 * by) : addDays(p, by)]);
  }
  /** The unit and the part are written beside the number when they have no column of their own. */
  protected value(key: ReportColumnKey, w: Work): string {
    const has = (k: ReportColumnKey) => this.columns().some(c => c.key === k), unit = has('UNIT') || !w.unit ? '' : ' ' + w.unit, part = w.planned ? Math.round(w.since / w.planned * 1000) / 10 : null;
    switch (key) {
      case 'NUMBER': return w.number ?? '—';
      case 'ARTICLE': return (has('NUMBER') || !w.number ? '' : w.number + ' · ') + w.article;
      case 'UNIT': return w.unit ?? '—';
      case 'BEFORE': return qty(Math.round((w.since - w.month) * 1000) / 1000) + unit;
      case 'DONE': return qty(w.month) + unit;
      case 'SINCE': return qty(w.since) + unit;
      case 'PLANNED': return w.planned == null ? '—' : qty(w.planned) + (has('PART') || part == null ? '' : ` (${Math.round(part)} %)`);
      case 'LEFT': return w.planned ? qty(Math.round((w.planned - w.since) * 1000) / 1000) + unit : '—';
      case 'PART': return part == null ? '—' : qty(part) + ' %';
    }
  }
  protected print(): void { window.print(); }
}
