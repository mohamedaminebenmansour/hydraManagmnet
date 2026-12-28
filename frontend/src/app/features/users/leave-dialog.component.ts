import { ChangeDetectionStrategy, Component, effect, inject, model, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { HeldItem, UserDto } from '@app/core/models/user.model';
import { UserService } from '@app/core/services/user.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { WorkLeftComponent } from './work-left.component';

/** T37 A11 (D179): closing an account, with the company money the person still holds. The access can always be cut at once. */
@Component({
  selector: 'app-leave-dialog',
  imports: [RouterLink, PanelComponent, ButtonComponent, IconComponent, WorkLeftComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel kind="window" title="Désactiver le compte" [open]="!!person()" (openChange)="!$event && person.set(null)">
      @if (person(); as p) {
        @if (items() === null) {
          <p role="status">Lecture de ce que {{ p.fullName }} tient encore…</p>
        } @else if (items()!.length) {
          <p><b>{{ p.fullName }}</b> a encore de l'argent de la société&nbsp;:</p>
          <ul>
            @for (i of items(); track i.text) {
              <li><hydra-icon name="count" />
                <span>{{ i.text }}
                  @if (i.potId) { <a [routerLink]="['/tresorerie/caisses', i.potId]" (click)="person.set(null)">Ouvrir la caisse</a> }
                  @if (i.partyId) { <a routerLink="/tresorerie/avances" (click)="person.set(null)">Ouvrir les avances</a> }
                </span></li>
            }
          </ul>
          <p>Réglez-le d'abord. En cas d'urgence, coupez l'accès maintenant&nbsp;: la caisse restera signalée sur l'accueil.</p>
        } @else {
          <p>{{ p.fullName }} ne tient ni caisse ni avance. Son accès sera coupé tout de suite, partout.</p>
        }
        <app-work-left [person]="p.id" />
        @if (failed()) { <p class="bad" role="alert">{{ failed() }}</p> }
      }
      <hydra-button foot kind="quiet" label="Annuler" (press)="person.set(null)" />
      @if (items(); as left) {
        <hydra-button foot kind="danger" icon="close" [label]="left.length ? 'Couper l\\'accès maintenant' : 'Désactiver'" [busy]="busy()" (press)="close(person()!, left.length > 0)" />
      }
    </hydra-panel>
  `,
  styles: [`
    p { margin: 0 0 var(--hy-3); }
    ul { list-style: none; margin: 0 0 var(--hy-3); padding: 0; display: grid; gap: var(--hy-2); }
    li { display: flex; gap: var(--hy-2); padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); }
    li a { color: var(--hy-brand-strong); font-weight: 600; white-space: nowrap; }
    .bad { color: var(--hy-bad); }
  `],
})
export class LeaveDialogComponent {
  private readonly api = inject(UserService);
  private readonly msgs = inject(MessageService);

  readonly person = model<UserDto | null>(null);
  readonly left = output<UserDto>();
  /** null: not read yet. */
  protected readonly items = signal<HeldItem[] | null>(null);
  protected readonly busy = signal(false);
  protected readonly failed = signal('');

  constructor() {
    effect(onCleanup => {
      const p = this.person();
      this.items.set(null);
      this.failed.set('');
      if (!p) return;
      const sub = this.api.held(p.id).subscribe({
        next: list => this.items.set(list),
        error: err => this.failed.set(err?.error?.message ?? 'Lecture impossible. Fermez, puis réessayez.'),
      });
      onCleanup(() => sub.unsubscribe());
    });
  }

  protected close(p: UserDto, cutNow: boolean): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.api.deactivate(p.id, cutNow).subscribe({
      next: () => {
        this.busy.set(false);
        this.person.set(null);
        this.msgs.add({ severity: 'success', summary: 'Compte désactivé', detail: cutNow ? 'Il reste de l\'argent à reprendre.' : undefined });
        this.left.emit({ ...p, isActive: false, status: 'INACTIVE' });
      },
      error: err => { this.busy.set(false); this.failed.set(err?.error?.message ?? 'Le compte n\'a pas été désactivé. Réessayez.'); },
    });
  }
}
