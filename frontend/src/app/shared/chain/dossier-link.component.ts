import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';

export type DossierKind = 'PAYMENT' | 'INVOICE' | 'ORDER' | 'DELIVERY' | 'CONTRACT' | 'ATTACHMENT' | 'BILL' | 'ENTRY' | 'NEED' | 'MESSAGE' | 'LETTER';

/** The address of a kind in « /dossier/… », in French like every page. */
const SLUGS: Record<DossierKind, string> = { PAYMENT: 'paiement', INVOICE: 'facture', ORDER: 'commande', DELIVERY: 'livraison', CONTRACT: 'contrat', ATTACHMENT: 'attachement', BILL: 'decompte', ENTRY: 'papier', NEED: 'demande', MESSAGE: 'message', LETTER: 'courrier' };
export function dossierLink(kind: DossierKind, id: string): string { return `/dossier/${SLUGS[kind]}/${id}`; }
export function dossierKind(slug: string): DossierKind | null { return (Object.keys(SLUGS) as DossierKind[]).find(k => SLUGS[k] === slug) ?? null; }

/** T159 (DO1): the button « Le dossier », the same on every page that has one. The server decides what the person may see in it. */
@Component({
  selector: 'app-dossier-link',
  imports: [ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<hydra-button icon="folder" label="Le dossier" [link]="to()" />`,
})
export class DossierLinkComponent {
  readonly kind = input.required<DossierKind>();
  readonly id = input.required<string>();
  protected readonly to = computed(() => dossierLink(this.kind(), this.id()));
}
