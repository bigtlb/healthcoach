#!/usr/bin/env python3
"""Build the compressed, catalog-only SQLite seed used by HealthCoach."""

from __future__ import annotations

import argparse
import filecmp
import gzip
import math
import re
import shutil
import sqlite3
import tempfile
from contextlib import closing
from pathlib import Path
from typing import Any, Sequence


ROOT = Path(__file__).resolve().parents[1]
DEFAULT_OUTPUTS = (
    ROOT / "shared/src/jvmMain/resources/food-catalog-seed.db.gz",
    ROOT / "shared/src/androidMain/res/raw/food_catalog_seed.gz",
)
DEFAULT_SEED_VERSION_FILE = (
    ROOT / "shared/src/commonMain/kotlin/com/lbthomas/healthcoach/core/database/FoodCatalogSeedImporter.kt"
)
SEED_VERSION_PATTERN = re.compile(r"(internal const val FOOD_CATALOG_SEED_VERSION = )(\d+)(L)")
SNAPSHOT_START = "-- BEGIN GENERATED DATABASE FOOD SNAPSHOT"
SNAPSHOT_END = "-- END GENERATED DATABASE FOOD SNAPSHOT"
SEED_VERSION = 1

TABLE_COLUMNS: dict[str, tuple[str, ...]] = {
    "foodUnit": ("id", "name", "abbreviation", "isDefault", "updated_at"),
    "nutrientUnit": ("id", "code", "name", "abbreviation"),
    "nutritionProvenance": ("id", "code", "name"),
    "nutrientType": ("id", "code", "name", "displayOrder", "displayGroup", "parentTypeId", "defaultUnitId"),
    "foodItem": ("id", "name", "brand", "description", "defaultPortionId", "updated_at", "sourceFdcId"),
    "foodPortion": (
        "id",
        "foodItemId",
        "label",
        "quantity",
        "foodUnitId",
        "basisPortionId",
        "multiplier",
        "updated_at",
    ),
    "foodNutrient": (
        "id",
        "foodPortionId",
        "nutrientTypeId",
        "nutrientUnitId",
        "value",
        "provenanceId",
        "updated_at",
    ),
    "foodCode": ("id", "foodItemId", "value", "updated_at"),
    "foodCodeConflict": ("id", "foodItemId", "value", "updated_at"),
}


def _validate_catalog(connection: sqlite3.Connection) -> None:
    existing_tables = {
        row[0]
        for row in connection.execute("SELECT name FROM sqlite_master WHERE type = 'table'").fetchall()
    }
    missing_tables = set(TABLE_COLUMNS) - existing_tables
    if missing_tables:
        raise ValueError(f"Source database is missing tables: {', '.join(sorted(missing_tables))}")

    for table, expected_columns in TABLE_COLUMNS.items():
        actual_columns = tuple(row[1] for row in connection.execute(f"PRAGMA table_info({table})").fetchall())
        missing_columns = set(expected_columns) - set(actual_columns)
        if missing_columns:
            raise ValueError(f"Source table {table} is missing columns: {', '.join(sorted(missing_columns))}")

    violations = connection.execute("PRAGMA foreign_key_check").fetchall()
    if violations:
        raise ValueError(f"Source database contains foreign-key violations: {violations[:5]}")


