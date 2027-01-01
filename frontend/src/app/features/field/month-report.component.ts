import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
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
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** One quantity: counted, or apart because nobody checked it yet. */
export interface ReportPiece { entryId: string; day: string; number: string | null; article: string; unit: string | null; quantity: number | null; where: string | null }

/** Mirrors tn.hydra.field.SiteMonth, for a day or a month. */
export interface MonthReport {
  company: string; projectId: string; project: string; client: string | null; month: string; waiting: number; sheets: number; peopleHours: number; machineHours: number; daysStopped: number;
  works: { article: string; unit: string | null; month: number; since: number; planned: number | null; number?: string | null }[];
  hours: { kind: 'PEOPLE' | 'MACHINE'; name: string; hours: number }[];
  stops: { cause: string; from: string; to: string | null; place: string | null; days: number }[];
  tests: { name: string; article: string; day: string; conform: boolean }[] | null;
  materials: { item: string; unit: string; quantity: number }[] | null;
  photos: { url: string; title: string; day: string; proof?: string }[];
  pieces?: ReportPiece[]; waits?: ReportPiece[]; closed?: { day: string; by: string; at: string }[];
}

/** T245, T376 « Rapport » (docs/modules/field/rapport-du-mois.md): the day or the month of a chantier on paper, for the client or the direction. Nobody types it. Read only, no amount. */
@Component({
  selector: 'app-month-report',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, IconComponent, PageComponent, RouterLink, TabsComponent],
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
        <section><h2>Travaux faits</h2>
          @if (d.works.length) {
            <table><thead><tr><th scope="col">Article</th><th scope="col">{{ these(true) }}</th><th scope="col">Depuis le début</th><th scope="col">Prévu</th></tr></thead>
              <tbody>@for (w of d.works; track $index) { <tr><th scope="row">@if (w.number) { <small>{{ w.number }}</small> }{{ w.article }}</th><td [attr.data-t]="these(true)"><b>{{ num(w.month) }} {{ w.unit }}</b></td><td data-t="Depuis le début">{{ num(w.since) }} {{ w.unit }}</td>
                <td data-t="Prévu">{{ w.planned == null ? '—' : num(w.planned) + part(w.since, w.planned) }}</td></tr> }</tbody></table>
          } @else { <p class="none">Aucune quantité acceptée {{ these() }}.</p> }
        </section>
        @if (d.pieces?.length) {
          <section><h2>{{ kind() === 'DAY' ? 'Où' : 'Jour par jour' }}</h2>
            <ul>@for (x of d.pieces; track x.entryId) { <li><span>{{ x.article }}<small>{{ placed(x) }}</small></span><b>{{ num(x.quantity!) }} {{ x.unit }}</b></li> }</ul></section>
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
    th, td { padding: var(--hy-2); border-bottom: 1px solid var(--hy-line); text-align: end; font-weight: 400; }
    th:first-child { padding-inline-start: 0; text-align: start; overflow-wrap: anywhere; }
    thead th { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    .photos { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: var(--hy-3); }
    img { display: block; width: 100%; height: 150px; object-fit: cover; border-radius: var(--hy-r); }
    @media screen and (max-width: 640px) {
      thead { display: none; }
      tr { display: grid; padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
      tbody th, td { display: flex; justify-content: space-between; padding: 2px 0; border: 0; }
      tbody th { font-weight: 600; }
      td::before { content: attr(data-t); color: var(--hy-ink-2); }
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
  /** « 2026-03 » is a month, « 2026-03-10 » a day: the same address as the server. */
  protected readonly period = signal(this.today.slice(0, 7));
  protected readonly kind = computed<'DAY' | 'MONTH'>(() => this.period().length === 7 ? 'MONTH' : 'DAY');
  protected readonly last = computed(() => this.kind() === 'MONTH' ? this.today.slice(0, 7) : this.today);
  protected readonly unit = computed(() => this.kind() === 'MONTH' ? 'mois' : 'jour');
  protected readonly title = computed(() => this.kind() === 'MONTH' ? 'Rapport de ' + monthName(this.period()) : 'Rapport du ' + longDay(this.period()));
  /** From a month to a day: today when it is in it, else its last day. */
  protected readonly tabs = computed<Tab[]>(() => {
    const p = this.period(), month = p.slice(0, 7), day = p.length === 10 ? p : month === this.today.slice(0, 7) ? this.today : addDays(monthPlus(month, 1) + '-01', -1), at = '/rapport/' + this.site() + '/';
    return [{ key: 'DAY', label: 'Jour', link: at + day }, { key: 'MONTH', label: 'Mois', link: at + month }];
  });
  protected readonly data = signal<MonthReport | null>(null);
  protected readonly failed = signal(false);
  protected readonly num = qty;
  protected readonly day = dateText;

  constructor() {
    inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const asked = p.get('month') ?? '', good = /^\d{4}-(0[1-9]|1[0-2])(-(0[1-9]|[12]\d|3[01]))?$/.test(asked);
      this.site.set(p.get('projectId') ?? '');
      this.period.set(good && asked <= (asked.length === 7 ? this.today.slice(0, 7) : this.today) ? asked : asked.length === 10 ? this.today : this.today.slice(0, 7));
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

  protected these(first = false): string { return (first ? 'C' : 'c') + (this.kind() === 'MONTH' ? 'e mois' : 'e jour'); }
  protected step(by: number): string { return (this.kind() === 'MONTH' ? 'Mois' : 'Jour') + (by < 0 ? " d'avant" : " d'après"); }
  protected placed(x: ReportPiece): string { return [this.kind() === 'DAY' ? '' : dateText(x.day), x.where ?? 'endroit pas dit'].filter(Boolean).join(' · '); }
  protected file(kind: 'pdf' | 'excel'): string { return `/api/site-days/report/${kind}?projectId=${this.site()}&period=${this.period()}`; }
  protected go(by: number): void { void this.router.navigate(['/rapport', this.site(), this.kind() === 'MONTH' ? monthPlus(this.period(), by) : addDays(this.period(), by)]); }
  protected part(done: number, planned: number): string { return planned > 0 ? ` (${Math.round(done / planned * 100)} %)` : ''; }
  protected print(): void { window.print(); }
}
