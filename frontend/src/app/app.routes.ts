import { Route, Routes } from '@angular/router';
import { authGuard } from '@app/core/auth.guard';
import { backGuard } from '@app/shared/forms/typing';

/** False in the version people use: the build then drops what depends on it. */
declare const ngDevMode: unknown;
const DEV = typeof ngDevMode === 'undefined' || !!ngDevMode;

/** A page that draws PrimeNG pieces brings their colours with it: the sign-in, which has none, does not wait for them (T187). */
const drawn = <T>(page: Promise<T>): Promise<T> => Promise.all([page, import('./core/theme-parts').then(m => m.dress())]).then(([p]) => p);

/** T320: no silent return to the home page. They show nothing of the company, so they ask for no right. */
const closed = () => import('./features/shell/closed-page.component').then(m => m.ClosedPageComponent);
const CLOSED: Routes = [
  { path: 'sans-droit', data: { why: 'RIGHT' }, loadComponent: closed },
  { path: '**', data: { why: 'UNKNOWN' }, loadComponent: closed },
];

/** T317: on every page, « back » asks before it loses what is typed in a panel. */
const held = (r: Route): Route => r.redirectTo === undefined ? { ...r, canDeactivate: [backGuard, ...(r.canDeactivate ?? [])] } : r;

export const routes: Routes = [
  ...(DEV ? [{ path: 'modeles', loadComponent: () => drawn(import('./features/modeles/modeles.component')).then(m => m.ModelesComponent) }] : []),
  { path: 'login', loadComponent: () => import('./features/login/login.component').then(m => m.LoginComponent) },
  { path: 'support', loadComponent: () => import('./features/support/support-sign-in.component').then(m => m.SupportSignInComponent) },
  // U3 — account pages (outside the shell, no menu)
  { path: 'premiere-connexion', loadComponent: () => drawn(import('./features/account/first-login.component')).then(m => m.FirstLoginComponent) },
  { path: 'deux-etapes', loadComponent: () => drawn(import('./features/account/second-step-page.component')).then(m => m.SecondStepPageComponent) },
  { path: 'mot-de-passe-oublie', loadComponent: () => drawn(import('./features/account/forgot-password.component')).then(m => m.ForgotPasswordComponent) },
  { path: 'reinitialiser', loadComponent: () => drawn(import('./features/account/reset-password.component')).then(m => m.ResetPasswordComponent) },
  // T223: pages that became one. An old link still opens it; the right is asked there.
  { path: 'tresorerie', pathMatch: 'full', redirectTo: 'tresorerie/caisses' },
  { path: 'tresorerie/finance', pathMatch: 'full', redirectTo: 'tresorerie/caisses' },
  {
    path: '',
    canActivate: [authGuard],
    loadComponent: () => drawn(import('./features/shell/shell.component')).then(m => m.ShellComponent),
    loadChildren: () => import('./app.pages').then(m => [...m.PAGES.map(held), ...CLOSED])
  },
];