def _flatten_portion_basis_rows(rows: list[tuple[Any, ...]]) -> list[tuple[Any, ...]]:
    columns = TABLE_COLUMNS["foodPortion"]
    id_index = columns.index("id")
    food_item_index = columns.index("foodItemId")
    basis_index = columns.index("basisPortionId")
    multiplier_index = columns.index("multiplier")
    rows_by_id = {row[id_index]: row for row in rows}
    flattened_rows = []

    for row in rows:
        basis_id = row[basis_index]
        if basis_id is None:
            flattened_rows.append(row)
            continue

        portion_id = row[id_index]
        food_item_id = row[food_item_index]
        current_id = portion_id
        current_basis_id = basis_id
        multiplier = 1.0
        visited: set[str] = set()
        chain_length = 0

        while current_basis_id is not None:
            if current_id in visited:
                raise ValueError(f"Cycle in portion basis chain involving portion {current_id}.")
            visited.add(current_id)
            current_row = rows_by_id.get(current_id)
            if current_row is None:
                raise ValueError(f"Portion basis chain references missing portion {current_id}.")
            if current_row[food_item_index] != food_item_id:
                raise ValueError(f"Portion basis chain for {portion_id} crosses food items.")

            try:
                current_multiplier = float(current_row[multiplier_index])
            except (TypeError, ValueError):
                current_multiplier = math.nan
            if not math.isfinite(current_multiplier) or current_multiplier <= 0.0:
                raise ValueError(f"Portion {current_id} has an invalid basis multiplier.")
            multiplier *= current_multiplier
            if not math.isfinite(multiplier) or multiplier <= 0.0:
                raise ValueError(f"Portion basis multipliers for {portion_id} cannot be represented safely.")

            current_id = current_basis_id
            current_row = rows_by_id.get(current_id)
            if current_row is None:
                raise ValueError(f"Portion {portion_id} references missing basis portion {current_id}.")
            if current_row[food_item_index] != food_item_id:
                raise ValueError(f"Portion basis chain for {portion_id} crosses food items.")
            current_basis_id = current_row[basis_index]
            chain_length += 1

        if chain_length > 1:
            flattened_row = list(row)
            flattened_row[basis_index] = current_id
            flattened_row[multiplier_index] = multiplier
            flattened_rows.append(tuple(flattened_row))
        else:
            flattened_rows.append(row)

    return flattened_rows


def _select_rows(connection: sqlite3.Connection, table: str, columns: Sequence[str]) -> list[tuple[Any, ...]]:
    selected_columns = ", ".join(columns)
    order_by = "id"
    if table == "foodPortion":
        order_by = "basisPortionId IS NOT NULL, id"
    elif table == "foodNutrient":
        order_by = "foodPortionId, nutrientTypeId"
    elif table == "foodCode":
        order_by = "value"
    elif table == "foodCodeConflict":
        order_by = "value, foodItemId"
    elif table == "nutrientType":
        order_by = "parentTypeId IS NOT NULL, displayOrder, id"
    rows = connection.execute(f"SELECT {selected_columns} FROM {table} ORDER BY {order_by}").fetchall()
    return _flatten_portion_basis_rows(rows) if table == "foodPortion" else rows


def _create_seed_database(source: sqlite3.Connection, destination: Path) -> dict[str, int]:
    _validate_catalog(source)
    destination_connection = sqlite3.connect(destination)
    try:
        destination_connection.execute("PRAGMA foreign_keys = ON")
        destination_connection.execute("PRAGMA journal_mode = OFF")
        destination_connection.execute("PRAGMA synchronous = OFF")

        for table in TABLE_COLUMNS:
            schema = source.execute(
                "SELECT sql FROM sqlite_master WHERE type = 'table' AND name = ?",
                (table,),
            ).fetchone()[0]
            destination_connection.execute(schema)

        row_counts: dict[str, int] = {}
        for table, columns in TABLE_COLUMNS.items():
            rows = _select_rows(source, table, columns)
            placeholders = ", ".join("?" for _ in columns)
            destination_connection.executemany(
                f"INSERT INTO {table} ({', '.join(columns)}) VALUES ({placeholders})",
                rows,
            )
            row_counts[table] = len(rows)

        destination_connection.execute(f"PRAGMA user_version = {SEED_VERSION}")
        destination_connection.commit()
        violations = destination_connection.execute("PRAGMA foreign_key_check").fetchall()
        if violations:
            raise ValueError(f"Generated seed database contains foreign-key violations: {violations[:5]}")
        return row_counts
    finally:
        destination_connection.close()


def _write_gzip(source_path: Path, destination_path: Path) -> None:
    destination_path.parent.mkdir(parents=True, exist_ok=True)
    with source_path.open("rb") as source, destination_path.open("wb") as compressed:
        with gzip.GzipFile(filename="", mode="wb", fileobj=compressed, mtime=0) as archive:
            shutil.copyfileobj(source, archive)


def read_seed_version(path: Path) -> int:
    content = path.read_text(encoding="utf-8")
    matches = list(SEED_VERSION_PATTERN.finditer(content))
    if len(matches) != 1:
        raise ValueError(f"Expected exactly one food catalog seed version in {path}.")
    return int(matches[0].group(2))


