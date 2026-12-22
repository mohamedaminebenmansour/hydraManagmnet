import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from './auth.service';

/** Back to the home page, and it is said: a page that only disappears looks like a broken link. */
const noAccess = () => {
  inject(MessageService, { optional: true })?.add({ severity: 'warn', summary: 'Page non accessible', detail: "Votre compte n'a pas ce droit. Le gérant peut l'ajouter dans Réglages, Utilisateurs.", life: 7000 });
  return inject(Router).createUrlTree(['/']);
};

/** A guard that says which right it asks for (AC-01: the menu and the page must ask for the same one). */
export type PermGuard = CanActivateFn & { perm: string };

export const permGuard = (perm: string): PermGuard => Object.assign(() => {
  const auth = inject(AuthService);
  return auth.can(perm) ? true : noAccess();
}, { perm });

/** Owner-only access (process builder, sensitive admin areas). */
export const ownerGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.me()?.isOwner ? true : noAccess();
};
