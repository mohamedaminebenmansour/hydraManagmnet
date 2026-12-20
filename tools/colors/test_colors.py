#!/usr/bin/env python3
"""Tests of colors.py: python tools/colors/test_colors.py"""
import unittest

from colors import count, judge, watched


class ColoursTest(unittest.TestCase):
    def test_counts_the_colour_codes(self):
        self.assertEqual(count("color: #fff; background: #0369a1; border: 1px solid rgba(0, 0, 0, .2);"), 3)
        self.assertEqual(count("{ color: '#0d9488', soft: '#f0fdfa80' }"), 2)

    def test_does_not_count_what_is_not_a_colour(self):
        self.assertEqual(count("var(--hy-brand) <input #field> &#233; @if (a#b) #add-button #default"), 0)

    def test_the_total_may_go_down_or_move_never_up(self):
        self.assertIsNone(judge({"a": 5}, {"a": 4})[0])
        self.assertIsNone(judge({"a": 5}, {"a": 2, "b": 3})[0])
        error, up = judge({"a": 5}, {"a": 5, "b": 1})
        self.assertIn("6 couleurs", error)
        self.assertEqual(up, [("b", 0, 1)])

    def test_watches_the_screens_only(self):
        self.assertTrue(watched("frontend/src/app/features/cash/pot.component.scss"))
        self.assertFalse(watched("frontend/src/styles/_tokens.scss"))
        self.assertFalse(watched("frontend/src/app/features/cash/cash.spec.ts"))


if __name__ == "__main__":
    unittest.main()
