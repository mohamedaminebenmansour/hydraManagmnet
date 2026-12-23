import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { MyBox, MyBoxApi } from './my-box.api';
import { MyBoxCardComponent } from './my-box-card.component';

/** T68 « Ma caisse » (docs/modules/field/ma-caisse.md): what I hold, what is on its way, what came in and out. Nothing about another box. */
@Component({
  selector: 'app-my-box',
  imports: [ButtonComponent, EmptyComponent, ErrorComponent, PageComponent, MyBoxCardComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Ma caisse" sub="L'argent que vous tenez, et chaque entrée ou sortie.">
      <hydra-button action kind="main" icon="ticket" label="Bon de caisse" link="/terrain" [params]="{ nouveau: 'CASH' }" />
      @if (error()) {
        <hydra-error text="Impossible de charger votre caisse." (retry)="load()" />
      } @else if (boxes(); as list) {
        @for (b of list; track b.id) { <app-my-box-card [box]="b" [cashPages]="cashPages" (changed)="load()" /> }
        @empty { <hydra-empty icon="money" text="Aucune caisse n'est à votre nom. Le bureau peut vous en confier une." /> }
      } @else {
        <p role="status">Chargement…</p>
      }
    </hydra-page>
  `,
  styles: `
    app-my-box-card + app-my-box-card { margin-top: var(--hy-4); }
    p { color: var(--hy-ink-2); }
    @media (max-width: 860px) { hydra-button[action] { width: 100%; min-height: var(--hy-touch-site); } }
  `,
})
export class MyBoxComponent {
  private readonly api = inject(MyBoxApi);
  protected readonly cashPages = inject(AuthService).can(PERM.CASH_READ);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly boxes = signal<MyBox[] | null>(null);
  protected readonly error = signal(false);

  constructor() { this.load(); }

  protected load(): void {
    this.error.set(false);
    this.api.boxes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: b => this.boxes.set(b), error: () => this.error.set(true) });
  }
}
