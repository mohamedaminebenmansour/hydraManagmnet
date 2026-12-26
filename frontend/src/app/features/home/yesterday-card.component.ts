import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CrewApi, CrewYesterday } from '@app/features/field/crew/crew.api';
import { yesterdayLine, yesterdayTitle } from '@app/features/field/crew/crew-words';
import { ListRowComponent } from '@app/shared/ui/list-row.component';

/** T219 (PT-17) « Hier sur vos chantiers »: who was there and what was done, without a phone call. A chantier without a sheet is first. Nothing to say = no card. */
@Component({
  selector: 'app-home-yesterday',
  imports: [ListRowComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class.none]': '!lines().length' },
  template: `
    @if (lines().length) {
      <h2>{{ title() }}</h2>
      @for (l of lines(); track l.id) { <hydra-list-row icon="site" [title]="l.title" [detail]="l.detail" [late]="l.late" [link]="l.link" [params]="l.params" /> }
      @if (more()) { <hydra-list-row icon="month" title="Tous les chantiers" [count]="more()" link="/pointage" /> }
    }
  `,
  styles: `
    :host { display: block; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    :host(.none) { display: none; }
    h2 { margin: 0; padding: var(--hy-4) var(--hy-4) var(--hy-2); font-size: var(--hy-text-l); }
  `,
})
export class HomeYesterdayComponent {
  private readonly auth = inject(AuthService);
  private readonly read = signal<CrewYesterday | null>(null);
  protected readonly title = computed(() => yesterdayTitle(this.read()?.day ?? ''));
  protected readonly lines = computed(() => { const y = this.read(); return y ? y.sites.slice(0, 5).map(s => yesterdayLine(s, y.day, this.auth.can(PERM.FIELD_CREATE))) : []; });
  protected readonly more = computed(() => { const n = this.read()?.total ?? 0; return n > 5 ? n : null; });

  /** An error stays silent: this card is a help, the page works without it. */
  constructor() { inject(CrewApi).yesterday().pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe({ next: y => this.read.set(y), error: () => undefined }); }
}
