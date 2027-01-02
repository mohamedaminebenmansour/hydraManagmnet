import { HttpErrorResponse, HttpRequest } from '@angular/common/http';
import { PRESS, answered, pressed } from './press';

describe('one press makes one thing (T439)', () => {
  const order = (n = 3) => new HttpRequest('POST', '/api/purchase-orders', { quantity: n });
  const number = (r: HttpRequest<unknown>) => r.headers.get(PRESS);

  it('the same writing keeps its number while nobody answered', () => {
    const first = pressed(order());
    expect(number(first)).toMatch(/^[0-9a-f-]{36}$/);
    expect(number(pressed(order()))).toBe(number(first));
    answered(first, new HttpErrorResponse({ status: 0 }));
    expect(number(pressed(order()))).toBe(number(first));
    answered(first, new HttpErrorResponse({ status: 503 }));
    expect(number(pressed(order()))).toBe(number(first));
    expect(number(pressed(order(4)))).not.toBe(number(first));
  });

  it('once answered, the same writing on purpose is a new one', () => {
    const first = pressed(order(5));
    answered(first);
    const second = pressed(order(5));
    expect(number(second)).not.toBe(number(first));
    answered(second, new HttpErrorResponse({ status: 409 }));
    expect(number(pressed(order(5)))).not.toBe(number(second));
  });

  it('a reading, a file and a change of something that exists carry none', () => {
    expect(number(pressed(new HttpRequest('GET', '/api/x')))).toBeNull();
    expect(number(pressed(new HttpRequest('POST', '/api/x', new FormData())))).toBeNull();
    expect(number(pressed(new HttpRequest('PUT', '/api/x', { a: 1 })))).toBeNull();
  });
});
