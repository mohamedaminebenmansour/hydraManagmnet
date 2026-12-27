import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { PlaceApi, PlacePage } from './place.api';

/** T253: « Jusqu'où ? » on « Accueil », for who writes on a chantier that has a line. A company without lines sees nothing new. */
@Component({
  selector: 'app-reached-card',
  imports: [ListRowComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class.none]': '!shows()' },
  template: `@if (shows()) { <hydra-list-row icon="here" title="Jusqu'où ?" detail="Dites où l'équipe est arrivée, avec la photo ou votre position." link="/avancement" [params]="params()" /> }`,
  styles: `
    :host { display: block; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    :host(.none) { display: none; }
  `,
})
export class ReachedCardComponent {
  private readonly page = signal<PlacePage | null>(null);
  protected readonly shows = computed(() => !!this.page()?.maySay && this.page()!.lines.length > 0);
  /** One chantier: the question is asked at once. Several: the person first chooses which one. */
  protected readonly params = computed((): Record<string, string> | undefined => this.page()?.sites.length === 1 ? { dire: '1' } : undefined);

  constructor() { inject(PlaceApi).page('').pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe({ next: p => this.page.set(p), error: () => undefined }); }
}
