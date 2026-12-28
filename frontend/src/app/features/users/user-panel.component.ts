import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { Component, EventEmitter, Input, Output, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InputTextModule } from 'primeng/inputtext';
import { DatePickerModule } from 'primeng/datepicker';
import { DrawerModule } from 'primeng/drawer';
import { MessageService } from 'primeng/api';
import { changedByOther } from '@app/core/edition';
import { RoleOption, UserService } from '@app/core/services/user.service';
import { AccountService } from '@app/core/services/account.service';
import { UserDto, UserActivity } from '@app/core/models/user.model';
import { LeaveDialogComponent } from './leave-dialog.component';
import { PhoneCodeComponent } from '@app/shared/phone-code.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { roleVisual, avatarGradient, initials, ROLE_OPTIONS } from '@app/shared/hydra-design';
import { userStatusVisual } from './user-status';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

@Component({
    selector: 'app-user-panel',
    imports: [LoadingComponent, ButtonComponent, HistoryComponent, FormsModule, InputTextModule, DatePickerModule, DrawerModule, LeaveDialogComponent, PhoneCodeComponent],
    templateUrl: './user-panel.component.html',
    styleUrl: './user-panel.component.scss'
})
export class UserPanelComponent {
  private userService = inject(UserService);
  private accountService = inject(AccountService);
  private msgs = inject(MessageService);
  private auth = inject(AuthService);
  protected readonly mayConnect = computed(() => this.auth.can(PERM.USER_UPDATE) && !this.isOwner() && !!this.user()?.isActive && this.user()?.email !== this.auth.me()?.email);
  protected readonly mayReadHistory = this.auth.can(PERM.USER_CREATE) || this.auth.can(PERM.USER_UPDATE);

  visible = signal(false);
  user = signal<UserDto | null>(null);
  tab = signal<'profil' | 'roles' | 'chantiers' | 'activite' | 'securite'>('profil');

  // Profil editing
  editFullName = '';
  editPhone = '';
  editJobTitle = '';
  savingProfile = signal(false);

  // Roles editing
  editRoles = new Set<string>();
  overrideReason = '';
  conflictMsg = signal<string | null>(null);
  savingRoles = signal(false);

  // Activity
  activity = signal<UserActivity[]>([]);
  activityLoading = signal(false);

  // Mail
  mailEnabled = signal(false);

  /** The person whose account is being closed. */
  leaving = signal<UserDto | null>(null);

  roleOptions = signal<RoleOption[]>(ROLE_OPTIONS);

  @Output() userChanged = new EventEmitter<UserDto>();
  @Output() tempPasswordShown = new EventEmitter<{ name: string; pw: string }>();

  avatarBg = computed(() => avatarGradient(this.user()?.email));
  avatarInitials = computed(() => initials(this.user()?.fullName));
  statusV = computed(() => userStatusVisual(this.user()?.status));

  isOwner = computed(() => this.user()?.isOwner ?? false);
  isPending = computed(() => this.user()?.status === 'PENDING');

  constructor() {
    this.accountService.mailStatus().subscribe({
      next: s => this.mailEnabled.set(s.enabled),
      error: () => this.mailEnabled.set(false)
    });
  }

  open(u: UserDto): void {
    this.fill(u);
    this.visible.set(true);
    this.tab.set('profil');
    this.userService.roleOptions().subscribe(all => this.roleOptions.set(all));
    // The list may be an hour old: the form shows the account as it is now.
    this.userService.get(u.id).subscribe({ next: now => { if (this.user() === u && this.editFullName === u.fullName) this.fill(now); }, error: () => undefined });
  }

  private fill(u: UserDto): void {
    this.user.set(u);
    this.editFullName = u.fullName;
    this.editPhone = u.phone ?? '';
    this.editJobTitle = u.jobTitle ?? '';
    this.editRoles = new Set(u.roleCodes);
    this.overrideReason = '';
    this.conflictMsg.set(null);
  }

