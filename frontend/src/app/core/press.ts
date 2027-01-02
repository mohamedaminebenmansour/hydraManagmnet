import { HttpErrorResponse, HttpRequest } from '@angular/common/http';

/**
 * T439: one press makes one thing (backend: common/PressOnce.java). Each POST carries the number of the press. When the answer was lost (no network, server stopped) the same writing sent again
 * keeps its number, so the server says « C'est déjà enregistré » and does not make it a second time. Once answered, the next press is a new one: two equal orders on purpose stay possible.
 */
export const PRESS = 'X-Press';
const waiting = new Map<string, string>();

const same = (req: HttpRequest<unknown>) => `${req.urlWithParams} ${JSON.stringify(req.body)}`;

export function pressed<T>(req: HttpRequest<T>): HttpRequest<T> {
  if (req.method !== 'POST' || req.body === null || req.body instanceof FormData || req.headers.has(PRESS)) return req;
  const what = same(req), number = waiting.get(what) ?? crypto.randomUUID();
  waiting.set(what, number);
  return req.clone({ setHeaders: { [PRESS]: number } });
}

/** The server answered: what it said is known. Without an answer the number is kept for the next try. */
export function answered(req: HttpRequest<unknown>, err?: unknown): void {
  if (err instanceof HttpErrorResponse && (err.status === 0 || err.status >= 500)) return;
  waiting.delete(same(req));
}