def update_seed_version(path: Path) -> int:
    content = path.read_text(encoding="utf-8")
    matches = list(SEED_VERSION_PATTERN.finditer(content))
    if len(matches) != 1:
        raise ValueError(f"Expected exactly one food catalog seed version in {path}.")
    new_version = int(matches[0].group(2)) + 1
    updated_content = SEED_VERSION_PATTERN.sub(rf"\g<1>{new_version}\g<3>", content, count=1)
    path.write_text(updated_content, encoding="utf-8")
    return new_version


def remove_migration_snapshot(path: Path) -> bool:
    content = path.read_text(encoding="utf-8")
    if SNAPSHOT_START not in content and SNAPSHOT_END not in content:
        return False
    if content.count(SNAPSHOT_START) != 1 or content.count(SNAPSHOT_END) != 1:
        raise ValueError(f"Migration must contain exactly one complete database snapshot: {path}")
    start = content.index(SNAPSHOT_START)
    end = content.index(SNAPSHOT_END) + len(SNAPSHOT_END)
    if start >= end or content[end:].strip():
        raise ValueError(f"The generated database snapshot is not the final migration section: {path}")
    line_start = content.rfind("\n", 0, start) + 1
    path.write_text(content[:line_start].rstrip() + "\n", encoding="utf-8")
    return True


def build(
    database_path: Path,
    outputs: Sequence[Path] = DEFAULT_OUTPUTS,
    migration_path: Path | None = None,
    version_file: Path = DEFAULT_SEED_VERSION_FILE,
) -> dict[str, int]:
    source_path = database_path.resolve()
    resolved_outputs = [output.resolve() for output in outputs]
    if not resolved_outputs:
        raise ValueError("At least one output path is required.")
    if source_path in resolved_outputs:
        raise ValueError("The seed output must not overwrite the source database.")
    current_version = read_seed_version(version_file)

    for output in resolved_outputs:
        output.parent.mkdir(parents=True, exist_ok=True)

    with tempfile.TemporaryDirectory(prefix="food-catalog-seed-", dir=resolved_outputs[0].parent) as directory:
        raw_seed_path = Path(directory) / "food-catalog-seed.db"
        compressed_seed_path = Path(directory) / "food-catalog-seed.db.gz"
        uri = source_path.as_uri() + "?mode=ro"
        with closing(sqlite3.connect(uri, uri=True)) as source:
            source.execute("PRAGMA query_only = ON")
            counts = _create_seed_database(source, raw_seed_path)
        _write_gzip(raw_seed_path, compressed_seed_path)
        seed_changed = any(
            not output.exists() or not filecmp.cmp(compressed_seed_path, output, shallow=False)
            for output in resolved_outputs
        )
        for output in resolved_outputs:
            shutil.copyfile(compressed_seed_path, output)

        if seed_changed:
            version = update_seed_version(version_file)
            print(f"Updated food catalog seed version to {version} in {version_file}")
        else:
            print(f"Food catalog seed is unchanged; version remains {current_version}")

        if migration_path is not None:
            if remove_migration_snapshot(migration_path):
                print(f"Removed generated food snapshot SQL from {migration_path}")
            else:
                print(f"No generated full-database snapshot present in {migration_path}")

    summary = ", ".join(f"{table}={count}" for table, count in counts.items())
    print(f"Built catalog-only seed from read-only database {database_path}: {summary}")
    for output in resolved_outputs:
        print(f"  {output}: {output.stat().st_size:,} compressed bytes")
    return counts


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--database", type=Path, required=True, help="Source HealthCoach SQLite database (read-only).")
    parser.add_argument(
        "--output",
        type=Path,
        action="append",
        help="Output path; may be supplied more than once. Defaults to the JVM and Android resource locations.",
    )
    parser.add_argument(
        "--migration",
        type=Path,
        help="Remove the generated database snapshot section from this SQLDelight migration.",
    )
    arguments = parser.parse_args()
    build(arguments.database, arguments.output or DEFAULT_OUTPUTS, arguments.migration)


if __name__ == "__main__":
    main()