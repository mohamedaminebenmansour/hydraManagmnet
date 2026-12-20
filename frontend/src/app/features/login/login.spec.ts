import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { AuthService } from '../../core/auth.service';
import { LoginComponent, loginError } from './login.component';

describe('LoginComponent (T18)', () => {
  const login = jasmine.createSpy('login');
  async function open() {
    TestBed.configureTestingModule({ providers: [provideRouter([]), { provide: AuthService, useValue: { login } }] });
    const f = TestBed.createComponent(LoginComponent);
    f.detectChanges();
    await f.whenStable(); // the fields are connected one tick later
    const root = f.nativeElement as HTMLElement;
    const type = (id: string, v: string) => {
      const i = root.querySelector<HTMLInputElement>('#' + id)!;
      i.value = v;
      i.dispatchEvent(new Event('input'));
    };
    const send = () => { root.querySelector('form')!.dispatchEvent(new Event('submit')); f.detectChanges(); };
    return { root, type, send };
  }
  beforeEach(() => login.calls.reset());

  it('password managers recognise the two fields', async () => {
    const { root } = await open();
    const fields = Array.from(root.querySelectorAll('form input'));
    expect(fields.map(i => i.getAttribute('autocomplete'))).toEqual(['username', 'current-password']);
    expect(root.querySelector<HTMLButtonElement>('form button')!.type).toBe('submit');
  });

  it('sends once, without the spaces around the address', async () => {
    login.and.returnValue(new Subject());
    const { type, send } = await open();
    type('email', ' a@test.local ');
    type('password', ' x ');
    send();
    send();
    expect(login.calls.allArgs()).toEqual([['a@test.local', ' x ']]);
  });

  it('asks for both fields before calling the server', async () => {
    login.and.returnValue(of({}));
    const { root, send } = await open();
    send();
    expect(login).not.toHaveBeenCalled();
    expect(root.querySelector('[role=alert]')!.textContent).toContain('adresse e-mail et votre mot de passe');
  });

  it('gives the same message for a wrong address and a wrong password, and lets the person try again', async () => {
    login.and.returnValue(throwError(() => ({ status: 401 })));
    const { root, type, send } = await open();
    type('email', 'a@test.local');
    type('password', 'x');
    send();
    expect(root.querySelector('[role=alert]')!.textContent).toContain('Email ou mot de passe incorrect');
    expect(root.querySelector<HTMLButtonElement>('form button')!.disabled).toBeFalse();
    expect(loginError({ status: 429, error: { message: 'Trop d’essais.' } })).toBe('Trop d’essais.');
  });
});
