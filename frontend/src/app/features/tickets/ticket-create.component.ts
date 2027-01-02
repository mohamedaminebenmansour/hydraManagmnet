import { ChangeDetectionStrategy, Component, ElementRef, Injector, OnInit, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { HttpEventType } from '@angular/common/http';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ProjectService } from '@app/core/services/project.service';
import { UserService } from '@app/core/services/user.service';
import { TicketService } from '@app/core/services/ticket.service';
import { PartyService } from '@app/core/services/party.service';
import { SelectOption } from '@app/core/models/select-option';
import { Project } from '@app/core/models/project.model';
import { Ouvrage } from '@app/core/models/ouvrage.model';
import { Party } from '@app/core/models/cash.model';
import { TicketCatalogType } from '@app/core/models/ticket.model';
import { serverMessage } from '@app/core/services/bank.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';

const LAST_SITE = 'hydra.signalement.chantier';

/** « Nouveau signalement ». `?type=PROBLEME` (home page) goes straight to the form; the type can still be changed. `?projectId=` chooses the chantier. */
@Component({
  selector: 'app-ticket-create',
  imports: [ArabicComponent, ButtonComponent, ChoiceComponent, DateInputComponent, ErrorComponent, FieldComponent, IconComponent, PageComponent, PhotosComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './ticket-create.component.html',
  styleUrl: './ticket-create.component.scss',
})
export class TicketCreateComponent implements OnInit {
  private ticketService = inject(TicketService);
  private projectService = inject(ProjectService);
  private userService = inject(UserService);
  private partyService = inject(PartyService);
  private auth = inject(AuthService);
  private router = inject(Router);
  private route = inject(ActivatedRoute);
  private msgs = inject(MessageService);
  private injector = inject(Injector);
  private alert = viewChild<ElementRef<HTMLElement>>('alert');
  /** Same id until the server answers: a second press after a cut never makes two signalements (T127). */
  private readonly id = crypto.randomUUID();

  readonly origins: ChoiceOption[] = [{ value: 'CLIENT', label: 'Visite du client', icon: 'person' }, { value: 'INTERNE', label: 'Contrôle interne', icon: 'search' }];
  failed = signal(false);

  catalog = signal<TicketCatalogType[]>([]);
  /** Material is asked in « J'ai besoin de… », for who opens that page (same rights as its route). */
  readonly canAsk = [PERM.FIELD_CREATE, PERM.FIELD_CHECK, PERM.STOCK_MOVE, PERM.PURCHASE_WRITE, PERM.SITE_DAY_READ].some(p => this.auth.can(p));
  readonly offered = computed(() => this.catalog().filter(t => t.offered !== false));
  selectedType = signal<string | null>(null);
  title = signal('');
  category = signal<string | null>(null);
  origin = signal('INTERNE');
  photos = signal<File[]>([]);
  projects = signal<Project[]>([]);
  ouvrages = signal<Ouvrage[]>([]);
  users = signal<SelectOption[]>([]);
  parties = signal<Party[]>([]);
  selectedProject = signal<string | null>(null);
  selectedOuvrage = signal<string | null>(null);
  locationText = signal('');
  assignee = signal<string | null>(null);
  responsibleParty = signal<string | null>(null);
  dueAt = signal('');
  description = signal('');
  isPrivate = signal(false);
  showDetails = signal(false);
  sending = signal(false);
  progress = signal(0);
  error = signal<string | null>(null);
  attemptedSave = signal(false);

  readonly maxPhotos = 10;
  canWrite = computed(() => this.auth.can(PERM.TICKET_WRITE));

  projectOpts = computed(() =>
    this.projects().filter(p => p.status === 'ACTIF')
      .map(p => ({ label: p.code ? `${p.code} — ${p.name}` : p.name, value: p.id })));
  ouvrageOpts = computed(() =>
    this.ouvrages().map(o => ({ label: o.name, value: o.id })));
  partyOpts = computed(() =>
    this.parties().map(p => ({ label: p.name, value: p.id })));

  /** The selected catalog type (for categories, defaultDays, etc.). */
  selectedCatalogType = computed(() =>
    this.catalog().find(t => t.code === this.selectedType()) ?? null);

  /** Category chips for the selected type. */
  categoryChips = computed(() => this.selectedCatalogType()?.categories ?? []);

  /** T437: a problem is named by the answer pressed (« Rocher »); « Autre » says nothing, so it asks for words. */
  protected readonly said = computed(() => this.selectedType() !== 'PROBLEME' || this.category() === 'AUTRE' ? '' : this.categoryChips().find(c => c.code === this.category())?.label ?? '');
  protected readonly name = computed(() => this.title().trim() || this.said());

  /** Default delay text: « dans 2 jours ». */
  dueInLabel = computed(() => {
    const d = this.selectedCatalogType()?.defaultDays;
    return d ? `dans ${d} jour${d > 1 ? 's' : ''}` : '';
  });

  /** Title placeholder by type. */
  titlePlaceholder = computed(() => {
    switch (this.selectedType()) {
      case 'PROBLEME': return 'Ex. : Tractopelle en panne au PK 2+300';
      case 'RESERVE': return 'Ex. : Réserves sur le béton de la dalle RDC';
      case 'TACHE': return 'Ex. : Préparer le dossier de consultation PEHD';
      default: return 'Titre du signalement';
    }
  });

  /** True when the selected type is TACHE (office task). */
  isTache = computed(() => this.selectedType() === 'TACHE');

  /** Whether to show the chantier / ouvrage / lieu / responsable / origine / photos fields. */
  showChantierFields = computed(() => !this.isTache());
  showPhotos = computed(() => !this.isTache());

  /** Help lines for the type tiles. */
  readonly typeHelp: Record<string, string> = {
    PROBLEME: 'Quelque chose bloque ou ralentit le chantier',
    RESERVE: 'Un défaut à corriger avant réception',
    TACHE: 'Un travail de bureau à faire : document, démarche, achat…'
  };

  ngOnInit(): void {
    this.readCatalog();
    this.projectService.list().subscribe({ next: list => {
      this.projects.set(list ?? []);
      // The chantier asked, else the only one, else the last one used on this phone. Never the first of a list: a problem would go to the wrong chantier.
      const mine = this.projectOpts(), known = (id: string | null) => mine.some(p => p.value === id) ? id : null;
      let last: string | null = null;
      try { last = localStorage.getItem(LAST_SITE); } catch { /* only a comfort */ }
      const pid = known(this.route.snapshot.queryParamMap.get('projectId')) ?? (mine.length === 1 ? mine[0].value : known(last));
      this.selectedProject.set(pid);
      if (pid) { this.loadOuvrages(pid); }
    }, error: () => {} });
    this.userService.options().subscribe({
      next: u => this.users.set((u ?? []).map(x => ({ label: x.fullName, value: x.id }))), error: () => {} });
    // The list of third parties asks for one of these rights; without them the field is not shown.
    if ([PERM.CASH_READ, PERM.PURCHASE_WRITE, PERM.INVOICE_WRITE].some(p => this.auth.can(p))) {
      this.partyService.loadParties().subscribe({ next: p => this.parties.set(p ?? []), error: () => {} });
    }
  }

  readCatalog(): void {
    this.failed.set(false);
    this.ticketService.catalog().subscribe({
      next: c => {
        this.catalog.set(c ?? []);
        const asked = this.route.snapshot.queryParamMap.get('type');
        if (!this.selectedType() && asked && this.selectable(asked)) this.onSelectType(asked);
      },
      error: () => this.failed.set(true),
    });
  }

  private selectable(code: string): boolean { return this.offered().some(t => t.code === code); }

  loadOuvrages(projectId: string): void {
    this.projectService.listOuvrages(projectId).subscribe({
      next: o => this.ouvrages.set(o ?? []), error: () => this.ouvrages.set([])
    });
  }

  onSelectType(code: string): void {
    this.selectedType.set(code);
    this.category.set(null);
    this.origin.set('INTERNE');
    this.isPrivate.set(false);
    this.attemptedSave.set(false);
    // pre-fill due date: today + defaultDays
    const ct = this.catalog().find(t => t.code === code);
    if (ct?.defaultDays) {
      const d = new Date(); d.setDate(d.getDate() + ct.defaultDays);
      this.dueAt.set(this.toYmd(d));
    } else {
      this.dueAt.set('');
    }
  }

  onCategoryClick(code: string): void {
    this.category.set(this.category() === code ? null : code);
  }

  onProjectChange(v: string | null): void {
    this.selectedProject.set(v);
    this.selectedOuvrage.set(null);
    if (v) { this.loadOuvrages(v); } else { this.ouvrages.set([]); }
  }

  private toYmd(d: Date): string {
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
  }

  private validate(): string | null {
    if (!this.selectedType()) { return 'Choisissez un type de signalement.'; }
    const t = this.name();
    if (t.length < 5 || t.length > 120) { return 'Dites en quelques mots de quoi il s\'agit (5 lettres au moins).'; }
    if (!this.category()) {
      return 'Choisissez une catégorie parmi les réponses.';
    }
    // TACHE: assignee required, project optional; other types: project required
    if (this.isTache()) {
      if (!this.assignee()) { return 'Une tâche doit être assignée à une personne.'; }
    } else {
      if (!this.selectedProject()) { return 'Choisissez un chantier.'; }
    }
    if (this.photos().length > this.maxPhotos) { return `Maximum ${this.maxPhotos} photos.`; }
    return null;
  }

  save(): void {
    this.attemptedSave.set(true);
    const err = this.validate();
    if (this.sending()) return;
    if (err) { this.say(err); return; }
    this.error.set(null);
    this.sending.set(true);
    this.progress.set(0);

    const ticket: Record<string, any> = {
      id: this.id,
      title: this.name(),
      description: this.description().trim() || null,
      projectId: this.isTache() ? (this.selectedProject() || null) : this.selectedProject(),
      assignedToId: this.assignee() || null,
      priority: 'MEDIUM',
      dueAt: this.dueAt() || null,
      type: this.selectedType(),
      category: this.category(),
      origin: this.selectedType() === 'RESERVE' ? this.origin() : null,
      locationText: this.isTache() ? null : (this.locationText().trim() || null),
      ouvrageId: this.isTache() ? null : (this.selectedOuvrage() || null),
      responsiblePartyId: this.isTache() ? null : (this.responsibleParty() || null),
      isPrivate: this.isTache() ? this.isPrivate() : false,
    };
    const files = this.isTache() ? [] : this.photos();

    this.ticketService.createWithPhotos(ticket, files).subscribe({
      next: (event) => {
        if (event.type === HttpEventType.UploadProgress && event.total) {
          this.progress.set(Math.round(event.loaded / event.total * 100));
        } else if (event.type === HttpEventType.Response) {
          this.sending.set(false);
          const id = event.body?.id;
          try { if (this.selectedProject()) localStorage.setItem(LAST_SITE, this.selectedProject()!); } catch { /* only a comfort */ }
          this.msgs.add({ severity: 'success', summary: 'Signalement envoyé' });
          this.sent = true;
          this.router.navigate(['/tickets', id]);
        }
      },
      error: (err) => {
        this.sending.set(false);
        this.say('Pas enregistré. ' + serverMessage(err, 'Appuyez de nouveau : ce que vous avez écrit est gardé.'));
      }
    });
  }

  /** On a phone the sentence is under the fold: it is brought into view. */
  private say(text: string): void {
    this.error.set(text);
    afterNextRender(() => this.alert()?.nativeElement.scrollIntoView({ block: 'nearest' }), { injector: this.injector });
  }

  private sent = false;
  /** T317: the title, the words or a photo would be lost. */
  dirty(): boolean { return !this.sent && (!!this.title().trim() || !!this.description().trim() || this.photos().length > 0); }

  cancel(): void { this.router.navigate(['/tickets']); }
}
