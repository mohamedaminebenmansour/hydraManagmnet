"""Test of halves.py: every test class is played once, whatever the number of parts."""
from halves import TESTS, classes, part

names = classes()
assert len(names) > 250, "the folder of the tests was not read"
for parts in (1, 2, 3):
    cut = [part(names, i + 1, parts) for i in range(parts)]
    assert sorted(sum(cut, [])) == sorted(names), "a class is missing, or played twice"
    assert max(map(len, cut)) - min(map(len, cut)) <= 1
assert part(names, 1, 2) == part(list(reversed(names)), 1, 2), "the order of the disk must not matter"
assert "tn/hydra/support/ServerTest.java" not in names, "an abstract class has no test"
assert "tn/hydra/support/TestCompany.java" not in names, "a helper has no test"
assert all((TESTS / n).exists() for n in names)
print("halves.py: ok,", len(names), "classes")
