import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, input, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { qty } from './site-day-words';
import { SiteTeam, SiteTeamApi, TeamPage } from './site-team.api';
import { SiteTeamPanelComponent } from './site-team-panel.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T162: the teams of a chantier, on its tab « Équipe ». Who checks the entries of the chantier changes them; the server decides (`canWrite`). */
@Component({
  selector: 'app-site-teams',
  imports: [LoadingComponent, ButtonComponent, EmptyComponent, ErrorComponent, IconComponent, SiteTeamPanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <header><h2>Équipes de travail</h2>@if (page()?.canWrite) { <hydra-button icon="add" label="Nouvelle équipe" (press)="panel().show(null)" /> }</header>
    @if (failed()) { <hydra-error text="Impossible de lire les équipes." (retry)="load()" /> }
    @else if (page(); as p) {
      <ul>
        @for (t of p.teams; track t.id) {
          <li>
            <span class="ic"><hydra-icon name="team" /></span>
            <span class="who"><strong>{{ t.name }}</strong>
              <em>Chef d'équipe : @if (t.chiefName) { {{ t.chiefName }} } @else { <b>place libre</b> }@if (t.deputyName) { · remplaçant : {{ t.deputyName }} }</em>
              <em>{{ trades(t) || 'Aucun métier écrit' }}</em>
              <em>{{ t.lastDay ? 'Dernière fiche : ' + date(t.lastDay) : 'Pas encore de fiche' }}</em></span>
            @if (p.canWrite) { <hydra-button label="Modifier" icon="sign" kind="quiet" (press)="panel().show(t)" /> }
          </li>
        } @empty { <hydra-empty icon="team" text="Pas d'équipe : le chantier a une seule fiche par jour. Avec des équipes, chaque chef écrit la sienne." /> }
      </ul>
    } @else { <hydra-loading shape="small" /> }
    <app-site-team-panel [siteId]="siteId()" [page]="page()" (saved)="load()" />
  `,
  styles: `
    :host { display: block; }
    header { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-2); margin-bottom: var(--hy-2); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    ul { margin: 0; padding: 0; list-style: none; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); padding: var(--hy-3) var(--hy-4); border-bottom: 1px solid var(--hy-line); }
    li:last-child { border-bottom: 0; }
    .ic { display: grid; place-items: center; flex: none; width: 40px; height: 40px; border-radius: var(--hy-r); background: var(--hy-brand-soft); color: var(--hy-brand-strong); }
    .who { flex: 1 1 180px; min-width: 0; overflow-wrap: anywhere; }
    em { display: block; font-size: var(--hy-text-s); font-style: normal; color: var(--hy-ink-2); }
    b { color: var(--hy-wait); }
  `,
})
export class SiteTeamsComponent implements OnInit {
  private readonly api = inject(SiteTeamApi);
  private readonly gone = inject(DestroyRef);
  readonly siteId = input.required<string>();
  protected readonly page = signal<TeamPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly panel = viewChild.required(SiteTeamPanelComponent);
  protected readonly date = dateText;

  ngOnInit(): void { this.load(); }
  protected load(): void {
    this.failed.set(false);
    this.api.read(this.siteId()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => this.page.set(p), error: () => this.failed.set(true) });
  }
  protected trades(t: SiteTeam): string { return t.trades.map(x => `${qty(x.quantity)} ${x.name}`).join(', '); }
}