  saveProfile(): void {
    const u = this.user();
    if (!u) return;
    this.savingProfile.set(true);
    this.userService.update(u.id, { fullName: this.editFullName }, u.edition).subscribe({
      next: (updated) => {
        this.savingProfile.set(false);
        this.user.set(updated);
        this.userChanged.emit(updated);
        this.msgs.add({ severity: 'success', summary: 'Profil enregistré' });
      },
      error: (err) => {
        this.savingProfile.set(false);
        if (!changedByOther(err)) this.msgs.add({ severity: 'error', summary: 'Erreur', detail: err?.error?.message ?? 'Erreur' });
      }
    });
  }

  toggleRole(code: string): void {
    if (this.editRoles.has(code)) this.editRoles.delete(code);
    else this.editRoles.add(code);
  }

  saveRoles(force: boolean): void {
    const u = this.user();
    if (!u) return;
    this.savingRoles.set(true);
    this.conflictMsg.set(null);
    this.userService.assignRoles(u.id, {
      roleCodes: [...this.editRoles],
      overrideReason: force ? this.overrideReason : undefined
    }, u.edition).subscribe({
      next: (updated) => {
        this.savingRoles.set(false);
        this.user.set(updated);
        this.userChanged.emit(updated);
        this.msgs.add({ severity: 'success', summary: 'Rôles mis à jour' });
      },
      error: (err) => {
        this.savingRoles.set(false);
        if (err?.status === 409 && err?.error?.code === 'TOXIC_PAIR') {
          this.conflictMsg.set(err.error.message ?? 'Conflit de rôles');
        } else if (!changedByOther(err)) {
          this.msgs.add({ severity: 'error', summary: 'Erreur', detail: err?.error?.message ?? 'Erreur' });
        }
      }
    });
  }

  loadActivity(): void {
    const u = this.user();
    if (!u) return;
    this.activityLoading.set(true);
    this.userService.activity(u.id).subscribe({
      next: (a) => { this.activity.set(a); this.activityLoading.set(false); },
      error: () => { this.activity.set([]); this.activityLoading.set(false); }
    });
  }

  resetPassword(): void {
    const u = this.user();
    if (!u) return;
    this.userService.resetPassword(u.id).subscribe({
      next: (r) => {
        if (r.temporaryPassword) {
          this.tempPasswordShown.emit({ name: u.fullName, pw: r.temporaryPassword });
          this.msgs.add({ severity: 'info', summary: 'Mot de passe réinitialisé',
            detail: 'Le nouveau mot de passe temporaire est affiché.' });
        } else {
          this.msgs.add({ severity: 'success', summary: 'Mot de passe réinitialisé' });
        }
      },
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur',
        detail: err?.error?.message ?? 'Erreur' })
    });
  }

  sendResetLink(): void {
    const u = this.user();
    if (!u) return;
    this.userService.sendResetLink(u.id).subscribe({
      next: () => this.msgs.add({ severity: 'success', summary: 'Lien envoyé',
        detail: `à ${u.email}` }),
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur',
        detail: err?.error?.message ?? "L'email n'est pas configuré" })
    });
  }

  resendInvitation(): void {
    const u = this.user();
    if (!u) return;
    this.userService.resendInvitation(u.id).subscribe({
      next: () => this.msgs.add({ severity: 'success', summary: 'Invitation renvoyée',
        detail: `à ${u.email}` }),
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur',
        detail: err?.error?.message ?? 'Erreur' })
    });
  }

  closed(u: UserDto): void {
    this.user.set(u);
    this.userChanged.emit(u);
  }

  // ── helpers ────────────────────────────────────────────────────────
  roleColor(code: string): string { return roleVisual(code).color; }
  roleSoft(code: string): string { return roleVisual(code).soft; }
  roleIcon(code: string): string { return roleVisual(code).icon; }
  roleLabel(code: string): string { return this.roleOptions().find(r => r.code === code)?.label ?? roleVisual(code).label; }

  relativeTime(iso: string): string {
    const d = new Date(iso);
    if (isNaN(d.getTime())) return '';
    const diff = Date.now() - d.getTime();
    const m = Math.floor(diff / 60000);
    if (m < 1) return "à l'instant";
    if (m < 60) return `il y a ${m} min`;
    const h = Math.floor(m / 60);
    if (h < 24) return `il y a ${h} h`;
    const days = Math.floor(h / 24);
    if (days < 30) return `il y a ${days} j`;
    return d.toLocaleDateString('fr-FR');
  }
}
