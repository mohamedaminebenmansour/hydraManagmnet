import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { Router } from '@angular/router';
import { TabsComponent } from '@app/shared/ui/tabs.component';

/** D154 — the two sides of one question: at the bank but not in HYDRA, in HYDRA but not at the bank. */
@Component({
  selector: 'app-bank-tabs',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [TabsComponent],
  template: `<hydra-tabs label="Rapprochement bancaire" [tabs]="tabs" [current]="current" />`,
})
export class BankTabsComponent {
  protected readonly tabs = [
    { label: 'À la banque, pas dans HYDRA', link: '/tresorerie/a-expliquer' },
    { label: 'Dans HYDRA, pas à la banque', link: '/tresorerie/non-vues' },
  ];
  protected readonly current = inject(Router).url.split('?')[0];
}
