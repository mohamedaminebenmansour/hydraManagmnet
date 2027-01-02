#!/usr/bin/env python3
"""Tests of guards.py: python tools/guards/test_guards.py"""
import unittest

import guards
from guards import BACK, PIECE, TOAST_HOME, both_ways, judge, module_links, nameless, not_free, raw_numbers, sizes

NOTHING = {"pairs": set(), "sql": set(), "pieces": {}, "sizes": {}, "toasts": set(), "paid": {}, "nameless": {}}


class GuardsTest(unittest.TestCase):
    def test_finds_two_modules_that_use_each_other(self):
        links = module_links([(BACK + "cash/A.java", "import tn.hydra.process.B;"), (BACK + "process/B.java", "    tn.hydra.cash.A a;"),
                              (BACK + "cash/A.java", "import tn.hydra.audit.C;")])
        self.assertEqual(both_ways(links), {("cash", "process")})

    def test_a_comment_the_package_line_and_its_own_module_are_not_links(self):
        self.assertEqual(module_links([(BACK + "cash/A.java", " * see tn.hydra.process.B"), (BACK + "cash/x/A.java", "package tn.hydra.cash.x;"),
                                       (BACK + "cash/A.java", "import tn.hydra.cash.x.B;"), (BACK + "HydraApplication.java", "import tn.hydra.cash.A;")]), set())

    def test_counts_fixed_sizes_only_when_a_token_exists(self):
        self.assertEqual(sizes("padding: 8px 12px; font-size: 13px; margin-top: 6px"), 4)
        self.assertEqual(sizes('<div style="gap:10px">'), 1)
        self.assertEqual(sizes("padding: var(--hy-2); border-radius: 999px; margin: 0 1px; width: 320px; border: 4px solid; scroll-margin: 8px"), 0)

    def test_counts_only_the_pieces_hydra_has(self):
        self.assertTrue(PIECE.search("import { ButtonModule } from 'primeng/button';"))
        self.assertFalse(PIECE.search("import { DialogModule } from 'primeng/dialog';"))

    def test_what_exists_is_accepted_what_is_new_is_refused(self):
        old = {"pairs": {("cash", "process")}, "sql": {"X"}, "pieces": {"a": 2}, "sizes": {"a": 5}, "toasts": {TOAST_HOME}, "paid": {}, "nameless": {}}
        self.assertEqual(judge(old, old), [])
        self.assertEqual(judge(old, NOTHING), [])
        self.assertEqual(judge(old, {**old, "sizes": {"a": 3, "b": 2}}), [])
        self.assertEqual(len(judge(old, {**old, "pairs": {("cash", "process"), ("a", "b")}, "sql": {"X", "Y"}, "pieces": {"a": 3}, "sizes": {"a": 6}})), 4)
        self.assertIn("b (+1)", judge(old, {**old, "pieces": {"a": 2, "b": 1}})[0])

    def test_one_place_for_messages(self):
        self.assertEqual(judge(NOTHING, {**NOTHING, "toasts": {TOAST_HOME}}), [])
        self.assertIn("shell.html", judge(NOTHING, {**NOTHING, "toasts": {TOAST_HOME, "shell.html"}})[0])

    def test_a_sign_alone_is_not_a_name(self):
        self.assertEqual(nameless('<button pButton icon="pi pi-times" [disabled]="a > 1" (click)="x()"></button><p-button icon="pi pi-plus" /><button (click)="y()">@if (a) { <i class="pi"></i> }</button>'), 3)
        self.assertEqual(nameless('<button pButton icon="pi pi-times" aria-label="Fermer"></button><p-button icon="a" ariaLabel="B" /><button pButton [label]="l()"></button><button><i class="pi"></i> Payer</button><button>{{ name }}</button>'), 0)
        self.assertIn("a.ts", judge(NOTHING, {**NOTHING, "nameless": {"a.ts": 1}})[0])

    def test_a_plain_box_for_a_number_with_decimals_is_refused(self):
        self.assertEqual(raw_numbers('<input #q type="number" step="any" (input)="set(a > 1)" /><input class="x"\n inputmode="decimal" [value]="v" /><input [type]="\'number\'" />'), 3)
        self.assertEqual(raw_numbers('<input type="number" inputmode="numeric" /><input type="text" /><input type="checkbox" (change)="number(1)" /><hydra-number-input inputId="q" />'), 0)
        self.assertIn("a.ts", judge({**NOTHING, "numbers": {"a.ts": 1}}, {**NOTHING, "numbers": {"a.ts": 2}})[0])
        self.assertEqual(judge({**NOTHING, "numbers": {"a.ts": 1}}, {**NOTHING, "numbers": {"a.ts": 1}}), [])

    def test_a_grey_button_says_why(self):
        self.assertEqual(guards.silent_grey('<hydra-button label="Payer" [disabled]="!reason()" (press)="pay()" />'), 1)
        self.assertEqual(guards.silent_grey("""<hydra-button label="Payer" [disabled]="a() > 0" [why]="x ? 'Choisissez.' : ''" />"""), 0)
        self.assertEqual(guards.silent_grey('<hydra-button label="Payer" [disabled]="!reason()" why="Écrivez le motif." />'), 0)
        for calm in ("busy()", "busy() === r.id", "page() === 0", "p.page + 1 >= pages(p)", "month() >= now"):
            self.assertEqual(guards.silent_grey(f'<hydra-button label="Après" [disabled]="{calm}" />'), 0, calm)

    def test_a_wait_made_by_hand(self):
        for hand in ('<p role="status">Chargement…</p>', '<div><i class="pi pi-spin pi-spinner"></i> Lecture…</div>', "{{ s() || 'Chargement…' }}"):
            self.assertEqual(len(guards.HAND_WAIT.findall(hand)), 1, hand)
        self.assertEqual(len(guards.HAND_WAIT.findall('<hydra-loading shape="small" text="Chargement des lignes…" />')), 0)

    def test_a_page_never_shows_its_code(self):
        self.assertEqual(len(guards.SHOWN_CODE.findall(r"""<p>{{ a() ? 'rien n\'est à payer' : 'Non' }}</p>""")), 1)
        self.assertEqual(len(guards.SHOWN_CODE.findall(r"""<p>{{ a() ? 'rien n\\'est à payer' : 'Non' }} l\'an {{ b }}</p>""")), 0)
        self.assertIn("a.ts", judge(NOTHING, {**NOTHING, "shown": {"a.ts": 1}})[0])

    def test_refuses_the_versions_that_are_no_longer_free(self):
        self.assertEqual(not_free('{"dependencies": {"primeng": "21.1.10", "primeicons": "^7.0.0"}}'), {})
        self.assertEqual(not_free('{"dependencies": {"primeng": "^22.0.0"}, "devDependencies": {"primeicons": "latest"}}'), {"primeng": "^22.0.0", "primeicons": "latest"})
        self.assertIn("primeng 22.0.0", judge(NOTHING, {**NOTHING, "paid": {"primeng": "22.0.0"}})[0])


if __name__ == "__main__":
    unittest.main()
