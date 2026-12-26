import { Subject } from 'rxjs';

import { CashMovement } from '@app/core/models/cash.model';
import { OperationList } from './operation-list';

const rows = (from: number, to: number) => Array.from({ length: to - from }, (_, i) => ({ id: `m${from + i}` }) as CashMovement);

describe('OperationList', () => {
  let asked: number[], answer: Subject<CashMovement[] | null>, list: OperationList;
  const say = (r: CashMovement[] | null) => answer.next(r);
  beforeEach(() => {
    asked = [];
    list = new OperationList((_, skip) => { asked.push(skip); return answer = new Subject(); });
    list.load();
  });

  it('a payment made meanwhile moves the others: no line twice, none lost', () => {
    say(rows(0, 100));
    list.load(true);
    say(rows(99, 199));
    expect(list.rows().map(m => m.id)).toEqual(rows(0, 199).map(m => m.id));
    expect(list.more()).toBeTrue();
  });

  it('« Voir les suivantes » pressed twice asks once', () => {
    say(rows(0, 100));
    list.load(true);
    list.load(true);
    expect(asked).toEqual([0, 100]);
  });

  it('the network cut keeps the lines and the button; the first reading says that it failed', () => {
    say(null);
    expect([list.failed(), list.loading()]).toEqual([true, false]);
    list.load();
    say(rows(0, 100));
    expect(list.failed()).toBeFalse();
    list.load(true);
    say(null);
    expect([list.rows().length, list.more(), list.asksMore(), list.failed()]).toEqual([100, true, false, true]);
  });
});
