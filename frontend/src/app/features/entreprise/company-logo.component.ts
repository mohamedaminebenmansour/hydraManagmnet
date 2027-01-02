import { Component, inject, input, output } from '@angular/core';
import { MessageService } from 'primeng/api';
import { CompanyService } from '@app/core/services/company.service';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';

/** « Entreprise », Logo: the picture printed on the papers, in its two sizes; choose another one or take it away. */
@Component({
  selector: 'app-company-logo',
  imports: [ButtonComponent],
  template: `
    <div class="logo-tab">
      <div class="logo-sizes">
        @if (logo()) {
          <div class="logo-size"><img [src]="logo()" alt="Logo 64px" style="max-height:64px" /></div>
          <div class="logo-size"><img [src]="logo()" alt="Logo 32px" style="max-height:32px" /></div>
          <hydra-button label="Retirer le logo" icon="remove" (press)="confirmDeleteLogo()" />
        } @else {
          <p>Logo absent.</p>
        }
      </div>
      <div class="upload-zone">
        <p>PNG ou JPEG, 1 Mo maximum. Fond transparent conseillé.</p>
        <input type="file" accept="image/png,image/jpeg" (change)="onLogoPick($event)" style="display:none" #fileInput />
        <hydra-button label="Choisir un fichier" icon="upload" kind="main" (press)="fileInput.click()" />
      </div>
    </div>
  
  `,
  styles: `
    :host { display: block; }
    .logo-tab { display: flex; flex-direction: column; gap: var(--hy-4); }
    .logo-sizes { display: flex; flex-wrap: wrap; gap: var(--hy-4); align-items: center; }
    .logo-size { background: var(--hy-ground); padding: var(--hy-2); border-radius: var(--hy-r-s); border: 1px solid var(--hy-line); }
    .upload-zone { padding: var(--hy-4); border: 2px dashed var(--hy-line); border-radius: var(--hy-r-s); text-align: center; }
    .upload-zone p { color: var(--hy-ink-2); font-size: var(--hy-text-s); margin: 0 0 var(--hy-2); }
  `,
})
export class CompanyLogoComponent {
  private readonly company = inject(CompanyService);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  /** The address of the picture, null when there is none. */
  readonly logo = input<string | null>(null);
  readonly changed = output<void>();

  onLogoPick(event: Event): void {
    const input = event.target as HTMLInputElement;
    if (!input.files || input.files.length === 0) return;
    const file = input.files[0];
    if (file.size > 1_048_576) {
      this.msgs.add({ severity: 'error', summary: 'Logo trop volumineux', detail: 'Le logo dépasse 1 Mo.' });
      return;
    }
    this.company.uploadLogo(file).subscribe({
      next: () => {
        this.msgs.add({ severity: 'success', summary: 'Logo enregistré' });
        this.changed.emit();
      },
      error: (err) => {
        const code = err?.error?.code;
        if (code === 'LOGO_TOO_LARGE') {
          this.msgs.add({ severity: 'error', summary: 'Logo trop volumineux', detail: 'Le logo dépasse 1 Mo.' });
        } else if (code === 'LOGO_TYPE') {
          this.msgs.add({ severity: 'error', summary: 'Format refusé', detail: 'Format accepté : PNG ou JPEG.' });
        } else {
          this.msgs.add({ severity: 'error', summary: 'Erreur', detail: err?.error?.message ?? 'Upload impossible.' });
        }
      },
    });
  }

  async confirmDeleteLogo(): Promise<void> {
    if (await this.asker.ask({ title: 'Retirer le logo', text: 'Voulez-vous vraiment retirer le logo ?', yes: 'Oui, retirer', danger: true })) this.deleteLogo();
  }

  deleteLogo(): void {
    this.company.deleteLogo().subscribe({
      next: () => {
        this.msgs.add({ severity: 'success', summary: 'Logo retiré' });
        this.changed.emit();
      },
      error: () => this.msgs.add({ severity: 'error', summary: 'Erreur', detail: 'Suppression impossible.' }),
    });
  }
}
