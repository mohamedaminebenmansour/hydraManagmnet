import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from './auth.service';

/** T320: a page that says so and whom to ask, never the home page in silence: a page that only disappears looks like a broken link. */
const noAccess = () => {
  inject(MessageService, { optional: true })?.add({ severity: 'warn', summary: 'Page non accessible', detail: "Votre compte n'a pas ce droit. Le gérant peut l'ajouter dans Réglages, Utilisateurs.", life: 7000 });
  return inject(Router).createUrlTree(['/sans-droit']);
};

/** A guard that says which right it asks for (AC-01: the menu and the page must ask for the same one). */
export type PermGuard = CanActivateFn & { perm: string; or: string[] };

/** `or`: other rights that also open the page, for less (T148: a paper; T164: who serves a request of the chantier). The menu follows the first one. */
export const permGuard = (perm: string, ...or: string[]): PermGuard => Object.assign(() => {
  const auth = inject(AuthService);
  return [perm, ...or].some(p => auth.can(p)) ? true : noAccess();
}, { perm, or });

/** T411: for a page that a right of another part also opens. Put aside by the company = closed for everybody. */
export const partGuard = (part: string): CanActivateFn => () => inject(AuthService).me()?.offModules?.includes(part) ? noAccess() : true;

/** Owner-only access (process builder, sensitive admin areas). */
export const ownerGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.me()?.isOwner ? true : noAccess();
};
