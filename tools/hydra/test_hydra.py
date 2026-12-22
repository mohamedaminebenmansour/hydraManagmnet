"""Run: python tools/hydra/test_hydra.py"""
from hydra import dead_links, finished, match, near_tests, rows, together, written

assert match("a/b/c.java", "a/**") and match("a/b/c.java", "a/**/*.java") and match("a/c.java", "a/**/*.java")
assert match("a/c.java", "a/*.java") and not match("a/b/c.java", "a/*.java")
assert not match("axc.java", "a.c.java")

rules = [{"level": "LOOK", "when": ["b.ts"], "also": ["c.ts"], "why": "look"},
         {"level": "MUST", "when": ["db/V*.sql"], "also": ["MAP.md"], "why": "must"}]
assert [(lv, left) for lv, _, left in written(["b.ts", "db/V1.sql"], rules)] == [("MUST", ["MAP.md"]), ("LOOK", ["c.ts"])]
assert written(["db/V1.sql", "MAP.md"], rules) == []
assert written(["other"], rules) == []
assert dead_links(rules, ["b.ts", "db/V1.sql", "MAP.md"]) == [("look", "c.ts")]

history = [["a", "b"], ["a", "b"], ["a", "b", "z"], ["a", "z"]]
assert together({"a"}, history, ["a", "b", "z"]) == {"b": (3, 4)}      # z: only 2 times
assert together({"a"}, history, ["a", "z"]) == {}                      # b does not exist any more

board = "| T1 | One | — | todo | x | — |\n| # | Task |\n| O5 | Backup | todo | note |"
assert [c[0] for c in rows(board)] == ["T1", "O5"]
assert finished(["T1", "x", "me", "review", "`feature/a`"], {"feature/a"})
assert not finished(["T1", "x `feature/a`", "me", "doing", "`feature/b`"], {"feature/a"}) and not finished(["T1", "x"], set())
assert near_tests(["b/main/java/p/A.java"], ["b/test/java/p/BTest.java", "b/test/java/q/CTest.java"]) == {"b/test/java/p/BTest.java"}
print("hydra: ok")
