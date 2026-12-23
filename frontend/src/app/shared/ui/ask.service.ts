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
}

/** A question before an action: `if (await this.asker.ask({ title, text, yes })) …`. Shown by `hydra-ask`, once in the application. */
@Injectable({ providedIn: 'root' })
export class AskService {
  readonly question = signal<Question | null>(null);
  private answer?: (yes: boolean) => void;

  ask(question: Question): Promise<boolean> {
    this.reply(false);
    this.question.set(question);
    return new Promise(resolve => (this.answer = resolve));
  }

  reply(yes: boolean): void {
    this.question.set(null);
    this.answer?.(yes);
    this.answer = undefined;
  }
}
