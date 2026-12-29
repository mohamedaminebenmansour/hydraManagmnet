import { ChangeDetectionStrategy, Component, computed, inject, model, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpClient } from '@angular/common/http';
import { MessageService } from 'primeng/api';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ChoiceComponent } from '@app/shared/forms/choice.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { RoleScope, SCOPE_CHOICES, SCOPE_HELP } from './role-scope';

/** T154: a new role, its name and the chantiers it opens. Its rights are ticked on its page, which opens after. */
@Component({
  selector: 'app-role-create',
  imports: [FormsModule, PanelComponent, ButtonComponent, ChoiceComponent, FieldComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel kind="window" title="Nouveau rôle" [(open)]="open" [dirty]="!!name().trim() && !busy()">
      <form id="role-new" (ngSubmit)="create()">
        <hydra-field label="Nom du rôle" for="role-new-name">
          <input id="role-new-name" class="hy-input" name="name" maxlength="80" autocomplete="off" placeholder="Ex. : Pointeur" [ngModel]="name()" (ngModelChange)="name.set($event)" />
        </hydra-field>
        <hydra-field label="Chantiers visibles" for="role-new-scope" [help]="help()">
          <hydra-choice id="role-new-scope" label="Chantiers visibles" [options]="choices" [(value)]="scope" />
        </hydra-field>
        <p>Vous cochez ensuite ses droits.</p>
      </form>
      <hydra-button foot kind="quiet" label="Annuler" (press)="open.set(false)" />
      <hydra-button foot kind="main" icon="add" label="Créer le rôle" [busy]="busy()" [disabled]="!name().trim()" why="Écrivez le nom du rôle." (press)="create()" />
    </hydra-panel>
  `,
  styles: `
    form { display: grid; gap: var(--hy-4); }
    p { margin: 0; color: var(--hy-ink-2); }
  `,
})
export class RoleCreateComponent {
  private readonly http = inject(HttpClient);
  private readonly messages = inject(MessageService);

  readonly open = model(false);
  readonly created = output<string>();

  protected readonly choices = SCOPE_CHOICES;
  protected readonly name = signal('');
  protected readonly scope = signal<string>('ASSIGNED');
  protected readonly busy = signal(false);
  protected readonly help = computed(() => SCOPE_HELP[this.scope() as RoleScope]);

  protected create(): void {
    const label = this.name().trim();
    if (!label || this.busy()) return;
    this.busy.set(true);
    this.http.post<{ id: string }>('/api/roles', { label, permissionCodes: [], scope: this.scope() }).subscribe({
      next: r => {
        this.busy.set(false);
        this.name.set('');
        this.scope.set('ASSIGNED');
        this.open.set(false);
        this.messages.add({ severity: 'success', summary: 'Rôle créé', detail: 'Cochez maintenant ses droits.' });
        this.created.emit(r.id);
      },
      error: err => {
        this.busy.set(false);
        this.messages.add({ severity: 'error', summary: 'Rôle non créé', detail: err?.error?.message ?? 'Réessayez.' });
      },
    });
  }
}
