import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IconComponent } from '@app/shared/ui/icon.component';
import { IconName } from '@app/shared/ui/icons';

/** who: PAY = who sets the circuits, OWNER = the gérant alone. */
export interface SettingsItem { key: string; label: string; says: string; who?: 'PAY' | 'OWNER' }
export interface SettingsGroup { label: string; icon: IconName; items: SettingsItem[] }

/** T220: fifteen settings in four groups. The keys are those of the address (« ?onglet= »): a link made before still opens its page. */
export const SETTINGS: SettingsGroup[] = [
  { label: 'Mon entreprise', icon: 'site', items: [
    { key: 'identite', label: 'Identité', says: 'Nom, matricule fiscal, RNE, capital' },
    { key: 'adresse', label: 'Adresse et contact', says: 'Adresse, téléphone, e-mail' },
    { key: 'banque', label: 'Banque', says: 'Votre RIB, demandé avant de facturer un client' },
    { key: 'logo', label: 'Logo et numéros', says: 'L\'image et les numéros de vos papiers' },
    { key: 'groupements', label: 'Groupements', says: 'Les marchés faits avec d\'autres entreprises' }] },
  { label: 'Argent et validations', icon: 'money', items: [
    { key: 'commandes', label: 'Commandes', says: 'Qui valide un achat, selon le montant', who: 'PAY' },
    { key: 'paiements', label: 'Paiements', says: 'Qui valide un paiement, selon le montant', who: 'PAY' },
    { key: 'taux', label: 'Taux et contrats', says: 'TVA, retenues, conditions habituelles' },
    { key: 'controles', label: 'Contrôles', says: 'Ce que HYDRA vérifie, et ses listes' }] },
  { label: 'Messages et dossiers', icon: 'bell', items: [
    { key: 'emails', label: 'E-mails et notifications', says: 'Qui est prévenu, et de quoi' },
    { key: 'livraisons', label: 'Livraisons', says: 'Qui répond quand il manque quelque chose' },
    { key: 'dossiers', label: 'Dossiers', says: 'Qui ouvre les dossiers d\'un nouveau chantier' }] },
  { label: 'Sécurité et données', icon: 'rights', items: [
    { key: 'connexion', label: 'Connexion', says: 'Le deuxième code, les appareils' },
    { key: 'donnees', label: 'Mes données', says: 'Tout emporter', who: 'OWNER' },
    { key: 'support', label: 'Support', says: 'Ouvrir la porte au support, pour quelques heures', who: 'OWNER' }] },
];

/** The settings this person may open. */
export function settingsFor(pay: boolean, owner: boolean): SettingsGroup[] {
  return SETTINGS.map(g => ({ ...g, items: g.items.filter(i => !i.who || (i.who === 'PAY' ? pay : owner)) })).filter(g => g.items.length);
}

/** Beside the setting on a computer; on a phone it is the first screen, and each line says what it holds. */
@Component({
  selector: 'app-settings-nav',
  imports: [IconComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <nav aria-label="Réglages de l'entreprise">
      @for (g of groups(); track g.label) {
        <section>
          <h2><hydra-icon [name]="g.icon" /> {{ g.label }}</h2>
          @for (i of g.items; track i.key) {
            <a routerLink="/entreprise" [queryParams]="{ onglet: i.key }" [class.on]="i.key === current()" [attr.aria-current]="i.key === current() ? 'page' : null">
              <span>{{ i.label }}<small>{{ i.says }}</small></span><hydra-icon class="go" name="open" /></a>
          }
        </section>
      }
    </nav>
  `,
  styles: `
    nav { display: grid; gap: var(--hy-4); }
    h2 { display: flex; align-items: center; gap: var(--hy-2); margin: 0 0 var(--hy-1); padding: 0 var(--hy-3); color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    a { display: flex; align-items: center; justify-content: space-between; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-3); border-radius: var(--hy-r); color: var(--hy-ink); font-weight: 600; text-decoration: none; }
    a:hover { background: var(--hy-surface); }
    a.on { background: var(--hy-brand-soft); color: var(--hy-brand-strong); }
    a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; }
    small, .go { display: none; }
    @media (max-width: 900px) {
      section { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
      h2 { margin: 0; padding: var(--hy-3) var(--hy-4) var(--hy-2); }
      a, a.on { min-height: 60px; padding: var(--hy-2) var(--hy-4); border-top: 1px solid var(--hy-line); border-radius: 0; background: none; color: var(--hy-ink); }
      small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
      .go { display: block; color: var(--hy-ink-2); }
    }
  `,
})
export class SettingsNavComponent {
  readonly groups = input.required<SettingsGroup[]>();
  readonly current = input('');
}
