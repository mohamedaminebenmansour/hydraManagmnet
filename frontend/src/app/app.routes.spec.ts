import { Route } from '@angular/router';
import { MODULES } from './app.modules';
import { routes } from './app.routes';
import { ownerGuard, PermGuard } from './core/perm.guard';

/** T16 (AC-01, AC-02): a page without a right fails here, and the menu asks for the same right as the page. */
describe('Pages and rights', () => {
  /** Open to every signed-in person, by name on purpose. Their content is limited by the server. */
  const FOR_ALL = ['', 'mon-compte', 'mes-actions', 'mes-taches', 'processes/:id', 'processus/etapes/:stepInstanceId/validation'];
  const pages: Route[] = routes.find(r => r.path === '' && r.children)?.children ?? [];
  const perms = (r: Route) => (r.canActivate ?? []).map(g => (g as PermGuard).perm).filter(Boolean);

  it('every page asks for a right', () => {
    expect(pages.length).toBeGreaterThan(40);
    const open = pages.filter(r => !perms(r).length && !(r.canActivate ?? []).includes(ownerGuard)).map(r => r.path ?? '');
    expect(open.filter(p => !FOR_ALL.includes(p))).toEqual([]);
  });

  it('the menu and the page ask for the same right', () => {
    const different = MODULES.flatMap(m => m.menu).filter(e => e.perm && !e.ownerOnly).filter(e => {
      const page = pages.find(r => '/' + r.path === e.path);
      return !page || !perms(page).includes(e.perm);
    });
    expect(different.map(e => e.path)).toEqual([]);
  });

  it('a page that creates something asks for the writing right', () => {
    const readOnly = pages.filter(r => /\/(new|edit)$/.test(r.path ?? '') && perms(r).some(p => /_(READ|VIEW)$/.test(p)));
    expect(readOnly.map(r => r.path)).toEqual(['tickets/new']);   // the form itself offers only what the person may send
  });
});
