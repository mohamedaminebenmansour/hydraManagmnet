"""Run: python tools/where/test_where.py"""
import pathlib
import tempfile

from where import missing, places

text = "| x | `B/cash/A.java` | `docs/b.md` | `not a place` | `--hy-brand` |"
assert [p for p, _ in places(text)] == ["B/cash/A.java", "docs/b.md"]
with tempfile.TemporaryDirectory() as d:
    (pathlib.Path(d) / "docs").mkdir()
    (pathlib.Path(d) / "docs/b.md").write_text("")
    assert missing(text, d) == ["B/cash/A.java"]
print("where: ok")
