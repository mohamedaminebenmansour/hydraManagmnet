import { Component, provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { MODULE_MANIFESTS } from '@app/core/modules/menu';
import { MODULES } from '../../app.modules';
import { ShellComponent } from './shell.component';

@Component({ template: '' })
class PageStub {}

/** T68: « Ma caisse » is offered only to who holds a box; everybody else keeps the same tabs. */
describe('ShellComponent, « Ma caisse »', () => {
  async function tabs(holdsCashBox: boolean | undefined): Promise<string[]> {
    const perms = ['PROJECT_READ', 'TICKET_READ', 'STOCK_VIEW', 'STOCK_MOVE', 'FIELD_CREATE'];
    TestBed.configureTestingModule({
      providers: [
        provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), MessageService,
        provideRouter([{ path: '', component: ShellComponent, children: [{ path: '**', component: PageStub }] }]),
        { provide: AuthService, useValue: { me: () => ({ fullName: 'MO-A', isOwner: false, permissions: perms, holdsCashBox }), can: (p: string) => !p || perms.includes(p) } },
        { provide: MODULE_MANIFESTS, useValue: MODULES },
      ],
    });
    const harness = await RouterTestingHarness.create('/');
    harness.detectChanges();
    return Array.from(document.querySelectorAll('app-shell hydra-tabs .line a')).map(e => e.textContent!.trim());
  }

  it('is the second tab of the home page for the holder', async () => expect((await tabs(true)).slice(0, 2)).toEqual(['Aujourd\'hui', 'Ma caisse']));
  it('is not there for who holds none', async () => {
    expect(await tabs(false)).not.toContain('Ma caisse');
    TestBed.resetTestingModule();
    expect(await tabs(undefined)).not.toContain('Ma caisse');
  });
});
