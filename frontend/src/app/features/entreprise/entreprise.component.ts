import { Component, OnInit, ViewChild, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { TooltipModule } from 'primeng/tooltip';
import { HistoryComponent } from '@app/shared/history/history.component';
import { AskService } from '@app/shared/ui/ask.service';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CompanyService, CompanyProfile, Groupement } from '@app/core/services/company.service';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { ControlsComponent } from './controls.component';
import { FolderDefaultsComponent } from './folder-defaults.component';
import { GroupementPanelComponent } from './groupement-panel.component';
import { NoticeSettingsComponent } from './notice-settings.component';
import { PushSettingsComponent } from './push-settings.component';
import { PayCircuitComponent } from './pay-circuit.component';
import { SizeCircuitComponent } from './size-circuit.component';
import { SecondStepRuleComponent } from './second-step-rule.component';
import { SupportAccessComponent } from './support-access.component';
import { TakeoutComponent } from './takeout.component';
import { TaxRatesComponent } from './tax-rates.component';
import { normalizeMf, validateMf, formatMf,
  normalizeRib, validateRib, formatRib, ibanFromRib, formatIban
} from '@app/shared/tunisian-ids';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';

@Component({
    selector: 'app-entreprise',
    imports: [PageComponent, ButtonComponent, HistoryComponent, FormsModule, InputTextModule, SelectModule, TooltipModule,
        LoadErrorComponent, GroupementPanelComponent, NoticeSettingsComponent, PayCircuitComponent, PushSettingsComponent, SizeCircuitComponent, SecondStepRuleComponent, SupportAccessComponent, TakeoutComponent, TaxRatesComponent, ControlsComponent, FolderDefaultsComponent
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
        <!-- Live preview (reads the EDIT model, not the saved profile) -->
        <div class="preview-card">
          <div class="preview-left">
            @if (profile()!.hasLogo) {
              <img [src]="logoUrl" alt="Logo" class="preview-logo" />
            } @else {
              <div class="logo-placeholder">Votre logo</div>
            }
          </div>
          <div class="preview-center">
            <div class="preview-raison" [class.missing]="!edit.raisonSociale"
                 [attr.title]="!edit.raisonSociale ? 'Champ obligatoire sur les documents' : null">
              {{ edit.raisonSociale || '—' }}
            </div>
            @if (edit.formeJuridique || edit.capital) {
              <div class="preview-forme">
                {{ edit.formeJuridique || '' }}
                @if (edit.capital) {
                  <span class="capital-line">au capital de {{ formatCapital(edit.capital) }} TND</span>
                }
              </div>
            }
            <div class="preview-adresse" [class.missing]="!edit.adresse"
                 [attr.title]="!edit.adresse ? 'Champ obligatoire sur les documents' : null">
              {{ edit.adresse || '—' }}
            </div>
            <div class="preview-ville" [class.missing]="!edit.ville"
                 [attr.title]="!edit.ville ? 'Champ obligatoire sur les documents' : null">
              {{ edit.codePostal }} {{ edit.ville || '—' }}
            </div>
          </div>
          <div class="preview-right">
            @if (mfFormattedPreview()) {
              <div class="preview-mf">MF : {{ mfFormattedPreview() }}</div>
            } @else {
              <div class="preview-mf missing" [attr.title]="!edit.matriculeFiscal ? 'Champ obligatoire sur les documents' : null">
                MF : {{ edit.matriculeFiscal ? edit.matriculeFiscal : '—' }}
              </div>
            }
            @if (edit.rne) { <div class="preview-rne">RNE : {{ edit.rne }}</div> }
            <div class="preview-tel" [class.missing]="!edit.telephone"
                 [attr.title]="!edit.telephone ? 'Champ obligatoire sur les documents' : null">
              {{ edit.telephone || '—' }}
            </div>
            @if (edit.email) { <div class="preview-email">{{ edit.email }}</div> }
          </div>
          <div class="preview-rib" [class.missing]="!edit.rib"
               [attr.title]="!edit.rib ? 'Champ obligatoire sur les documents' : null">
            @if (ribFormattedPreview()) {
              RIB : {{ ribFormattedPreview() }} @if (edit.banque) { — {{ edit.banque }} }
            } @else {
              RIB : {{ edit.rib || '—' }}
            }
          </div>
        </div>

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

        @if (tab() === 'identite') {
          <div class="tab-content">
            <div class="fields">
              <div class="field">
                <label>Pays</label>
                <p-select [options]="paysOptions" [(ngModel)]="edit.pays" optionLabel="label" optionValue="value" styleClass="w100" />
              </div>
              <div class="field">
                <label>Raison sociale *</label>
                <input pInputText [(ngModel)]="edit.raisonSociale" (ngModelChange)="clearFieldError('raisonSociale')" />
                @if (fieldErrors()['raisonSociale']) { <small class="field-error">{{ fieldErrors()['raisonSociale'] }}</small> }
              </div>
              <div class="field">
                <label>Nom commercial</label>
                <input pInputText [(ngModel)]="edit.nomCommercial" />
              </div>
              <div class="field">
                <label>Forme juridique</label>
                <p-select [options]="formeOptions" [(ngModel)]="edit.formeJuridique" optionLabel="label" optionValue="value"
                          styleClass="w100" [showClear]="true" />
              </div>
              <div class="field">
                <label>Matricule fiscal</label>
                <input pInputText [(ngModel)]="edit.matriculeFiscal"
                       (ngModelChange)="onMfChange($event)"
                       (blur)="onMfBlur()" placeholder="1234567/A/B/M/000" />
                @if (mfError()) { <small class="field-error">{{ mfError() }}</small> }
                @else if (fieldErrors()['matriculeFiscal']) { <small class="field-error">{{ fieldErrors()['matriculeFiscal'] }}</small> }
                @if (edit.pays === 'TN') { <span class="hint">Format : 1234567/A/B/M/000</span> }
              </div>
              <div class="field">
                <label>RNE</label>
                <input pInputText [(ngModel)]="edit.rne" />
              </div>
              <div class="field">
                <label>Capital (TND)</label>
                <input pInputText type="text" inputmode="decimal" [(ngModel)]="edit.capital" />
              </div>
              <div class="field">
                <label>Assujetti à la TVA</label>
                <label class="toggle"><input type="checkbox" [(ngModel)]="edit.assujettiTva" /> Assujetti</label>
              </div>
            </div>
            <hydra-button label="Enregistrer" icon="approve" kind="main" [busy]="saving()" (press)="saveProfile()" />
          </div>
        }

        @if (tab() === 'adresse') {
          <div class="tab-content">
            <div class="fields">
              <div class="field">
                <label>Adresse *</label>
                <input pInputText [(ngModel)]="edit.adresse" (ngModelChange)="clearFieldError('adresse')" />
                @if (fieldErrors()['adresse']) { <small class="field-error">{{ fieldErrors()['adresse'] }}</small> }
              </div>
              <div class="field"><label>Code postal</label><input pInputText [(ngModel)]="edit.codePostal" /></div>
              <div class="field">
                <label>Ville *</label>
                <input pInputText [(ngModel)]="edit.ville" (ngModelChange)="clearFieldError('ville')" />
                @if (fieldErrors()['ville']) { <small class="field-error">{{ fieldErrors()['ville'] }}</small> }
              </div>
              <div class="field">
                <label>Gouvernorat</label>
                @if (edit.pays === 'TN') {
                  <p-select [options]="gouvernoratOptions" [(ngModel)]="edit.gouvernorat" styleClass="w100" [showClear]="true" />
                } @else {
                  <input pInputText [(ngModel)]="edit.gouvernorat" />
                }
              </div>
              <div class="field">
                <label>Téléphone *</label>
                <input pInputText type="tel" [(ngModel)]="edit.telephone" (ngModelChange)="clearFieldError('telephone')" />
                @if (fieldErrors()['telephone']) { <small class="field-error">{{ fieldErrors()['telephone'] }}</small> }
              </div>
              <div class="field">
                <label>E-mail</label>
                <input pInputText type="email" [(ngModel)]="edit.email" (ngModelChange)="clearFieldError('email')" />
                @if (fieldErrors()['email']) { <small class="field-error">{{ fieldErrors()['email'] }}</small> }
              </div>
              <div class="field"><label>Site web</label><input pInputText [(ngModel)]="edit.siteWeb" /></div>
            </div>
            <hydra-button label="Enregistrer" icon="approve" kind="main" [busy]="saving()" (press)="saveProfile()" />
          </div>
        }

        <!-- Banque tab -->
        @if (tab() === 'banque') {
          <div class="tab-content">
            <div class="fields">
              <div class="field"><label>Banque</label><input pInputText [(ngModel)]="edit.banque" /></div>
              <div class="field">
                <label>RIB *</label>
                <input pInputText [(ngModel)]="edit.rib" (ngModelChange)="onRibChange($event)" (blur)="onRibBlur()" />
                @if (ribFormatted()) { <span class="rib-formated">{{ ribFormatted() }}</span> }
                @if (ribError()) { <small class="field-error">{{ ribError() }}</small> }
                @else if (ribValid() === true) {
                  <span class="rib-ok"><i class="pi pi-check-circle"></i> Clé RIB correcte</span>
                  @if (ibanDisplay()) {
                    <span class="iban">IBAN : {{ ibanDisplay() }}</span>
                    <hydra-button label="Copier l'IBAN" icon="copy" kind="quiet" (press)="copyIban()" />
                  }
                }
              </div>
            </div>
            <hydra-button label="Enregistrer" icon="approve" kind="main" [busy]="saving()" (press)="saveProfile()" />
          </div>
        }

        <!-- Logo tab -->
        @if (tab() === 'logo') {
          <div class="tab-content">
            <div class="logo-tab">
              <div class="logo-sizes">
                @if (profile()!.hasLogo) {
                  <div class="logo-size"><img [src]="logoUrl" alt="Logo 64px" style="max-height:64px" /></div>
                  <div class="logo-size"><img [src]="logoUrl" alt="Logo 32px" style="max-height:32px" /></div>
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
          </div>
        }

        <!-- Groupements tab -->
        @if (tab() === 'groupements') {
          <div class="tab-content">
            <div class="grp-header">
              <h3>Groupements</h3>
              <hydra-button label="Nouveau groupement" icon="add" kind="main" (press)="panel.openNew()" />
            </div>
            <label class="toggle"><input type="checkbox" [(ngModel)]="showArchived" (ngModelChange)="loadGroupements()" /> Afficher les archivés</label>

            @if (groupements().length === 0) {
              <p class="empty">Aucun groupement.</p>
            } @else {
              <div class="grp-cards">
                @for (g of groupements(); track g.id) {
                  <div class="grp-card" [class.archived]="g.archived">
                    <div class="grp-card-head">
                      <span class="grp-name">{{ g.nom }}</span>
                      <span class="grp-type-badge" [class.conjoint]="g.type === 'CONJOINT'">{{ g.type === 'CONJOINT' ? 'Conjoint' : 'Solidaire' }}</span>
                    </div>
                    @if (g.referenceMarche) { <div class="grp-ref">Réf : {{ g.referenceMarche }}</div> }
                    <div class="grp-bar">
                      @for (m of g.membres; track m.id ?? m.raisonSociale) {
                        <div class="bar-segment" [style.width.%]="m.partPct" [style.background]="memberColor($index, g.membres.length)">
                          <span class="bar-label">{{ m.partPct }}%</span>
                        </div>
                      }
                    </div>
                    <div class="bar-legend">
                      @for (m of g.membres; track m.id ?? m.raisonSociale) {
                        <div class="legend-item">
                          <span class="legend-dot" [style.background]="memberColor($index, g.membres.length)"></span>
                          <span class="legend-name">{{ m.raisonSociale }}{{ m.isSelf ? ' (nous)' : '' }} — {{ m.partPct }}%</span>
                          @if (m.role === 'MANDATAIRE') { <span class="mandataire-badge">Mandataire</span> }
                        </div>
                      }
                    </div>
                    <div class="grp-actions">
                      @if (!g.archived) {
                        <hydra-button label="Modifier" icon="sign" kind="quiet" (press)="editGroupement(g)" />
                        <hydra-button label="Archiver" icon="folder" kind="quiet" (press)="confirmArchive(g)" />
                      }
                    </div>
                  </div>
                }
              </div>
            }
          </div>
        }
      }
      @if (profile()) { <hydra-history kind="COMPANY" [mark]="profile()" /> }
    </hydra-page>

    <app-groupement-panel #panel [profile]="profile()" (saved)="loadGroupements()" />
  `,
    styles: [`
    .page { display: flex; flex-direction: column; gap: var(--hy-4); }
    .title-icon { color: var(--hy-brand-strong); }
    .sub { margin: 6px 0 0; color: var(--hy-ink-2); font-size: var(--hy-text); }
    .completeness-chip { padding: var(--hy-2) var(--hy-4); border-radius: 999px; font-size: var(--hy-text-s); font-weight: 600; display: flex; align-items: center; gap: 6px; background: var(--hy-wait-soft); color: var(--hy-wait); border: none; cursor: pointer; }
    .completeness-chip.complete { background: var(--hy-ok-soft); color: var(--hy-ok); }
    .state { padding: 60px; text-align: center; color: var(--hy-ink-2); }

    .banner { padding: 10px var(--hy-3); border-radius: var(--hy-r-s); display: flex; align-items: center; gap: var(--hy-2); font-size: var(--hy-text-s); }
    .banner-warn { background: var(--hy-wait-soft); color: var(--hy-wait); }

    .preview-card { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); padding: 20px;
      display: grid; grid-template-columns: auto 1fr auto; gap: var(--hy-4); max-width: 820px; }
    .preview-left { display: flex; align-items: flex-start; }
    .preview-logo { max-height: 64px; border-radius: 4px; }
    .logo-placeholder { width: 120px; height: 64px; border: 2px dashed var(--hy-line); border-radius: var(--hy-r-s);
      display: flex; align-items: center; justify-content: center; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .preview-center { display: flex; flex-direction: column; gap: var(--hy-1); }
    .preview-raison { font-size: var(--hy-text-l); font-weight: 700; color: var(--hy-ink); }
    .preview-forme { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .preview-forme .capital-line { font-style: normal; }
    .preview-adresse, .preview-ville { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .preview-right { text-align: right; font-size: var(--hy-text-s); color: var(--hy-ink-2); display: flex; flex-direction: column; gap: 2px; }
    .preview-rib { grid-column: 1 / -1; font-size: var(--hy-text-s); color: var(--hy-ink-2); border-top: 1px solid var(--hy-line); padding-top: 8px; }
    .missing { color: var(--hy-wait); }

    .tabs { display: flex; gap: 2px; border-bottom: 1px solid var(--hy-line); overflow-x: auto; }
    .tab { padding: 10px var(--hy-4); border: none; background: none; cursor: pointer; font-size: var(--hy-text); font-weight: 600;
      color: var(--hy-ink-2); white-space: nowrap; border-bottom: 2px solid transparent; }
    .tab.active { color: var(--hy-brand-strong); border-bottom-color: var(--hy-brand-strong); }

    .tab-content { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: 0 0 12px 12px; padding: 20px; }
    .fields { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4); margin-bottom: var(--hy-4); }
    @media (max-width: 640px) {
      .fields { grid-template-columns: 1fr; }
      .preview-card { grid-template-columns: minmax(0, 1fr); }
      .preview-right { text-align: left; }
      .preview-right, .preview-rib { overflow-wrap: anywhere; }
    }
    .field { display: flex; flex-direction: column; gap: var(--hy-1); }
    .field label { font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-ink-2); }
    .field input { font-size: var(--hy-text); }
    :host ::ng-deep .w100 { width: 100%; }
    .hint { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .toggle { display: flex; align-items: center; gap: var(--hy-2); font-size: var(--hy-text); }
    .field-error { color: var(--hy-bad); font-size: var(--hy-text-s); margin-top: 2px; display: block; }

    .rib-formated { display: block; font-family: monospace; font-size: var(--hy-text-s); color: var(--hy-ink-2); margin-top: var(--hy-1); }
    .rib-ok { display: inline-flex; align-items: center; gap: var(--hy-1); color: var(--hy-ok); font-size: var(--hy-text-s); margin-top: var(--hy-1); }
    .iban { display: block; color: var(--hy-brand); font-size: var(--hy-text-s); margin-top: var(--hy-1); }

    .logo-tab { display: flex; flex-direction: column; gap: var(--hy-4); }
    .logo-sizes { display: flex; gap: var(--hy-4); align-items: center; }
    .logo-size { background: var(--hy-ground); padding: var(--hy-2); border-radius: var(--hy-r-s); border: 1px solid var(--hy-line); }
    .upload-zone { padding: var(--hy-4); border: 2px dashed var(--hy-line); border-radius: var(--hy-r-s); text-align: center; }
    .upload-zone p { color: var(--hy-ink-2); font-size: var(--hy-text-s); margin: 0 0 var(--hy-2); }

    .grp-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: var(--hy-2); }
    .grp-header h3 { margin: 0; font-size: var(--hy-text); }
    .grp-cards { display: flex; flex-direction: column; gap: var(--hy-3); }
    .grp-card { background: var(--hy-ground); border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: 14px; }
    .grp-card.archived { opacity: 0.6; }
    .grp-card-head { display: flex; justify-content: space-between; align-items: center; }
    .grp-name { font-weight: 700; font-size: var(--hy-text); }
    .grp-type-badge { padding: 2px 10px; border-radius: 999px; font-size: var(--hy-text-s); font-weight: 600; background: var(--hy-brand-soft); color: var(--hy-brand); }
    .grp-type-badge.conjoint { background: var(--hy-ok-soft); color: var(--hy-ok); }
    .grp-ref { font-size: var(--hy-text-s); color: var(--hy-ink-2); margin: var(--hy-1) 0; }
    .grp-bar { display: flex; height: 20px; border-radius: 4px; overflow: hidden; margin: var(--hy-2) 0 var(--hy-1); }
    .bar-segment { display: flex; align-items: center; justify-content: center; font-size: var(--hy-text-s); color: var(--hy-on-brand); font-weight: 700; min-width: 30px; }
    .bar-legend { display: flex; flex-direction: column; gap: var(--hy-1); }
    .legend-item { display: flex; align-items: center; gap: 6px; font-size: var(--hy-text-s); }
    .legend-dot { width: 10px; height: 10px; border-radius: 2px; }
    .legend-name { color: var(--hy-ink-2); }
    .mandataire-badge { background: var(--hy-wait-soft); color: var(--hy-wait); font-size: var(--hy-text-s); padding: 1px var(--hy-2); border-radius: 999px; }
    .grp-actions { display: flex; gap: var(--hy-1); margin-top: var(--hy-2); }
    .empty { color: var(--hy-ink-2); }
  `]
})
export class EntrepriseComponent implements OnInit {
  private company = inject(CompanyService);
  private msgs = inject(MessageService);
  private asker = inject(AskService);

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

  // MF live validation
  mfError = signal<string | null>(null);

  // RIB live validation
  ribValid = signal<boolean | null>(null);
  ribError = signal<string | null>(null);
  ribFormatted = signal<string | null>(null);
  ibanDisplay = signal<string | null>(null);

  // Groupements
  groupements = signal<Groupement[]>([]);
  showArchived = false;

  paysOptions = [
    { label: 'Tunisie', value: 'TN' },
    { label: 'Algérie', value: 'DZ' },
    { label: 'Maroc', value: 'MA' },
    { label: 'Libye', value: 'LY' },
    { label: 'Sénégal', value: 'SN' },
    { label: "Côte d'Ivoire", value: 'CI' },
    { label: 'Mauritanie', value: 'MR' },
    { label: 'Autre', value: 'XX' },
  ];

  formeOptions = [
    { label: 'SARL', value: 'SARL' },
    { label: 'SUARL', value: 'SUARL' },
    { label: 'SA', value: 'SA' },
    { label: 'SNC', value: 'SNC' },
    { label: 'SCS', value: 'SCS' },
    { label: 'Entreprise individuelle', value: 'EI' },
    { label: 'Autre', value: 'AUTRE' },
  ];

  gouvernoratOptions = [
    'Ariana', 'Béja', 'Ben Arous', 'Bizerte', 'Gabès', 'Gafsa', 'Jendouba',
    'Kairouan', 'Kasserine', 'Kébili', 'Le Kef', 'Mahdia', 'La Manouba',
    'Médenine', 'Monastir', 'Nabeul', 'Sfax', 'Sidi Bouzid', 'Siliana',
    'Sousse', 'Tataouine', 'Tozeur', 'Tunis', 'Zaghouan',
  ].map(g => ({ label: g, value: g }));

  missingCount = computed(() => this.profile()?.manquants?.length ?? 0);

  // Child panel reference (template #panel)
  @ViewChild('panel') panel!: GroupementPanelComponent;

  ngOnInit(): void {
    this.load();
    this.loadGroupements();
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
        // Run RIB check once after load so an existing RIB shows its status
        this.onRibChange(this.edit.rib);
        this.loading.set(false);
      },
      error: () => { this.loadError.set(true); this.loading.set(false); },
    });
  }

  loadGroupements(): void {
    this.company.listGroupements(this.showArchived).subscribe({
      next: (g) => this.groupements.set(g ?? []),
      error: () => this.groupements.set([]),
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

  // ── MF ────────────────────────────────────────────────────────────────

  onMfChange(value: string): void {
    if (this.edit.pays !== 'TN') { this.mfError.set(null); return; }
    if (!value || !value.trim()) { this.mfError.set(null); return; }
    this.mfError.set(validateMf(value));
  }

  onMfBlur(): void {
    if (this.edit.pays !== 'TN') return;
    const err = validateMf(this.edit.matriculeFiscal);
    if (err) return;
    // Reformat with slashes when valid
    const normalized = normalizeMf(this.edit.matriculeFiscal);
    if (normalized) {
      const formatted = formatMf(normalized);
      if (formatted) this.edit.matriculeFiscal = formatted;
    }
  }

  // ── RIB ───────────────────────────────────────────────────────────────

  onRibChange(value: string): void {
    const v = normalizeRib(value);
    if (v.length === 20) {
      const err = validateRib(v);
      if (err) {
        this.ribValid.set(false);
        this.ribError.set(err);
        this.ribFormatted.set(null);
        this.ibanDisplay.set(null);
      } else {
        this.ribValid.set(true);
        this.ribError.set(null);
        this.ribFormatted.set(formatRib(v));
        const iban = ibanFromRib(v);
        this.ibanDisplay.set(formatIban(iban));
      }
    } else if (v.length > 0) {
      this.ribValid.set(false);
      this.ribError.set(null); // don't show "incorrect" while typing; only when 20 digits
      this.ribFormatted.set(null);
      this.ibanDisplay.set(null);
    } else {
      this.ribValid.set(null);
      this.ribError.set(null);
      this.ribFormatted.set(null);
      this.ibanDisplay.set(null);
    }
  }

  onRibBlur(): void {
    // Re-check on blur; show the error if invalid
    const v = normalizeRib(this.edit.rib);
    if (v.length === 20) {
      const err = validateRib(v);
      if (err) {
        this.ribValid.set(false);
        this.ribError.set(err);
      }
    }
  }

  // ── Live preview computed values ──────────────────────────────────────

  mfFormattedPreview = computed(() => {
    // Compute from edit.matriculeFiscal (live), not the saved profile
    const raw = this.edit?.matriculeFiscal;
    if (!raw) return null;
    if (this.edit?.pays !== 'TN') return null;
    const err = validateMf(raw);
    if (err) return null;
    return formatMf(normalizeMf(raw));
  });

  ribFormattedPreview = computed(() => {
    const raw = this.edit?.rib;
    if (!raw) return null;
    const v = normalizeRib(raw);
    if (v.length !== 20) return null;
    return formatRib(v);
  });

  formatCapital(cap: string): string {
    // Format with fr-TN: 3 decimals, comma as decimal separator, space as thousands
    try {
      const n = Number(String(cap).replace(',', '.'));
      if (isNaN(n)) return String(cap);
      return new Intl.NumberFormat('fr-TN', {
        minimumFractionDigits: 3,
        maximumFractionDigits: 3
      }).format(n);
    } catch {
      return String(cap);
    }
  }

  copyIban(): void {
    const v = normalizeRib(this.edit.rib);
    if (v.length !== 20) return;
    if (validateRib(v)) return;
    const iban = ibanFromRib(v); // "TN59..."
    navigator.clipboard.writeText(iban).then(() => {
      this.msgs.add({ severity: 'success', summary: 'IBAN copié' });
    }).catch(() => {
      this.msgs.add({ severity: 'error', summary: 'Erreur', detail: 'Copie impossible.' });
    });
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

  // ── Logo ──────────────────────────────────────────────────────────────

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
        this.load();
        this.logoUrl = '/api/company/logo?t=' + Date.now();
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
        this.load();
      },
      error: () => this.msgs.add({ severity: 'error', summary: 'Erreur', detail: 'Suppression impossible.' }),
    });
  }

  // ── Groupements ───────────────────────────────────────────────────────

  editGroupement(g: Groupement): void {
    this.panel.openEdit(g);
  }

  async confirmArchive(g: Groupement): Promise<void> {
    if (!await this.asker.ask({ title: 'Archiver le groupement', text: `Voulez-vous vraiment archiver « ${g.nom} » ?`, yes: 'Oui, archiver', danger: true })) return;
    this.company.archiveGroupement(g.id).subscribe({
      next: () => {
        this.msgs.add({ severity: 'warn', summary: 'Groupement archivé' });
        this.loadGroupements();
      },
      error: () => this.msgs.add({ severity: 'error', summary: 'Erreur', detail: 'Action impossible.' }),
    });
  }

  // ── Groupement card share bar colors ──────────────────────────────────
  // Color is never the only signal: each segment also has a percentage label
  // inside, and the legend below shows "Name — N%" + a Mandataire badge.
  private static readonly CARD_COLORS = ['var(--hy-brand)', 'var(--hy-info)', 'var(--hy-ok)', 'var(--hy-wait)', 'var(--hy-ink-2)', 'var(--hy-bad)'];
  memberColor(index: number, _total: number): string {
    return EntrepriseComponent.CARD_COLORS[index % EntrepriseComponent.CARD_COLORS.length];
  }
}
