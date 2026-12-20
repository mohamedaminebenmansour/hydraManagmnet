import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';

/** D154 — the two sides of one question: at the bank but not in HYDRA, in HYDRA but not at the bank. */
@Component({
  selector: 'app-bank-tabs',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, RouterLinkActive],
  template: `
    <nav class="tabs" aria-label="Rapprochement bancaire">
      <a routerLink="/tresorerie/a-expliquer" routerLinkActive="on" ariaCurrentWhenActive="page">
        <i class="pi pi-question-circle" aria-hidden="true"></i> À la banque, pas dans HYDRA</a>
      <a routerLink="/tresorerie/non-vues" routerLinkActive="on" ariaCurrentWhenActive="page">
        <i class="pi pi-eye-slash" aria-hidden="true"></i> Dans HYDRA, pas à la banque</a>
    </nav>
  `,
  styles: [`
    .tabs { display: flex; flex-wrap: wrap; gap: 4px 20px; border-bottom: 1px solid #e2e8f0; }
    a { padding: 10px 2px; color: #475569; font-weight: 600; text-decoration: none; border-bottom: 2px solid transparent; }
    a.on { color: #1d4ed8; border-bottom-color: #1d4ed8; }
  `],
})
export class BankTabsComponent {}
