"""Tests of size.py on a small temporary repository: python tools/size/test_size.py"""
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).with_name("size.py")
JAVA = "backend/src/main/java/tn/hydra/"


class SizeTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.dir = Path(self.tmp.name)
        self.git("init", "-q", "-b", "main")
        self.write(JAVA + "Big.java", 1000)
        self.write(JAVA + "Small.java", 300)
        self.write(JAVA + "Full.java", 800)
        self.commit()
        self.git("switch", "-q", "-c", "work")

    def git(self, *args):
        subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=t@test.local", "-c", "commit.gpgsign=false",
                        "-c", "core.autocrlf=false", *args], cwd=self.dir, check=True, capture_output=True)

    def write(self, path, lines):
        p = self.dir / path
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text("".join(f"line {i}\n" for i in range(lines)), encoding="utf-8", newline="\n")

    def commit(self):
        self.git("add", "-A")
        self.git("commit", "-q", "-m", "x")

    def check(self, code, *words):
        self.commit()
        r = subprocess.run([sys.executable, str(SCRIPT), "main"], cwd=self.dir, capture_output=True)
        out = (r.stdout + r.stderr).decode("utf-8")
        self.assertEqual(code, r.returncode, out)
        for w in words:
            self.assertIn(w, out)
        return out

    def test_a_big_file_may_not_grow_by_one_line(self):
        self.write(JAVA + "Big.java", 1001)
        self.check(1, "::error", "1001 lignes au lieu de 1000")

    def test_a_big_file_may_change_or_shrink(self):
        self.write(JAVA + "Big.java", 990)
        self.assertNotIn("::", self.check(0))

    def test_a_new_file_over_the_limit_is_refused(self):
        self.write(JAVA + "New.java", 801)
        self.check(1, "la limite est de 800")

    def test_a_file_may_not_pass_the_limit(self):
        self.write(JAVA + "Full.java", 801)
        self.check(1, "la limite est de 800")

    def test_exactly_the_limit_is_accepted_with_a_warning(self):
        self.write("frontend/src/app/new.component.ts", 800)
        self.check(0, "::warning")

    def test_passing_400_lines_only_warns(self):
        self.write(JAVA + "Small.java", 401)
        self.check(0, "::warning", "0 refusé(s)")

    def test_moving_a_big_file_keeps_its_size_as_the_limit(self):
        self.git("mv", JAVA + "Big.java", JAVA + "Moved.java")
        self.check(0, "1 fichier(s)")

    def test_moving_a_big_file_does_not_let_it_grow(self):
        self.git("mv", JAVA + "Big.java", JAVA + "Moved.java")
        self.write(JAVA + "Moved.java", 1005)
        self.check(1, "1005 lignes au lieu de 1000")

    def test_tests_migrations_and_documents_are_not_counted(self):
        self.write("backend/src/test/java/tn/hydra/LongTest.java", 2000)
        self.write("backend/src/main/resources/db/migration/V1__x.sql", 2000)
        self.write("frontend/src/app/x.spec.ts", 2000)
        self.write("docs/x.md", 2000)
        self.check(0, "0 fichier(s)")

    def test_growth_merged_in_main_is_not_blamed_on_the_branch(self):
        self.write(JAVA + "Other.java", 10)
        self.commit()
        self.git("switch", "-q", "main")
        self.write(JAVA + "Big.java", 1200)
        self.commit()
        self.git("switch", "-q", "work")
        self.write(JAVA + "Other.java", 20)
        self.check(0)


if __name__ == "__main__":
    unittest.main()
