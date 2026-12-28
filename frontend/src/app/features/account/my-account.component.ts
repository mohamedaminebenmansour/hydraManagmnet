import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InputTextModule } from 'primeng/inputtext';
import { DatePickerModule } from 'primeng/datepicker';
import { DialogModule } from 'primeng/dialog';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { AccountService, MyProfile } from '@app/core/services/account.service';
import { PasswordFieldComponent } from '@app/shared/password-field.component';
import { PhoneCodeComponent } from '@app/shared/phone-code.component';
import { NoticeChoiceComponent } from './notice-choice.component';
import { PushChoiceComponent } from './push-choice.component';
import { SecondStepComponent } from './second-step.component';
import { roleVisual, projectRoleVisual, avatarGradient, initials } from '@app/shared/hydra-design';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

@Component({
    selector: 'app-my-account',
    imports: [LoadingComponent, PageComponent, ButtonComponent, FormsModule, InputTextModule, DatePickerModule, DialogModule, NoticeChoiceComponent, PasswordFieldComponent, PhoneCodeComponent, PushChoiceComponent, SecondStepComponent],
    templateUrl: './my-account.component.html',
    styleUrl: './my-account.component.scss'
})
export class MyAccountComponent implements OnInit {
  private account = inject(AccountService);
  private auth = inject(AuthService);
  private msgs = inject(MessageService);

  profile = signal<MyProfile | null>(null);
  loading = signal(true);
  error = signal<string | null>(null);

  // Profil editing
  editFullName = '';
  editPhone = '';
  editJobTitle = '';
  savingProfile = signal(false);

  // Change password dialog
  showChangePw = signal(false);
  oldPw = '';
  newPw = '';
  savingPw = signal(false);
  pwServerError = signal<string | null>(null);

  // Revoke others dialog
  showRevoke = signal(false);
  revoking = signal(false);

  // Absence
  absentUntil: Date | null = null;
  savingAbsence = signal(false);

  avatarBg = computed(() => avatarGradient(this.profile()?.email ?? this.auth.me()?.email));
  avatarInitials = computed(() => initials(this.profile()?.fullName ?? this.auth.me()?.fullName));

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.account.myProfile().subscribe({
      next: (p) => {
        this.profile.set(p);
        this.editFullName = p.fullName;
        this.editPhone = p.phone;
        this.editJobTitle = p.jobTitle;
        if (p.absentUntil) {
          const d = new Date(p.absentUntil);
          if (!isNaN(d.getTime())) this.absentUntil = d;
        }
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.error.set('Impossible de charger votre profil.');
      }
    });
  }

  profileChanged(): boolean {
    const p = this.profile();
    if (!p) return false;
    return this.editFullName !== p.fullName
      || this.editPhone !== (p.phone ?? '')
      || this.editJobTitle !== (p.jobTitle ?? '');
  }

  saveProfile(): void {
    this.savingProfile.set(true);
    this.account.updateProfile(this.editFullName, this.editPhone, this.editJobTitle).subscribe({
      next: (p) => {
        this.profile.set(p);
        this.savingProfile.set(false);
        this.msgs.add({ severity: 'success', summary: 'Profil enregistré' });
      },
      error: (err) => {
        this.savingProfile.set(false);
        this.msgs.add({ severity: 'error', summary: 'Erreur',
          detail: err?.error?.message ?? 'Enregistrement impossible' });
      }
    });
  }

  savePassword(): void {
    this.savingPw.set(true);
    this.pwServerError.set(null);
    this.account.changePassword(this.oldPw, this.newPw).subscribe({
      next: () => {
        this.savingPw.set(false);
        this.showChangePw.set(false);
        this.oldPw = '';
        this.newPw = '';
        this.msgs.add({ severity: 'success', summary: 'Mot de passe modifié' });
      },
      error: (err) => {
        this.savingPw.set(false);
        if (err?.status === 400 && err?.error?.code === 'WEAK_PASSWORD') {
          this.pwServerError.set(err.error.message ?? 'Mot de passe trop faible');
        } else {
          this.pwServerError.set(err?.error?.message ?? 'Erreur');
        }
      }
    });
  }

  confirmRevoke(): void {
    this.revoking.set(true);
    this.account.revokeOthers().subscribe({
      next: () => {
        this.revoking.set(false);
        this.showRevoke.set(false);
        this.msgs.add({ severity: 'success', summary: 'Autres appareils déconnectés' });
      },
      error: (err) => {
        this.revoking.set(false);
        this.msgs.add({ severity: 'error', summary: 'Erreur',
          detail: err?.error?.message ?? 'Action impossible' });
      }
    });
  }

  saveAbsence(): void {
    this.savingAbsence.set(true);
    const dateStr = this.absentUntil ? this.toYmd(this.absentUntil) : null;
    this.account.setAbsence(dateStr).subscribe({
      next: () => {
        this.savingAbsence.set(false);
        // reload profile to reflect the change
        this.load();
        this.msgs.add({ severity: 'success', summary: 'Absence enregistrée' });
      },
      error: (err) => {
        this.savingAbsence.set(false);
        this.msgs.add({ severity: 'error', summary: 'Erreur',
          detail: err?.error?.message ?? 'Enregistrement impossible' });
      }
    });
  }

  clearAbsence(): void {
    this.absentUntil = null;
    this.saveAbsence();
  }

  // ── formatting helpers ─────────────────────────────────────────────
  lastLoginLabel(): string {
    const v = this.profile()?.lastLoginAt;
    if (!v) return '—';
    return this.relativeTime(v);
  }

  passwordChangedLabel(): string {
    const v = this.profile()?.passwordChangedAt;
    if (!v) return '—';
    const d = new Date(v);
    return isNaN(d.getTime()) ? '—' : d.toLocaleDateString('fr-FR');
  }

  absenceLabel(): string {
    const v = this.profile()?.absentUntil;
    if (!v) return '';
    const d = new Date(v);
    return isNaN(d.getTime()) ? '' : d.toLocaleDateString('fr-FR');
  }

  private relativeTime(iso: string): string {
    const d = new Date(iso);
    if (isNaN(d.getTime())) return '—';
    const diff = Date.now() - d.getTime();
    const h = Math.floor(diff / 3600000);
    if (h < 1) return "à l'instant";
    if (h < 24) return `il y a ${h} h`;
    const days = Math.floor(h / 24);
    if (days < 30) return `il y a ${days} j`;
    return d.toLocaleDateString('fr-FR');
  }

  private toYmd(d: Date): string {
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
  }

  // ── role visual helpers ─────────────────────────────────────────────
  roleColor(code: string): string { return roleVisual(code).color; }
  roleSoft(code: string): string { return roleVisual(code).soft; }
  roleIcon(code: string): string { return roleVisual(code).icon; }
  projRoleColor(role: string): string { return projectRoleVisual(role).color; }
  projRoleLabel(role: string): string { return projectRoleVisual(role).label; }
}
