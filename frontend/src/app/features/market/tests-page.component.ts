import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { ProjectService } from '@app/core/services/project.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { TestsComponent } from './tests.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T113 « Essais »: the quality tests of one chantier, for who controls without the client's contract. The same list as the tab « Essais » of a market. */
@Component({
  selector: 'app-tests-page',
  imports: [LoadingComponent, EmptyComponent, ErrorComponent, FieldComponent, PageComponent, PickComponent, TestsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Essais de qualité" sub="Les essais que chaque article demande, et les procès-verbaux reçus.">
      <div class="stack">
        @if (failed()) { <hydra-error text="Impossible de lire vos chantiers." (retry)="read()" /> }
        @else if (sites(); as list) {
          @if (list.length > 1) {
            <hydra-field class="site" label="Chantier" for="tests-site"><hydra-pick inputId="tests-site" [options]="list" [chosen]="name()" [clearable]="false" (picked)="$event && open($event.id)" /></hydra-field>
          } @else if (list.length) { <p><strong>{{ name() }}</strong></p> }
          @if (site(); as id) { <app-tests [project]="id" [today]="today" /> }
          @else { <hydra-empty text="Aucun chantier ne vous est confié. Demandez au chef de projet de vous ajouter à l'équipe." /> }
        } @else { <hydra-loading shape="page" /> }
      </div>
    </hydra-page>
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); } .site { max-width: 420px; } p { margin: 0; }`,
})
export class TestsPageComponent {
  private readonly projects = inject(ProjectService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly gone = inject(DestroyRef);

  protected readonly today = new Intl.DateTimeFormat('fr-CA', { timeZone: 'Africa/Tunis' }).format(new Date());
  protected readonly sites = signal<PickOption[] | null>(null);
  protected readonly failed = signal(false);
  private readonly asked = signal<string | null>(null);
  /** The chantier of the address, else the first one. */
  protected readonly site = computed(() => { const l = this.sites() ?? []; return (l.find(s => s.id === this.asked()) ?? l[0])?.id ?? null; });
  protected readonly name = computed(() => this.sites()?.find(s => s.id === this.site())?.label ?? '');

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => this.asked.set(p.get('chantier')));
    this.read();
  }

  protected read(): void {
    this.failed.set(false);
    this.projects.list().pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: list => this.sites.set(list.filter(p => p.status === 'ACTIF').map(p => ({ id: p.id, label: p.name }))),
      error: () => this.failed.set(true),
    });
  }

  protected open(id: string): void { void this.router.navigate([], { relativeTo: this.route, queryParams: { chantier: id } }); }
}
