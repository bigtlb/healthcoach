import gzip
import sqlite3
import tempfile
import unittest
from contextlib import closing
from pathlib import Path

import build_food_catalog_seed as seed


class BuildFoodCatalogSeedTest(unittest.TestCase):
    def test_seed_contains_only_catalog_tables_and_preserves_rows(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source_path = root / "source.db"
            output_path = root / "food-catalog-seed.db.gz"
            self.create_source_database(source_path)

            counts = seed.build(source_path, [output_path])

            self.assertEqual(1, counts["foodItem"])
            self.assertEqual(2, counts["foodPortion"])
            self.assertEqual(1, counts["foodNutrient"])
            self.assertEqual(1, counts["foodCode"])
            self.assertEqual(0, counts["foodCodeConflict"])

            unpacked_path = root / "unpacked.db"
            with gzip.open(output_path, "rb") as compressed, unpacked_path.open("wb") as unpacked:
                unpacked.write(compressed.read())
            with closing(sqlite3.connect(unpacked_path)) as connection:
                table_names = {
                    row[0]
                    for row in connection.execute("SELECT name FROM sqlite_master WHERE type = 'table'").fetchall()
                }
                self.assertEqual(set(seed.TABLE_COLUMNS), table_names)
                self.assertEqual(
                    ("food-manual", "O'Brien Special", "Brand", "Local item", "portion-serving", 42, None),
                    connection.execute("SELECT * FROM foodItem").fetchone(),
                )
                self.assertEqual(
                    ("code-manual", "food-manual", "1234567890123", 42),
                    connection.execute("SELECT * FROM foodCode").fetchone(),
                )
                self.assertEqual([], connection.execute("PRAGMA foreign_key_check").fetchall())

    def test_removes_only_the_full_database_snapshot_from_migration(self):
        with tempfile.TemporaryDirectory() as directory:
            migration = Path(directory) / "7.sqm"
            migration.write_text(
                "ALTER TABLE foodItem ADD COLUMN sourceFdcId TEXT;\n\n"
                f"{seed.SNAPSHOT_START}\nINSERT INTO foodItem VALUES ('private row');\n"
                f"{seed.SNAPSHOT_END}\n",
                encoding="utf-8",
            )

            seed.remove_migration_snapshot(migration)

            self.assertEqual("ALTER TABLE foodItem ADD COLUMN sourceFdcId TEXT;\n", migration.read_text(encoding="utf-8"))

    def test_leaves_migration_untouched_when_it_has_no_full_database_snapshot(self):
        with tempfile.TemporaryDirectory() as directory:
            migration = Path(directory) / "7.sqm"
            original = "ALTER TABLE foodItem ADD COLUMN sourceFdcId TEXT;\n"
            migration.write_text(original, encoding="utf-8")

            self.assertFalse(seed.remove_migration_snapshot(migration))
            self.assertEqual(original, migration.read_text(encoding="utf-8"))

    @staticmethod
    def create_source_database(path: Path) -> None:
        with closing(sqlite3.connect(path)) as connection:
            connection.execute("PRAGMA foreign_keys = ON")
            connection.executescript(
                """
                CREATE TABLE foodUnit (
                    id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, abbreviation TEXT,
                    isDefault INTEGER NOT NULL, updated_at INTEGER NOT NULL
                );
                CREATE TABLE nutrientUnit (
                    id TEXT PRIMARY KEY NOT NULL, code TEXT NOT NULL UNIQUE, name TEXT NOT NULL,
                    abbreviation TEXT NOT NULL
                );
                CREATE TABLE nutritionProvenance (
                    id TEXT PRIMARY KEY NOT NULL, code TEXT NOT NULL UNIQUE, name TEXT NOT NULL
                );
                CREATE TABLE nutrientType (
                    id TEXT PRIMARY KEY NOT NULL, code TEXT NOT NULL UNIQUE, name TEXT NOT NULL,
                    displayOrder INTEGER NOT NULL, displayGroup TEXT NOT NULL,
                    parentTypeId TEXT REFERENCES nutrientType(id),
                    defaultUnitId TEXT NOT NULL REFERENCES nutrientUnit(id)
                );
                CREATE TABLE foodItem (
                    id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, brand TEXT, description TEXT,
                    defaultPortionId TEXT, updated_at INTEGER NOT NULL, sourceFdcId TEXT
                );
                CREATE TABLE foodPortion (
                    id TEXT PRIMARY KEY NOT NULL, foodItemId TEXT NOT NULL REFERENCES foodItem(id),
                    label TEXT NOT NULL, quantity REAL, foodUnitId TEXT REFERENCES foodUnit(id),
                    basisPortionId TEXT REFERENCES foodPortion(id), multiplier REAL, updated_at INTEGER NOT NULL
                );
                CREATE TABLE foodNutrient (
                    id TEXT PRIMARY KEY NOT NULL, foodPortionId TEXT NOT NULL REFERENCES foodPortion(id),
                    nutrientTypeId TEXT NOT NULL REFERENCES nutrientType(id),
                    nutrientUnitId TEXT NOT NULL REFERENCES nutrientUnit(id), value REAL NOT NULL,
                    provenanceId TEXT NOT NULL REFERENCES nutritionProvenance(id), updated_at INTEGER NOT NULL,
                    UNIQUE (foodPortionId, nutrientTypeId)
                );
                CREATE TABLE foodCode (
                    id TEXT PRIMARY KEY NOT NULL, foodItemId TEXT NOT NULL REFERENCES foodItem(id),
                    value TEXT NOT NULL UNIQUE, updated_at INTEGER NOT NULL
                );
                CREATE TABLE foodCodeConflict (
                    id TEXT PRIMARY KEY NOT NULL, foodItemId TEXT NOT NULL REFERENCES foodItem(id),
                    value TEXT NOT NULL, updated_at INTEGER NOT NULL, UNIQUE (foodItemId, value)
                );
                CREATE TABLE mealEntry (privateDescription TEXT);
                CREATE TABLE profileSetting (privateValue TEXT);

                INSERT INTO foodUnit VALUES ('unit-each', 'Each', 'ea', 1, 0);
                INSERT INTO nutrientUnit VALUES ('unit-kcal', 'kcal', 'kilocalories', 'kcal');
                INSERT INTO nutritionProvenance VALUES ('provenance-user', 'USER', 'User');
                INSERT INTO nutrientType VALUES ('nutrient-energy', 'energy', 'Calories', 0, 'CORE', NULL, 'unit-kcal');
                INSERT INTO foodItem VALUES ('food-manual', 'O''Brien Special', 'Brand', 'Local item', 'portion-serving', 42, NULL);
                INSERT INTO foodPortion VALUES ('portion-serving', 'food-manual', 'Serving', 1, 'unit-each', NULL, NULL, 42);
                INSERT INTO foodPortion VALUES ('portion-half', 'food-manual', 'Half', 0.5, 'unit-each', 'portion-serving', 0.5, 42);
                INSERT INTO foodNutrient VALUES (
                    'nutrient-manual', 'portion-serving', 'nutrient-energy', 'unit-kcal',
                    110, 'provenance-user', 42
                );
                INSERT INTO foodCode VALUES ('code-manual', 'food-manual', '1234567890123', 42);
                INSERT INTO mealEntry VALUES ('DO NOT INCLUDE');
                INSERT INTO profileSetting VALUES ('DO NOT INCLUDE');
                """
            )
            connection.commit()


if __name__ == "__main__":
    unittest.main()