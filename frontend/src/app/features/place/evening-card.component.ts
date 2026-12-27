import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { Evening, PlaceApi } from './place.api';
import { eveningSay } from './place-words';

/** T249: one line on « Accueil » that opens « Ce soir ». An error stays silent: the page works without it. */
@Component({
  selector: 'app-evening-card',
  imports: [ListRowComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class.none]': '!read()?.total' },
  template: `@if (read()?.total) { <hydra-list-row icon="evening" title="Ce soir" [detail]="say()" link="/ce-soir" /> }`,
  styles: `
    :host { display: block; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    :host(.none) { display: none; }
  `,
})
export class EveningCardComponent {
  protected readonly read = signal<Evening | null>(null);
  protected readonly say = computed(() => { const e = this.read(); return e ? eveningSay(e) : ''; });

  constructor() { inject(PlaceApi).evening().pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe({ next: e => this.read.set(e), error: () => undefined }); }
}
