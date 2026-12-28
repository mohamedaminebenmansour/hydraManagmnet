import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChild } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { qty } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { BreakdownPanelComponent } from './breakdown-panel.component';
import { MachineApi, MachinePage, days, owner } from './machine.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T171 (EN1 to EN5) « Engins »: the stopped ones first, what is missing, « Réparé ». The one screen of the mechanic: no amount. */
@Component({
  selector: 'app-machines',
  imports: [LoadingComponent, BreakdownPanelComponent, ButtonComponent, ErrorComponent, IconComponent, PageComponent, RouterLink, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Engins" [sub]="sub()">
      <hydra-button action kind="main" icon="problem" label="Engin en panne" [disabled]="!page()" (press)="panel().down()" />
      <hydra-button action icon="fuel" label="Gasoil" (press)="fuel()" />
      @if (failed()) { <hydra-error text="Impossible de lire les engins." (retry)="load()" /> }
      @else if (page(); as p) {
        @if (stopped().length) {
          <section aria-label="En panne"><h2>En panne</h2>
            <ul>
              @for (m of stopped(); track m.id) {
                <li class="down">
                  <div class="what">
                    <span class="line"><a [routerLink]="['/engins', m.id]">{{ m.name }}</a> <hydra-status tone="bad" [label]="'Arrêté ' + since(m.down!.days)" /></span>
                    @if (m.down!.seen) {
                      <span>{{ m.down!.what }}</span><small>{{ m.down!.site }} · signalé par {{ m.down!.by }}, le {{ day(m.down!.from) }}</small>
                      <span class="missing" [class.none]="!m.down!.missing"><hydra-icon [name]="m.down!.missing ? 'late' : 'info'" /> {{ m.down!.missing ? 'Il manque : ' + m.down!.missing : 'Personne n\\'a dit ce qui manque.' }}</span>
                    } @else { <small>Sur un autre chantier.</small> }
                  </div>
                  @if (m.down!.photo) { <a class="photo" [href]="api.photo(m.down!.id)" target="_blank" rel="noopener"><img [src]="api.photo(m.down!.id)" [alt]="'Panne de ' + m.name" loading="lazy" /></a> }
                  @if (m.down!.mayRepair) {
                    <div class="acts">
                      <hydra-button kind="main" icon="ok" label="Réparé" (press)="panel().done(m.down!, m.name)" />
                      <hydra-button icon="sign" label="Ce qui manque" (press)="panel().missing(m.down!, m.name)" />
                      @if (mayAsk && m.down!.missing) { <hydra-button kind="quiet" icon="send" label="Demander la pièce" (press)="ask()" /> }
                    </div>
                  }
                </li>
              }
            </ul>
          </section>
        }
        @if (noted().length) {
          <section aria-label="Notés en panne sur une fiche"><h2>Notés en panne sur une fiche</h2>
            <p>La dernière fiche du jour dit « panne », mais personne ne l'a signalée au mécanicien.</p>
            <ul>
              @for (m of noted(); track m.id) {
                <li><div class="what"><a [routerLink]="['/engins', m.id]">{{ m.name }}</a><small>{{ m.site }} · fiche du {{ day(m.noted!) }}</small></div>
                  <hydra-button icon="problem" label="Signaler la panne" (press)="panel().down(m.id, m.notedSite!, m.noted!)" /></li>
              }
            </ul>
          </section>
        }
        <section aria-label="Les autres engins"><h2>{{ stopped().length || noted().length ? 'Les autres' : 'Tous les engins' }}</h2>
          <ul>
            @for (m of working(); track m.id) {
              <li><div class="what"><a [routerLink]="['/engins', m.id]">{{ m.name }}</a><small>{{ owner(m) }}{{ m.site ? ' · ' + m.site + ', le ' + day(m.lastDay!) : '' }}</small></div>
                <span class="num">{{ qty(m.hours) }} h<small>cette année</small></span></li>
            } @empty { <li class="empty">{{ p.machines.length ? 'Aucun autre engin.' : 'Aucun engin. Un engin entre dans la liste avec la première fiche du jour qui le nomme.' }}</li> }
          </ul>
        </section>
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
    <app-breakdown-panel [machines]="page()?.machines ?? []" [sites]="page()?.sites ?? []" (changed)="load()" />
  `,
  styles: `
    section { margin: 0 0 var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2, p, ul { margin: 0; padding: 0; }
    h2 { font-size: var(--hy-text-l); }
    section > p, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 500; }
    ul { list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-3) var(--hy-4); padding: var(--hy-3) 0; border-top: 1px solid var(--hy-line); }
    li:first-child { border-top: 0; }
    .what { display: grid; flex: 1 1 240px; min-width: 0; gap: var(--hy-1); overflow-wrap: anywhere; }
    .what a { display: inline-flex; align-items: center; min-height: 24px; color: var(--hy-brand); font-weight: 700; }
    .line { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    .missing { display: flex; gap: var(--hy-2); color: var(--hy-wait); font-weight: 600; }
    .missing.none { color: var(--hy-ink-2); font-weight: 500; }
    .photo img { display: block; width: 110px; height: 80px; object-fit: cover; border-radius: var(--hy-r); }
    .acts { display: flex; flex: 1 1 100%; flex-wrap: wrap; gap: var(--hy-2); }
    .num { display: grid; justify-items: end; font-weight: 700; font-variant-numeric: tabular-nums; }
    .empty { color: var(--hy-ink-2); }
  `,
})
export class MachinesComponent {
  protected readonly api = inject(MachineApi);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  protected readonly panel = viewChild.required(BreakdownPanelComponent);
  protected readonly mayAsk = inject(AuthService).can(PERM.FIELD_CREATE);
  protected readonly page = signal<MachinePage | null>(null);
  protected readonly failed = signal(false);
  protected readonly stopped = computed(() => this.page()?.machines.filter(m => m.down) ?? []);
  protected readonly noted = computed(() => this.page()?.machines.filter(m => m.noted) ?? []);
  protected readonly working = computed(() => this.page()?.machines.filter(m => !m.down && !m.noted) ?? []);
  protected readonly sub = computed(() => { const n = this.stopped().length; return !this.page() ? '' : n ? `${n} en panne sur ${this.page()!.machines.length}` : 'Aucun engin en panne.'; });
  protected readonly since = days;
  protected readonly owner = owner;
  protected readonly qty = qty;
  protected readonly day = dateText;

  constructor() { this.load(true); }

  protected load(first = false): void {
    this.failed.set(false);
    this.api.page().subscribe({
      next: p => {
        this.page.set(p);
        // « Engin en panne » on the home page opens the form at once.
        if (first && this.route.snapshot.queryParamMap.has('panne')) { this.router.navigate([], { queryParams: {}, replaceUrl: true }); setTimeout(() => this.panel().down()); }
      },
      error: () => this.failed.set(true),
    });
  }

  protected fuel(): void { this.router.navigate(['/engins/gasoil']); }
  protected ask(): void { this.router.navigate(['/besoins'], { queryParams: { nouveau: 1 } }); }
}
