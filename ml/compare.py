"""The label comparison of the dataset (3.4.2 AC-2.2).

A read field is right when it equals its truth under the comparison of the document check (3.3 AC-3.1): the
normalisation of ``SimilarityUtils.normalise`` in the backend (NFC, lower case, apostrophes folded, quotes dropped,
dashes folded, whitespace collapsed), and for the issuer also the recognised text or another form (nominative or
genitive) of the same known issuer from ``backend/src/main/resources/ocr/issuers.txt``.
"""

from __future__ import annotations

import re
import unicodedata
from pathlib import Path

ISSUER = "awardingOrganization"
ISSUER_LIST = Path(__file__).resolve().parent.parent / "backend" / "src" / "main" / "resources" / "ocr" / "issuers.txt"

_APOSTROPHES = re.compile("[‘’ʼ`']")
_QUOTES = re.compile("[«»“”„\"]")
_DASHES = re.compile("[‒–—]")
_SPACES = re.compile("[ \t\n\x0b\f\r]+")


def normalise(text: str | None) -> str:
    """Normalises a text as the backend does; an absent text gives the empty string."""
    if text is None:
        return ""
    folded = unicodedata.normalize("NFC", text).lower()
    folded = _DASHES.sub("-", _QUOTES.sub("", _APOSTROPHES.sub("'", folded)))
    return _SPACES.sub(" ", folded).strip()


def same(read: str | None, truth: str | None) -> bool:
    """Whether a read value equals a non-empty truth after normalisation."""
    value = normalise(truth)
    return bool(value) and value == normalise(read)


def issuer_forms(path: Path = ISSUER_LIST) -> dict[str, int]:
    """Maps every normalised form of a known issuer to the number of its line."""
    forms: dict[str, int] = {}
    lines = path.read_text(encoding="utf-8").splitlines()
    for number, line in enumerate(lines):
        entry = line.strip()
        if entry and not entry.startswith("#"):
            for form in entry.split("|", 1):
                forms.setdefault(normalise(form), number)
    return forms


def wrong(field: str, value: str | None, recognised: str | None, truth: str | None,
          forms: dict[str, int]) -> int:
    """The label of one read field: 0 when it equals the truth, 1 otherwise."""
    if same(value, truth):
        return 0
    if field != ISSUER:
        return 1
    if same(recognised, truth):
        return 0
    wanted = forms.get(normalise(truth))
    read = {forms.get(normalise(value)), forms.get(normalise(recognised))}
    return 0 if wanted is not None and wanted in read else 1
