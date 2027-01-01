import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';

/** T320: a link of a colleague to a page I may not open, or that does not exist. It says so and whom to ask; before, the home page opened in silence. */
@Component({
  selector: 'app-closed-page',
  imports: [ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-icon [name]="right ? 'rights' : 'search'" />
    @if (right) {
      <h1>Cette page n'est pas dans vos droits</h1>
      <p>Le lien est bon, mais votre compte ne peut pas l'ouvrir. {{ ask() }}</p>
    } @else {
      <h1>Cette page n'existe pas</h1>
      <p>Le lien est peut-être coupé ou ancien. Cherchez la page dans le menu, ou demandez le lien de nouveau.</p>
    }
    <hydra-button label="Aller à l'accueil" icon="home" kind="main" link="/" />
  `,
  styles: `
    :host { display: grid; justify-items: center; gap: var(--hy-3); padding: var(--hy-6) var(--hy-4); text-align: center; }
    hydra-icon { font-size: var(--hy-title-l); color: var(--hy-ink-2); }
    h1 { margin: 0; font-size: var(--hy-title); }
    p { margin: 0; max-width: 52ch; color: var(--hy-ink-2); }
  `,
})
export class ClosedPageComponent {
  protected readonly right = inject(ActivatedRoute).snapshot.data['why'] === 'RIGHT';
  private readonly names = signal<string[]>([]);
  protected readonly ask = computed(() => `Demandez à ${this.names().join(' ou ') || 'votre gérant'} : le droit se donne dans Réglages, Utilisateurs. Si votre entreprise a mis cette partie de côté, elle se remet dans « Ce que nous utilisons ».`);

  constructor() {
    // Without the names the sentence still says whom to ask.
    if (this.right) inject(HttpClient).get<string[]>('/api/me/ask-rights').subscribe({ next: n => this.names.set(n), error: () => undefined });
  }
}
