import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { Observable, map } from 'rxjs';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { roleLabel } from '@app/core/models/process.model';
import { PROJECT_ROLE_OPTS, ProjectMember } from '@app/core/models/project.model';
import { PERM } from '@app/core/permissions';
import { ProjectService } from '@app/core/services/project.service';
import { UserService } from '@app/core/services/user.service';
import { ChoiceComponent } from '@app/shared/forms/choice.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import type { IconName } from '@app/shared/ui/icons';
import { PanelComponent } from '@app/shared/ui/panel.component';

export const ROLE_ICONS: Record<string, IconName> = { ADMIN: 'rights', MANAGER: 'manage', ENGINEER: 'settings', VIEWER: 'read' };

/** Add someone to the team, or change their role on the chantier (`target`). */
@Component({
  selector: 'app-member-panel',
  imports: [ButtonComponent, ChoiceComponent, ErrorComponent, FieldComponent, PanelComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="target() ? target()!.fullName : 'Ajouter un membre'" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        @if (!target()) {
          @if (failed()) { <hydra-error text="Impossible de lire la liste des personnes." (retry)="loadPeople()" /> }
          <hydra-field label="Personne" for="mp-who" [error]="missing() ? 'Choisissez une personne.' : ''" help="Le métier de chacun est écrit sous son nom.">
            <hydra-pick inputId="mp-who" [options]="free()" [chosen]="who()?.label ?? ''" [invalid]="missing()" placeholder="Nom ou e-mail"
                        emptyText="Personne d'autre à ajouter." (picked)="who.set($event); dirty.set(true); missing.set(false)" />
          </hydra-field>
        }
        <div class="role"><strong>Rôle sur ce chantier</strong><hydra-choice label="Rôle sur ce chantier" [options]="roles" [value]="role()" (valueChange)="role.set($event); dirty.set(true)" /></div>
        <label class="check"><input type="checkbox" [checked]="upload()" (change)="upload.set(!upload()); dirty.set(true)" /> Peut déposer des documents</label>
      </div>
      <div foot><hydra-button [label]="target() ? 'Enregistrer' : 'Ajouter à l\\'équipe'" icon="approve" kind="main" [busy]="busy()" (press)="save()" /></div>
    </hydra-panel>
  `,
  styles: `
    .form, .role { display: grid; gap: var(--hy-5); }
    .role { gap: var(--hy-2); }
    .check { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); font-weight: 600; cursor: pointer; }
    input { width: 20px; height: 20px; accent-color: var(--hy-brand); }
  `,
})
export class MemberPanelComponent {
  private readonly projects = inject(ProjectService);
  private readonly users = inject(UserService);
  private readonly auth = inject(AuthService);
  private readonly msgs = inject(MessageService);
  readonly siteId = input.required<string>();
  readonly members = input.required<ProjectMember[]>();
  /** The member to change; null = add someone. */
  readonly target = input<ProjectMember | null>(null);
  readonly open = model(false);
  readonly saved = output<void>();

  protected readonly roles = PROJECT_ROLE_OPTS.map(o => ({ ...o, icon: ROLE_ICONS[o.value] }));
  protected readonly people = signal<PickOption[]>([]);
  protected readonly free = computed(() => { const inside = new Set(this.members().map(m => m.userId)); return this.people().filter(p => !inside.has(p.id)); });
  protected readonly who = signal<PickOption | null>(null);
  protected readonly role = signal('ENGINEER');
  /** On for a new person, as on the server: who works on a chantier hands in photos and papers (T303). */
  protected readonly upload = signal(true);
  protected readonly dirty = signal(false);
  protected readonly missing = signal(false);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);

  constructor() {
    effect(() => {
      if (!this.open()) return;
      untracked(() => {
        const t = this.target();
        this.who.set(null); this.dirty.set(false); this.missing.set(false);
        this.role.set(t?.projectRole ?? 'ENGINEER'); this.upload.set(t?.canUpload ?? true);
        if (!t && !this.people().length) this.loadPeople();
      });
    });
  }

  /** The full list says the job of each one, but only who manages the accounts may read it; the others get the names. */
  protected loadPeople(): void {
    this.failed.set(false);
    const full = this.auth.can(PERM.USER_CREATE) || this.auth.can(PERM.USER_UPDATE) || this.auth.can(PERM.ROLE_ASSIGN);
    const list: Observable<PickOption[]> = full
      ? this.users.list().pipe(map(l => (l ?? []).map(u => ({ id: u.id, label: u.fullName || u.email, detail: [...(u.roleCodes ?? []).map(roleLabel), u.email].join(' · ') }))))
      : this.users.options().pipe(map(l => (l ?? []).map(u => ({ id: u.id, label: u.fullName }))));
    list.subscribe({ next: l => this.people.set(l), error: () => this.failed.set(true) });
  }

  protected save(): void {
    const t = this.target(), who = this.who();
    if (!t && !who) { this.missing.set(true); return; }
    const body = { projectRole: this.role(), canUpload: this.upload() };
    this.busy.set(true);
    const sent = t ? this.projects.updateMember(this.siteId(), t.userId, body) : this.projects.addMember(this.siteId(), { userId: who!.id, ...body });
    sent.subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.saved.emit(); this.msgs.add({ severity: 'success', summary: t ? 'Rôle enregistré' : 'Ajouté à l\'équipe', detail: t?.fullName ?? who!.label }); },
      error: (e: HttpErrorResponse) => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Rien n\'a changé', detail: e.error?.message ?? 'Enregistrement impossible' }); },
    });
  }
}
