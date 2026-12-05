"""Names and the report writer shared by the dataset, labelling and study scripts of Feature 3.4."""

from __future__ import annotations

import re
from pathlib import Path

FIELDS = ("titleUk", "awardingOrganization", "awardDate")
PERSON = re.compile(r"P\d+")


def replace_section(report: Path, heading: str, section: str) -> None:
    """Replaces the section under ``heading`` of ``report`` with ``section``, or appends it."""
    text = report.read_text(encoding="utf-8") if report.is_file() else ""
    if heading in text:
        head, _, tail = text.partition(heading)
        rest = tail.split("\n## ", 1)
        text = head + section + ("\n## " + rest[1] if len(rest) > 1 else "")
    else:
        text = text.rstrip("\n") + "\n\n" + section
    report.write_text(text, encoding="utf-8")
