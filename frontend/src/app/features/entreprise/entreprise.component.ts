import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { HistoryComponent } from '@app/shared/history/history.component';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CompanyService, CompanyProfile } from '@app/core/services/company.service';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { ControlsComponent } from './controls.component';
import { FolderDefaultsComponent } from './folder-defaults.component';
import { CompanyFormComponent } from './company-form.component';
import { CompanyLogoComponent } from './company-logo.component';
import { CompanyPreviewComponent } from './company-preview.component';
import { GroupementsComponent } from './groupements.component';
import { NoticeSettingsComponent } from './notice-settings.component';
import { PushSettingsComponent } from './push-settings.component';
import { PayCircuitComponent } from './pay-circuit.component';
import { SizeCircuitComponent } from './size-circuit.component';
import { SecondStepRuleComponent } from './second-step-rule.component';
import { SupportAccessComponent } from './support-access.component';
import { TakeoutComponent } from './takeout.component';
import { TaxRatesComponent } from './tax-rates.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';

@Component({
    selector: 'app-entreprise',
    imports: [PageComponent, ButtonComponent, HistoryComponent,
        LoadErrorComponent, CompanyFormComponent, CompanyLogoComponent, CompanyPreviewComponent, GroupementsComponent, NoticeSettingsComponent, PayCircuitComponent, PushSettingsComponent, SizeCircuitComponent, SecondStepRuleComponent, SupportAccessComponent, TakeoutComponent, TaxRatesComponent, ControlsComponent, FolderDefaultsComponent
    ],
    template: `
    <hydra-page class="page" title="Entreprise" sub="Les informations imprimées sur vos bons de commande, décomptes et factures.">
        <ng-container ngProjectAs="[action]">
          @if (profile()) {
          <button class="completeness-chip" [class.complete]="profile()!.complet" (click)="goToFirstMissing()">
            @if (profile()!.complet) {
              <i class="pi pi-check-circle"></i> Profil complet
            } @else {
              <i class="pi pi-exclamation-triangle"></i> {{ missingCount() }} information(s) manquante(s)
            }
          </button>
        }
        </ng-container>

      @if (loading()) {
        <div class="state"><i class="pi pi-spin pi-spinner"></i> Chargement…</div>
      }
      @if (!loading() && loadError()) {
        <app-load-error message="Impossible de charger le profil." (retry)="load()" />
      }

      @if (staleProfile()) {
        <div class="banner banner-warn">
          <i class="pi pi-exclamation-triangle"></i> Le profil a été modifié par quelqu'un d'autre.
          <hydra-button label="Recharger" kind="main" (press)="load()" />
        </div>
      }

      @if (profile()) {
        <app-company-preview [edit]="edit" [logo]="profile()!.hasLogo ? logoUrl : null" />

        <!-- Tabs -->
        <div class="tabs">
          <button class="tab" [class.active]="tab() === 'identite'" (click)="tab.set('identite')">Identité</button>
          <button class="tab" [class.active]="tab() === 'adresse'" (click)="tab.set('adresse')">Adresse et contact</button>
          <button class="tab" [class.active]="tab() === 'banque'" (click)="tab.set('banque')">Banque</button>
          <button class="tab" [class.active]="tab() === 'logo'" (click)="tab.set('logo')">Logo</button>
          <button class="tab" [class.active]="tab() === 'groupements'" (click)="tab.set('groupements')">Groupements</button>
          <button class="tab" [class.active]="tab() === 'taux'" (click)="tab.set('taux')">Taux</button>
          <button class="tab" [class.active]="tab() === 'emails'" (click)="tab.set('emails')">E-mails et notifications</button>
          <button class="tab" [class.active]="tab() === 'controles'" (click)="tab.set('controles')">Contrôles</button>
          @if (mayPay) { <button class="tab" [class.active]="tab() === 'commandes'" (click)="tab.set('commandes')">Commandes</button> }
          @if (mayPay) { <button class="tab" [class.active]="tab() === 'paiements'" (click)="tab.set('paiements')">Paiements</button> }
          <button class="tab" [class.active]="tab() === 'dossiers'" (click)="tab.set('dossiers')">Dossiers</button>
          <button class="tab" [class.active]="tab() === 'connexion'" (click)="tab.set('connexion')">Connexion</button>
          @if (owner) { <button class="tab" [class.active]="tab() === 'donnees'" (click)="tab.set('donnees')">Mes données</button> }
          @if (owner) { <button class="tab" [class.active]="tab() === 'support'" (click)="tab.set('support')">Support</button> }
        </div>

        @if (tab() === 'taux') { <div class="tab-content"><app-tax-rates /></div> }
        @if (tab() === 'controles') { <div class="tab-content"><app-controls /></div> }
        @if (tab() === 'commandes' && mayPay) { <div class="tab-content"><app-size-circuit /></div> }
        @if (tab() === 'paiements' && mayPay) { <div class="tab-content"><app-pay-circuit /></div> }
        @if (tab() === 'dossiers') { <div class="tab-content"><app-folder-defaults /></div> }
        @if (tab() === 'emails') { <div class="tab-content"><app-push-settings /><app-notice-settings /></div> }
        @if (tab() === 'connexion') { <div class="tab-content"><app-second-step-rule /></div> }
        @if (tab() === 'donnees' && owner) { <div class="tab-content"><app-takeout /></div> }
        @if (tab() === 'support' && owner) { <div class="tab-content"><app-support-access /></div> }

        @if (tab() === 'identite' || tab() === 'adresse' || tab() === 'banque') {
          <app-company-form class="tab-content" [tab]="tab()" [edit]="edit" [errors]="fieldErrors()" [saving]="saving()" (cleared)="clearFieldError($event)" (save)="saveProfile()" />
        }
        <!-- Logo tab -->
        @if (tab() === 'logo') {
          <app-company-logo class="tab-content" [logo]="profile()!.hasLogo ? logoUrl : null" (changed)="logoChanged()" />
        }

        <!-- Groupements tab -->
        @if (tab() === 'groupements') { <app-groupements class="tab-content" [profile]="profile()" />
        }
      }
      @if (profile()) { <hydra-history kind="COMPANY" [mark]="profile()" /> }
    </hydra-page>

  `,
    styles: [`
    .page { display: flex; flex-direction: column; gap: var(--hy-4); }
    .completeness-chip { padding: var(--hy-2) var(--hy-4); border-radius: 999px; font-size: var(--hy-text-s); font-weight: 600; display: flex; align-items: center; gap: 6px; background: var(--hy-wait-soft); color: var(--hy-wait); border: none; cursor: pointer; }
    .completeness-chip.complete { background: var(--hy-ok-soft); color: var(--hy-ok); }
    .state { padding: 60px; text-align: center; color: var(--hy-ink-2); }
    .banner { padding: 10px var(--hy-3); border-radius: var(--hy-r-s); display: flex; align-items: center; gap: var(--hy-2); font-size: var(--hy-text-s); }
    .banner-warn { background: var(--hy-wait-soft); color: var(--hy-wait); }
    .tabs { display: flex; gap: 2px; border-bottom: 1px solid var(--hy-line); overflow-x: auto; }
    .tab { padding: 10px var(--hy-4); border: none; background: none; cursor: pointer; font-size: var(--hy-text); font-weight: 600; color: var(--hy-ink-2); white-space: nowrap; border-bottom: 2px solid transparent; }
    .tab.active { color: var(--hy-brand-strong); border-bottom-color: var(--hy-brand-strong); }
    .tab-content { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: 0 0 12px 12px; padding: 20px; }
  `]
})
export class EntrepriseComponent implements OnInit {
  private company = inject(CompanyService);
  private msgs = inject(MessageService);

