import { HttpErrorResponse, HttpHeaders, HttpResponse } from '@angular/common/http';

/**
 * T79 (docs/core/CHANGED-BY-OTHER.md): a record comes with its edition, the state that was read. The interceptor puts it in the answer as `edition`; a save sends it back
 * with `seen(record.edition)`. When someone else changed the record meanwhile the server refuses, and the interceptor says who, when and what.
 */
export const EDITION = 'X-Hydra-Edition';

/** The options of a save. Without an edition nothing is sent and nothing is compared. */
export function seen(edition: string | null | undefined): { headers?: HttpHeaders } {
  return edition ? { headers: new HttpHeaders({ [EDITION]: edition }) } : {};
}

export function withEdition(r: HttpResponse<unknown>): HttpResponse<unknown> {
  const edition = r.headers.get(EDITION);
  return edition && r.body && typeof r.body === 'object' && !Array.isArray(r.body) ? r.clone({ body: { ...r.body, edition } }) : r;
}

/** Already said by the interceptor: a screen keeps what was typed and shows no second message. */
export function changedByOther(err: unknown): boolean {
  return err instanceof HttpErrorResponse && err.error?.code === 'RECORD_CHANGED';
}
