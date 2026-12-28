#!/usr/bin/env python3
"""Generate the released database-schema history from Git tags and migrations."""

from __future__ import annotations

import argparse
import json
import re
import subprocess
from pathlib import Path
from typing import Any


MIGRATION_DIRECTORY = "shared/src/commonMain/sqldelight/migrations"
SCHEMA_HISTORY_MARKER = "HEALTHCOACH_DATABASE_SCHEMA_HISTORY"


def git(repository: Path, *arguments: str) -> str:
    result = subprocess.run(
        ["git", "-C", str(repository), *arguments],
        check=True,
        capture_output=True,
        text=True,
    )
    return result.stdout.strip()


def release_tags(repository: Path, target_tag: str) -> list[str]:
    tags = git(
        repository,
        "tag",
        "--merged",
        target_tag,
        "--list",
        "v*",
        "--sort=v:refname",
    ).splitlines()
    if target_tag not in tags:
        raise ValueError(f"Target release tag {target_tag!r} is not an available v* tag")
    return tags[: tags.index(target_tag) + 1]


def schema_version_at_tag(repository: Path, tag: str) -> int:
    files = git(
        repository,
        "ls-tree",
        "-r",
        "--name-only",
        tag,
        "--",
        MIGRATION_DIRECTORY,
    ).splitlines()
    migration_numbers = [
        int(match.group(1))
        for path in files
        if (match := re.search(r"/([0-9]+)\.sqm$", path)) is not None
    ]
    return max(migration_numbers, default=0) + 1


def schema_changes_since(
    repository: Path,
    previous_tag: str | None,
    tag: str,
    schema_version: int,
) -> list[str]:
    if previous_tag is None:
        return [f"Initial released schema (version {schema_version})."]

    changed_files = git(
        repository,
        "diff",
        "--name-only",
        f"{previous_tag}..{tag}",
        "--",
        MIGRATION_DIRECTORY,
    ).splitlines()
    migration_files = [path for path in changed_files if path.endswith(".sqm")]
    if not migration_files:
        return ["No database schema changes."]

    subjects = git(
        repository,
        "log",
        "--no-merges",
        "--format=%s",
        f"{previous_tag}..{tag}",
        "--",
        *migration_files,
    ).splitlines()
    summaries: list[str] = []
    for subject in subjects:
        summary = subject.strip().replace("-->", "—>")
        if summary and summary not in summaries:
            summaries.append(summary)
    if summaries:
        return summaries

    filenames = ", ".join(Path(path).name for path in migration_files)
    return [f"Updated migration files: {filenames}."]


def generate_history(repository: Path, target_tag: str) -> dict[str, Any]:
    tags = release_tags(repository, target_tag)
    releases: list[dict[str, Any]] = []
    previous_schema_tag: str | None = None
    previous_schema_version: int | None = None
    for tag in tags:
        schema_version = schema_version_at_tag(repository, tag)
        if previous_schema_version is not None and schema_version == previous_schema_version:
            continue
        if previous_schema_version is not None and schema_version < previous_schema_version:
            raise ValueError(
                f"Schema version decreased from {previous_schema_version} to {schema_version} at {tag}"
            )
        releases.append(
            {
                "release": tag,
                "schemaVersion": schema_version,
                "schemaChanges": schema_changes_since(
                    repository,
                    previous_schema_tag,
                    tag,
                    schema_version,
                ),
            }
        )
        previous_schema_tag = tag
        previous_schema_version = schema_version
    return {
        "generatedFor": target_tag,
        "currentSchemaVersion": schema_version_at_tag(repository, target_tag),
        "releases": releases,
    }


def render_release_notes(history: dict[str, Any]) -> str:
    current_release = history["releases"][-1]
    current_schema_version = history["currentSchemaVersion"]
    if current_release["release"] == history["generatedFor"]:
        changes = "; ".join(current_release["schemaChanges"])
        schema_change_summary = f"Schema changes introduced in this release: {changes}"
    else:
        schema_change_summary = "No database schema changes in this release."
    history_json = json.dumps(history, ensure_ascii=False, separators=(",", ":"))
    return (
        "\n\n#### Database schema compatibility\n\n"
        f"This release uses database schema **{current_schema_version}**. "
        f"{schema_change_summary}\n\n"
        "See the [database schema compatibility page]"
        "(https://bigtlb.github.io/healthcoach/database-schema-compatibility.html).\n\n"
        f"<!-- {SCHEMA_HISTORY_MARKER}\n{history_json}\n-->\n"
    )


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target-tag", required=True, help="Release tag to generate through")
    parser.add_argument("--repository", type=Path, default=Path.cwd())
    parser.add_argument("--output", type=Path, help="Write JSON to this file instead of stdout")
    parser.add_argument("--notes-file", type=Path, help="Append the release metadata to this notes file")
    arguments = parser.parse_args()

    history = generate_history(arguments.repository.resolve(), arguments.target_tag)
    serialized_history = json.dumps(history, ensure_ascii=False, indent=2) + "\n"
    if arguments.output:
        arguments.output.parent.mkdir(parents=True, exist_ok=True)
        arguments.output.write_text(serialized_history, encoding="utf-8")
    else:
        print(serialized_history, end="")

    if arguments.notes_file:
        with arguments.notes_file.open("a", encoding="utf-8") as notes:
            notes.write(render_release_notes(history))


if __name__ == "__main__":
    main()