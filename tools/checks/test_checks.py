"""Run: python tools/checks/test_checks.py"""
from checks import needed


def answer(*files):
    n = needed(list(files))
    return n["code"], n["screens"]


assert answer("TASKS.md", "docs/core/links.txt", ".claude/skills/x/SKILL.md") == (False, False)
assert answer("TASKS.md", "backend/src/main/java/tn/hydra/A.java") == (True, True)
assert answer("frontend/src/app/a.ts", "docs/a.md") == (True, True)
assert answer("backend/src/test/java/tn/hydra/ATest.java", "frontend/src/app/a.spec.ts", "tools/size/size.py", "deploy/real/hydra") == (True, False)
# the robot itself, the build, the settings and an unknown file run everything
for f in ("frontend/e2e/screens.spec.ts", ".github/workflows/ci.yml", "frontend/package-lock.json", "backend/pom.xml",
          "backend/src/main/resources/db/migration/V100__x.sql", "Dockerfile", "new-folder/file.txt"):
    assert answer("TASKS.md", f) == (True, True), f
assert answer() == (True, True)
print("checks: ok")
