import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { map } from 'rxjs';
import { HistoryComponent } from '@app/shared/history/history.component';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CompanyService, CompanyProfile } from '@app/core/services/company.service';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { ControlsComponent } from './controls.component';
import { DeliverySettingComponent } from './delivery-setting.component';
import { FolderDefaultsComponent } from './folder-defaults.component';
import { CompanyFormComponent } from './company-form.component';
import { CompanyLogoComponent } from './company-logo.component';
import { CompanyPreviewComponent } from './company-preview.component';
import { GroupementsComponent } from './groupements.component';
import { NoticeSettingsComponent } from './notice-settings.component';
import { PushSettingsComponent } from './push-settings.component';
import { PayCircuitComponent } from './pay-circuit.component';
import { PaperNumbersComponent } from './paper-numbers.component';
import { UsualConditionsComponent } from './usual-conditions.component';
import { SettingsNavComponent, settingsFor } from './settings-nav.component';
import { SizeCircuitComponent } from './size-circuit.component';
import { SecondStepRuleComponent } from './second-step-rule.component';
import { SupportAccessComponent } from './support-access.component';
import { TakeoutComponent } from './takeout.component';
import { TaxRatesComponent } from './tax-rates.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

@Component({
    selector: 'app-entreprise',
    imports: [PaperNumbersComponent, UsualConditionsComponent, LoadingComponent, PageComponent, ButtonComponent, HistoryComponent,
        LoadErrorComponent, CompanyFormComponent, CompanyLogoComponent, CompanyPreviewComponent, GroupementsComponent, NoticeSettingsComponent, PayCircuitComponent, PushSettingsComponent, SizeCircuitComponent, SecondStepRuleComponent, SettingsNavComponent, SupportAccessComponent, TakeoutComponent, TaxRatesComponent, ControlsComponent, DeliverySettingComponent, FolderDefaultsComponent
    ],
    template: `
    <hydra-page class="page" title="Entreprise" sub="Vos papiers, vos règles et vos données.">
        <ng-container ngProjectAs="[action]">
          <hydra-button icon="pieces" label="Ce que nous utilisons" link="/entreprise/modules" />
          @if (profile()) {
          <button class="completeness-chip" [class.complete]="profile()!.complet" (click)="goToFirstMissing()">
            @if (profile()!.complet) {
              <i class="pi pi-check-circle"></i> Profil complet
            } @else {
              <i class="pi pi-exclamation-triangle"></i> {{ missingCount() }} {{ missingCount() > 1 ? 'informations manquantes' : 'information manquante' }}
            }
          </button>
        }
        </ng-container>

      @if (loading()) {
        <hydra-loading shape="page" />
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
        <div class="cols" [class.first]="!asked()">
        <app-settings-nav [groups]="groups" [current]="tab()" />
        <div class="one">
        <hydra-button class="back" kind="quiet" icon="back" label="Tous les réglages" link="/entreprise" />
        <h2>{{ title() }}</h2>
        @if (onPaper()) { <app-company-preview [edit]="edit" [logo]="profile()!.hasLogo ? logoUrl : null" /> }

        @if (tab() === 'taux') { <div class="tab-content"><app-usual-conditions /><app-tax-rates /></div> }
        @if (tab() === 'controles') { <div class="tab-content"><app-controls /></div> }
        @if (tab() === 'commandes' && mayPay) { <div class="tab-content"><app-size-circuit /></div> }
        @if (tab() === 'paiements' && mayPay) { <div class="tab-content"><app-pay-circuit /></div> }
        @if (tab() === 'livraisons') { <div class="tab-content"><app-delivery-setting /></div> }
        @if (tab() === 'dossiers') { <div class="tab-content"><app-folder-defaults /></div> }
        @if (tab() === 'emails') { <div class="tab-content"><app-push-settings /><app-notice-settings /></div> }
        @if (tab() === 'connexion') { <div class="tab-content"><app-second-step-rule /></div> }
        @if (tab() === 'donnees' && owner) { <div class="tab-content"><app-takeout /></div> }
        @if (tab() === 'support' && owner) { <div class="tab-content"><app-support-access /></div> }

        @if (tab() === 'identite' || tab() === 'adresse' || tab() === 'banque') {
          <app-company-form class="tab-content" [tab]="tab()" [edit]="edit" [errors]="fieldErrors()" [saving]="saving()" (cleared)="clearFieldError($event)" (save)="saveProfile()" />
        }
        @if (tab() === 'logo') {
          <app-company-logo class="tab-content" [logo]="profile()!.hasLogo ? logoUrl : null" (changed)="logoChanged()" />
          <div class="tab-content"><app-paper-numbers /></div>
        }

        @if (tab() === 'groupements') { <app-groupements class="tab-content" [profile]="profile()" /> }
        </div></div>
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
    .cols { display: grid; grid-template-columns: 230px minmax(0, 1fr); gap: var(--hy-5); align-items: start; }
    .one { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    .back { display: none; }
    @media (max-width: 900px) {
      .cols { grid-template-columns: minmax(0, 1fr); }
      .first .one, .cols:not(.first) app-settings-nav { display: none; }
      .back { display: inline-flex; justify-self: start; }
      app-company-preview { order: 1; }
    }
    .tab-content { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); padding: var(--hy-5); }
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
  private readonly router = inject(Router);
  protected readonly groups = settingsFor(this.mayPay, this.owner);
  /** The setting in the address; empty on a phone = the list of settings. */
  protected readonly asked = toSignal(inject(ActivatedRoute).queryParamMap.pipe(map(p => p.get('onglet') ?? '')), { initialValue: '' });
  readonly tab = computed(() => this.groups.some(g => g.items.some(i => i.key === this.asked())) ? this.asked() : 'identite');
  protected readonly title = computed(() => this.groups.flatMap(g => g.items).find(i => i.key === this.tab())?.label ?? '');
  /** The paper is above what it shows, and nothing else (T220). */
  protected readonly onPaper = computed(() => ['identite', 'adresse', 'banque', 'logo'].includes(this.tab()));
  private open(onglet: string): void { void this.router.navigate(['/entreprise'], { queryParams: { onglet } }); }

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
    if (first?.includes('raison') || first?.includes('matricule')) this.open('identite');
    else if (first?.includes('adresse') || first?.includes('ville') || first?.includes('téléphone')) this.open('adresse');
    else if (first?.includes('RIB')) this.open('banque');
  }

  clearFieldError(field: string): void {
    if (this.fieldErrors()[field]) {
      const next = { ...this.fieldErrors() };
      delete next[field];
      this.fieldErrors.set(next);
    }
  }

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
    if (place) this.open(place[0]);
  }

  protected logoChanged(): void {
    this.logoUrl = '/api/company/logo?t=' + Date.now();
    this.load();
  }
}
