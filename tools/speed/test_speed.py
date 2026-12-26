import unittest

from speed import draws, inside, missing, undressed

CODE = {'select': "import { X } from 'primeng/overlay'; import { Y } from \"primeng/ripple\";", 'overlay': '', 'ripple': "import { Z } from 'primeng/select';"}


class SpeedTest(unittest.TestCase):
    def test_a_piece_brings_the_pieces_inside_it(self):
        self.assertEqual(inside('select', lambda n: CODE[n]), {'select', 'overlay', 'ripple'})

    def test_a_piece_without_colours_is_named_with_its_page(self):
        found = missing({'a.ts': "import { Select } from 'primeng/select';"}, "import select from '@primeuix/themes/aura/select';", lambda n: CODE[n], lambda n: n != 'overlay')
        self.assertEqual(found, {'ripple': 'a.ts'})

    def test_a_page_outside_the_frame_asks_for_the_colours(self):
        self.assertEqual(undressed("loadComponent: () => drawn(import('./a')) loadComponent: () => import('./b') loadComponent: () => import('./c')", lambda p: p == './b'), ['./b'])

    def test_a_piece_is_seen_through_the_files_between(self):
        files = {'x/a.ts': "import { B } from '../b';", 'b.ts': "import { T } from 'primeng/toast';", 'c.ts': "import { A } from '@angular/core';"}
        self.assertEqual([draws('x/a.ts', files), draws('c.ts', files)], [True, False])


if __name__ == '__main__':
    unittest.main()
