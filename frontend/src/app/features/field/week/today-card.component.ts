import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { WeekApi, WeekToday } from './week.api';

/** T228 « Prévu aujourd'hui »: the work of my team, or of my chantiers, that the week promised. What misses something is first. Nothing to say = no card. */
@Component({
  selector: 'app-week-today',
  imports: [ArabicComponent, ListRowComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class.none]': '!lines().length && !empty().length' },
  template: `
    @if (lines().length || empty().length) {
      <h2>Prévu aujourd'hui<hydra-ar of="Prévu aujourd'hui" /></h2>
      @for (l of lines(); track $index) { <hydra-list-row icon="work" [title]="l.what" [detail]="l.detail" [late]="l.late" link="/semaine" [params]="l.params" /> }
      @for (e of empty(); track e.id) { <hydra-list-row icon="month" [title]="e.name" detail="La semaine n'est pas encore écrite" link="/semaine" [params]="{ chantier: e.id }" /> }
      @if (more(); as n) { <hydra-list-row icon="month" title="Toute la semaine" [count]="n" link="/semaine" /> }
    }
  `,
  styles: `
    :host { display: block; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    :host(.none) { display: none; }
    h2 { margin: 0; padding: var(--hy-4) var(--hy-4) var(--hy-2); font-size: var(--hy-text-l); }
  `,
})
export class WeekTodayComponent {
  private readonly read = signal<WeekToday | null>(null);
  protected readonly lines = computed(() => (this.read()?.tasks ?? []).slice(0, 4).map(t => ({ what: t.what, detail: [t.who, t.site].filter(Boolean).join(', '), late: t.missing ? 'Il manque : ' + t.missing : '', params: { chantier: t.projectId, semaine: t.week } })));
  protected readonly empty = computed(() => this.read()?.empty ?? []);
  protected readonly more = computed(() => { const n = this.read()?.tasks.length ?? 0; return n > 4 ? n : null; });

  /** An error stays silent: this card is a help, the page works without it. */
  constructor() { inject(WeekApi).today().pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe({ next: t => this.read.set(t), error: () => undefined }); }
}
