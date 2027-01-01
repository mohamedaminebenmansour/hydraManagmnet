"""Run: python tools/checks/test_parts.py"""
import tempfile

from pathlib import Path

from parts import classes, missing, reports, share, times

with tempfile.TemporaryDirectory() as d:
    d = Path(d)
    (d / "a").mkdir()
    (d / "a/Base.java").write_text("public abstract class Base {\n    @Test\n    void shared() {}\n}", encoding="utf-8")
    (d / "a/OneTest.java").write_text("class OneTest {\n    @Test\n    void x() {}\n}", encoding="utf-8")
    (d / "a/ChildTest.java").write_text("class ChildTest extends Base {\n}", encoding="utf-8")
    (d / "a/EachTest.java").write_text("class EachTest {\n    @ParameterizedTest\n    void x(int i) {}\n}", encoding="utf-8")
    (d / "a/Helper.java").write_text("class Helper {\n    // the word @Test in a sentence\n}", encoding="utf-8")
    assert classes(d) == ["a.ChildTest", "a.EachTest", "a.OneTest"]

    (d / "TEST-a.OneTest.xml").write_text('<testsuite name="a.OneTest" tests="2" skipped="1" time="1.5"/>', encoding="utf-8")
    (d / "TEST-a.OneTest$In.xml").write_text('<testsuite name="a.OneTest$In" tests="3" skipped="0" time="1,000.5"/>', encoding="utf-8")
    (d / "TEST-a.EachTest.xml").write_text('<testsuite name="a.EachTest" tests="0" skipped="0" time="0"/>', encoding="utf-8")
    ran = reports(d)
    assert ran["a.OneTest"] == (5, 1, 1002.0)
    assert missing(classes(d), ran) == ["a.ChildTest", "a.EachTest"]      # no report, and a report with no test

# The two slowest are apart, each class is in one part only, and a class that nobody measured is not left out.
cut = share(["slow", "slower", "b", "c", "new"], {"slow": 90, "slower": 100, "b": 4, "c": 5}, 3)
assert sorted(sum(cut, [])) == ["b", "c", "new", "slow", "slower"]
assert not any({"slow", "slower"} <= set(p) for p in cut)

names = classes()
for parts in (1, 2, 4, 7):
    cut = share(names, times(), parts)
    assert sorted(sum(cut, [])) == sorted(names), parts
assert len(names) == len(set(names)) > 300
print(f"parts: ok, {len(names)} classes")
