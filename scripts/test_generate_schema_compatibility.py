import importlib.util
import subprocess
import tempfile
import unittest
from pathlib import Path


SCRIPT_PATH = Path(__file__).with_name("generate_schema_compatibility.py")
SPEC = importlib.util.spec_from_file_location("schema_compatibility", SCRIPT_PATH)
schema_compatibility = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(schema_compatibility)


class GenerateSchemaCompatibilityTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temporary_directory = tempfile.TemporaryDirectory(
            prefix=".schema-history-test-",
            dir=Path(__file__).resolve().parents[1],
        )
        self.repository = Path(self.temporary_directory.name)
        self.git("init", "--quiet")
        self.git("config", "user.name", "Schema Test")
        self.git("config", "user.email", "schema-test@example.invalid")
        self.git("config", "commit.gpgsign", "false")
        (self.repository / "README.md").write_text("initial\n", encoding="utf-8")

    def tearDown(self) -> None:
        self.temporary_directory.cleanup()

    def git(self, *arguments: str) -> None:
        subprocess.run(
            ["git", "-C", str(self.repository), *arguments],
            check=True,
            capture_output=True,
            text=True,
        )

    def commit(self, message: str, tag: str | None = None) -> None:
        self.git("add", "--all")
        self.git("commit", "--quiet", "-m", message)
        if tag:
            self.git("tag", tag)

    def add_migration(self, filename: str, sql: str) -> None:
        migration = self.repository / schema_compatibility.MIGRATION_DIRECTORY / filename
        migration.parent.mkdir(parents=True, exist_ok=True)
        migration.write_text(sql, encoding="utf-8")

    def test_lists_only_releases_that_introduce_a_schema_version(self) -> None:
        self.commit("initial database", "v0.9.1")

        self.add_migration("1.sqm", "CREATE TABLE foodItem (id TEXT PRIMARY KEY);")
        self.commit("feat(food): add the food catalog", "v0.9.2")

        (self.repository / "README.md").write_text("app-only change\n", encoding="utf-8")
        self.commit("docs: clarify app setup", "v0.9.3")

        self.add_migration("2.sqm", "CREATE INDEX foodItem_name_idx ON foodItem(name);")
        self.commit("perf(food): index catalog names", "v0.9.4")

        self.add_migration("3.sqm", "ALTER TABLE foodItem ADD COLUMN brand TEXT;")
        self.commit("feat(food): add brand", "v1.0.0")

        history = schema_compatibility.generate_history(self.repository, "v0.9.4")

        self.assertEqual(history["generatedFor"], "v0.9.4")
        self.assertEqual(history["currentSchemaVersion"], 3)
        self.assertEqual([release["release"] for release in history["releases"]], [
            "v0.9.1",
            "v0.9.2",
            "v0.9.4",
        ])
        self.assertEqual([release["schemaVersion"] for release in history["releases"]], [1, 2, 3])
        self.assertEqual(history["releases"][0]["schemaChanges"], ["Initial released schema (version 1)."])
        self.assertEqual(history["releases"][1]["schemaChanges"], ["feat(food): add the food catalog"])
        self.assertEqual(history["releases"][2]["schemaChanges"], ["perf(food): index catalog names"])

    def test_release_notes_include_current_schema_and_machine_readable_history(self) -> None:
        self.commit("initial database", "v1.0.0")
        history = schema_compatibility.generate_history(self.repository, "v1.0.0")

        notes = schema_compatibility.render_release_notes(history)

        self.assertIn("database schema **1**", notes)
        self.assertIn("Schema changes introduced in this release: Initial released schema", notes)
        self.assertIn("<!-- HEALTHCOACH_DATABASE_SCHEMA_HISTORY", notes)
        self.assertIn('"generatedFor":"v1.0.0"', notes)

    def test_release_notes_do_not_repeat_prior_schema_changes(self) -> None:
        self.commit("initial database", "v1.0.0")
        (self.repository / "README.md").write_text("app-only change\n", encoding="utf-8")
        self.commit("docs: update setup", "v1.0.1")

        history = schema_compatibility.generate_history(self.repository, "v1.0.1")
        notes = schema_compatibility.render_release_notes(history)

        self.assertEqual(history["currentSchemaVersion"], 1)
        self.assertEqual([release["release"] for release in history["releases"]], ["v1.0.0"])
        self.assertIn("No database schema changes in this release.", notes)


if __name__ == "__main__":
    unittest.main()