import { Injectable, signal } from '@angular/core';

export interface Question {
  title: string;
  text: string;
  /** What the button does: « Oui, archiver », never « OK ». */
  yes: string;
  /** « Annuler » when it is not said. */
  no?: string;
  /** The action removes or cancels something. */
  danger?: boolean;
  /** Asks why, under this title: the answer « yes » then needs 3 characters. Used by `askWhy`. */
  why?: string;
  /** Letters the reason needs, when the server asks for more than 3. */
  min?: number;
  /** What was already written, when the answer could not be sent. */
  written?: string;
}

/** A question before an action: `if (await this.asker.ask({ title, text, yes })) …`. Shown by `hydra-ask`, once in the application. */
@Injectable({ providedIn: 'root' })
export class AskService {
  readonly question = signal<Question | null>(null);
  readonly reason = signal('');
  private answer?: (yes: boolean) => void;

  ask(question: Question): Promise<boolean> {
    this.reply(false);
    this.reason.set(question.written ?? '');
    this.question.set(question);
    return new Promise(resolve => (this.answer = resolve));
  }

  /** The same window with a reason to write: the reason, or null when the person gives up. */
  async askWhy(question: Question & { why: string }): Promise<string | null> {
    return (await this.ask(question)) ? this.reason().trim() : null;
  }

  reply(yes: boolean): void {
    this.question.set(null);
    this.answer?.(yes);
    this.answer = undefined;
  }
}
