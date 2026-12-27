import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { TabsComponent } from '@app/shared/ui/tabs.component';

/** V1.4 (D144) — the counts, and the money they found missing or in excess. */
@Component({
  selector: 'app-count-tabs',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [TabsComponent],
  template: `<hydra-tabs label="Comptages et écarts" [tabs]="tabs" [current]="current()" />`,
})
export class CountTabsComponent {
  readonly current = input.required<string>();
  protected readonly tabs = [{ label: 'Comptages', link: '/tresorerie/comptages' }, { label: 'Écarts', link: '/tresorerie/ecarts' }];
}
