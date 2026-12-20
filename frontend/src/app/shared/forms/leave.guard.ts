import { CanDeactivateFn } from '@angular/router';

/** A page that holds typing not sent yet. */
export interface Unsaved { dirty(): boolean }

/** « Retour » or a menu link never loses what was typed without asking. */
export const leaveGuard: CanDeactivateFn<Unsaved> = page =>
  !page.dirty() || confirm('Quitter sans enregistrer ? Ce que vous avez écrit sera perdu.');
