import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subscription, combineLatest } from 'rxjs';
import { IDLES } from '@app/features/field/site-day.api';
import { qty, todayInTunis } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import { HistoryComponent } from '@app/shared/history/history.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { BreakdownPanelComponent } from './breakdown-panel.component';
import { MachineApi, MachineDay, MachineExpense, MachineYear, WHAT, days, ended, owner } from './machine.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T171: one machine, one year: hours, driver of the day, litres, breakdowns, and what it cost for who may see it. */
@Component({
  selector: 'app-machine',
  imports: [LoadingComponent, BreakdownPanelComponent, ButtonComponent, ErrorComponent, HistoryComponent, PageComponent, RouterLink, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible d'ouvrir cet engin." (retry)="load()" /> }
    @else if (one(); as o) {
      <hydra-page [title]="o.machine.name" [sub]="owner(o.machine)">
        @if (!o.machine.down) { <hydra-button action kind="main" icon="problem" label="En panne" (press)="panel().down(o.machine.id, o.machine.notedSite ?? '', o.machine.noted ?? '')" /> }
        <div class="year" role="group" aria-label="Année">
          <hydra-button icon="back" label="Avant" (press)="go(o.year - 1)" /><strong aria-live="polite">{{ o.year }}</strong>
          <hydra-button icon="open" label="Après" [disabled]="o.year >= now" (press)="go(o.year + 1)" />
        </div>
        @if (o.machine.down; as b) {
          <section class="down" aria-label="En panne">
            <hydra-status tone="bad" [label]="'Arrêté ' + since(b.days)" />
            @if (b.seen) { <p><strong>{{ b.what }}</strong></p><p>{{ b.missing ? 'Il manque : ' + b.missing : 'Personne n\\'a dit ce qui manque.' }}</p> }
            @if (b.mayRepair) { <div class="acts"><hydra-button kind="main" icon="ok" label="Réparé" (press)="panel().done(b, o.machine.name)" /><hydra-button icon="sign" label="Ce qui manque" (press)="panel().missing(b, o.machine.name)" /></div> }
          </section>
        }
        <div class="cards">
          <div><small>Heures sur les fiches</small><strong>{{ qty(o.machine.hours) }} h</strong><span>{{ o.daysWorked }} jour{{ o.daysWorked > 1 ? 's' : '' }}{{ o.lent ? ' · ' + qty(o.lent) + ' h prêtées' : '' }}</span></div>
          <div><small>Jours arrêtés</small><strong [class.bad]="o.daysDown">{{ o.daysDown }}</strong><span>{{ o.breakdowns.length }} panne{{ o.breakdowns.length > 1 ? 's' : '' }}</span></div>
          <div><small>Carburant mis</small><strong>{{ qty(o.litres) }} L</strong><span>{{ perHour(o) }}</span></div>
          @if (o.money; as m) { <div><small>Dépenses de l'année, hors taxe</small><strong>{{ money(m.cost) }}</strong><span>{{ m.papers.length }} papier{{ m.papers.length > 1 ? 's' : '' }}</span></div> }
        </div>
        @if (o.money; as m) {
          <section aria-label="Dépenses"><h2>Dépenses</h2>
            @if (m.hidden) { <p>{{ m.hidden }} papier{{ m.hidden > 1 ? 's' : '' }} d'autres chantiers, que vous ne voyez pas : le total n'est pas complet.</p> }
            <ul>
              @for (p of m.papers; track p.kind + p.id) {
                <li><span class="what"><a [routerLink]="link(p)">{{ p.reference || 'Sans numéro' }}</a><small>{{ what[p.what] }} · {{ day(p.day) }}{{ p.supplier ? ' · ' + p.supplier : '' }}{{ p.hours ? ' · ' + qty(p.hours) + ' h' : '' }}</small></span>
                  <strong class="num">{{ money(p.amount) }}</strong></li>
              } @empty { <li class="empty">Aucune dépense ne nomme cet engin. Sur une facture ou un paiement, « Quel engin ? » le nomme.</li> }
            </ul>
            <p>{{ m.calculated === null ? qty(m.unpriced) + ' h sans coût d\\'une heure : le calcul heures × coût n\\'est pas fait.' : 'Heures × coût d\\'une heure : ' + money(m.calculated) + '. C\\'est un calcul : il ne s\\'ajoute pas aux dépenses.' }}</p>
          </section>
        }
        <section aria-label="Pannes"><h2>Pannes</h2>
          <ul>
            @for (b of o.breakdowns; track b.id) {
              <li><span class="what"><strong>{{ b.what }}</strong><small>{{ b.site }} · en panne le {{ day(b.from) }}, signalé par {{ b.by }}</small>
                @if (b.repairedOn) { <span>{{ endOf(b) }} : {{ b.repair }}</span> } @else { <span class="bad">Pas encore réparé</span> }</span>
                @if (b.photo) { <a class="photo" [href]="api.photo(b.id)" target="_blank" rel="noopener"><img [src]="api.photo(b.id)" alt="Photo de la panne" loading="lazy" /></a> }</li>
            } @empty { <li class="empty">Aucune panne en {{ o.year }}.</li> }
          </ul>
        </section>
        <section aria-label="Jours"><h2>Ses derniers jours</h2>
          <ul>
            @for (d of o.days; track $index) {
              <li><span class="what"><span>{{ day(d.day) }} · {{ d.site }}</span><small>{{ dayText(d) }}</small></span><strong class="num">{{ d.hours ? qty(d.hours) + ' h' : '—' }}</strong></li>
            } @empty { <li class="empty">Aucune fiche du jour ne nomme cet engin en {{ o.year }}.</li> }
          </ul>
        </section>
        <hydra-history kind="MACHINE" [id]="o.machine.id" [mark]="o" />
      </hydra-page>
      <app-breakdown-panel [machines]="[o.machine]" [sites]="o.sites" (changed)="load()" />
    } @else { <hydra-loading shape="page" /> }
  `,
  styles: `
    section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-2); justify-items: start; margin: 0 0 var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2, p, ul { margin: 0; padding: 0; }
    h2 { font-size: var(--hy-text-l); }
    p, small, .cards span { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 500; }
    .down p { color: var(--hy-ink); font-size: var(--hy-text); }
    ul { width: 100%; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-2) var(--hy-4); padding: var(--hy-3) 0; border-top: 1px solid var(--hy-line); }
    li:first-child { border-top: 0; }
    .what { display: grid; flex: 1 1 200px; min-width: 0; gap: var(--hy-1); overflow-wrap: anywhere; }
    .what a { display: inline-flex; align-items: center; min-height: 24px; color: var(--hy-brand); font-weight: 700; }
    .num { font-variant-numeric: tabular-nums; }
    .empty { color: var(--hy-ink-2); }
    .bad { color: var(--hy-bad); }
    .year { display: flex; align-items: center; gap: var(--hy-4); margin: 0 0 var(--hy-4); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: var(--hy-3); margin: 0 0 var(--hy-4); }
    .cards div { display: grid; gap: var(--hy-1); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .cards strong { font-size: var(--hy-text-l); font-variant-numeric: tabular-nums; }
    .photo img { display: block; width: 110px; height: 80px; object-fit: cover; border-radius: var(--hy-r); }
  `,
})
export class MachineComponent {
  protected readonly api = inject(MachineApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  protected readonly panel = viewChild.required(BreakdownPanelComponent);
  protected readonly one = signal<MachineYear | null>(null);
  protected readonly failed = signal(false);
  protected readonly now = Number(todayInTunis().slice(0, 4));
  private id = '';
  private year: number | null = null;
  private call?: Subscription;
  protected readonly owner = owner;
  protected readonly since = days;
  protected readonly endOf = ended;
  protected readonly qty = qty;
  protected readonly day = dateText;
  protected readonly money = moneyText;
  protected readonly what = WHAT;

  constructor() {
    combineLatest([this.route.paramMap, this.route.queryParamMap]).pipe(takeUntilDestroyed()).subscribe(([p, q]) => {
      this.id = p.get('id')!;
      this.year = Number(q.get('annee')) || null;
      this.load();
    });
    inject(DestroyRef).onDestroy(() => this.call?.unsubscribe());
  }

  protected load(): void {
    this.failed.set(false);
    this.call?.unsubscribe();
    this.call = this.api.one(this.id, this.year).subscribe({ next: o => this.one.set(o), error: () => this.failed.set(true) });
  }

  protected go(year: number): void { this.router.navigate([], { queryParams: { annee: year }, replaceUrl: true }); }
  protected link(p: MachineExpense): string[] { return p.kind === 'FACTURE' ? ['/stock/factures', p.id] : ['/tresorerie/operations', p.id]; }
  protected perHour(o: MachineYear): string { return o.litres && o.machine.hours ? `${qty(Math.round(o.litres / o.machine.hours * 10) / 10)} L par heure${o.machine.litresPerHour ? ', on attend ' + qty(o.machine.litresPerHour) : ''}` : 'pas de litres par heure'; }

  protected dayText(d: MachineDay): string {
    return [d.idle ? 'Arrêté : ' + (IDLES.find(i => i.value === d.idle)?.label ?? d.idle).toLowerCase() : d.drivers ? 'Conducteur noté : ' + d.drivers.toLowerCase() : 'Conducteur pas noté', d.litres ? qty(d.litres) + ' L mis' : '',
      d.lentTo ? 'prêté au contrat ' + d.lentTo : ''].filter(Boolean).join(' · ');
  }
}