  profile = signal<CompanyProfile | null>(null);
  loading = signal(true);
  loadError = signal(false);
  saving = signal(false);
  staleProfile = signal(false);
  protected readonly mayPay = inject(AuthService).can(PERM.PROCESS_ADMIN);
  /** T201: taking everything away and letting the support in are acts of the gérant alone. */
  protected readonly owner = !!inject(AuthService).me()?.isOwner;
  tab = signal(inject(ActivatedRoute).snapshot.queryParamMap.get('onglet') ?? 'identite');

  logoUrl = '/api/company/logo';

  // Edit model — kept separate so the preview can read it live while typing
  edit: any = {};

  // Field errors from server (400 VALIDATION)
  fieldErrors = signal<Record<string, string>>({});

  missingCount = computed(() => this.profile()?.manquants?.length ?? 0);

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.loadError.set(false);
    this.staleProfile.set(false);
    this.company.getProfile().subscribe({
      next: (p) => {
        this.profile.set(p);
        this.edit = {
          pays: p.pays,
          raisonSociale: p.raisonSociale ?? '',
          nomCommercial: p.nomCommercial ?? '',
          formeJuridique: p.formeJuridique ?? null,
          matriculeFiscal: p.matriculeFiscal ?? '',
          rne: p.rne ?? '',
          capital: p.capital ?? '',
          assujettiTva: p.assujettiTva,
          adresse: p.adresse ?? '',
          codePostal: p.codePostal ?? '',
          ville: p.ville ?? '',
          gouvernorat: p.gouvernorat ?? '',
          telephone: p.telephone ?? '',
          email: p.email ?? '',
          siteWeb: p.siteWeb ?? '',
          banque: p.banque ?? '',
          rib: p.rib ?? '',
          version: p.version,
        };
        this.loading.set(false);
      },
      error: () => { this.loadError.set(true); this.loading.set(false); },
    });
  }

  goToFirstMissing(): void {
    const p = this.profile();
    if (!p || p.complet) return;
    const first = p.manquants[0];
    if (first?.includes('raison') || first?.includes('matricule')) this.tab.set('identite');
    else if (first?.includes('adresse') || first?.includes('ville') || first?.includes('téléphone')) this.tab.set('adresse');
    else if (first?.includes('RIB')) this.tab.set('banque');
  }

  clearFieldError(field: string): void {
    if (this.fieldErrors()[field]) {
      const next = { ...this.fieldErrors() };
      delete next[field];
      this.fieldErrors.set(next);
    }
  }

  // ── Profile save ──────────────────────────────────────────────────────

  saveProfile(): void {
    this.saving.set(true);
    this.staleProfile.set(false);
    const body: any = { ...this.edit };
    // Clean empty strings → undefined
    for (const key of Object.keys(body)) {
      if (body[key] === '') body[key] = undefined;
    }
    this.company.updateProfile(body).subscribe({
      next: (p) => {
        this.profile.set(p);
        this.edit.version = p.version;
        this.saving.set(false);
        this.fieldErrors.set({});
        this.msgs.add({ severity: 'success', summary: 'Profil enregistré' });
      },
      error: (err) => {
        this.saving.set(false);
        if (err?.status === 400 && err?.error?.code === 'VALIDATION') {
          const fields = err.error.fields ?? {};
          this.fieldErrors.set(fields);
          // Switch to the tab of the first field in error
          const first = Object.keys(fields)[0];
          if (first) this.switchToTabOf(first);
          const firstErr = Object.values(fields)[0] as string;
          this.msgs.add({ severity: 'error', summary: 'Erreur de validation', detail: firstErr });
        } else if (err?.status === 409) {
          this.staleProfile.set(true);
          this.msgs.add({ severity: 'warn', summary: 'Conflit',
            detail: err?.error?.message ?? "Le profil a été modifié par quelqu'un d'autre." });
        } else {
          this.msgs.add({ severity: 'error', summary: 'Erreur',
            detail: err?.error?.message ?? 'Enregistrement impossible.' });
        }
      },
    });
  }

  private switchToTabOf(field: string): void {
    const fields = {
      identite: ['raisonSociale', 'nomCommercial', 'formeJuridique', 'matriculeFiscal', 'rne', 'capital'], banque: ['banque', 'rib'],
      adresse: ['adresse', 'codePostal', 'ville', 'gouvernorat', 'telephone', 'email', 'siteWeb'] };
    const place = Object.entries(fields).find(([, names]) => names.includes(field));
    if (place) this.tab.set(place[0]);
  }

  protected logoChanged(): void {
    this.logoUrl = '/api/company/logo?t=' + Date.now();
    this.load();
  }


}
