"""
Splits openFDA label text into its separate points, one per line.

openFDA flattens each section of a label to one string. A list loses its line
breaks, and the short summary from the front of a prescription label is joined to
the full section, so a contraindication is often printed twice:

    Known sensitivity to amlodipine ( 4 ) Amlodipine besylate tablets are
    contraindicated in patients with known sensitivity to amlodipine.

This is medical text, so nothing is reworded. When it is unclear whether a point
ends, the text stays joined; when it is unclear whether a point is a repeat, both
stay. Works on the text as openFDA sent it: the capitals mark where points begin.
"""

import re
from typing import List, NamedTuple

# "( 4 , 5.1 )", "[ see Warnings (5.1) ]" and "( )" point to other parts of the leaflet.
_NUMBERS = r"\d+(?:\.\d+)*(?:\s*,\s*\d+(?:\.\d+)*)*"
_SEE = re.compile(r"\s*\[\s*see\b[^\]]*\]", re.IGNORECASE)
_REFERENCE = re.compile(rf"\s*\(\s*({_NUMBERS})?\s*\)")

# Follows a point of the summary, which refers to the section it summarises:
# 4 for contraindications, 1 for uses.
_SUMMARY_END = "\x01"
_OWN_SECTION = re.compile(r"(?<![\d.])[14](?![\d])")

# A lone "o" is a second-level bullet. Some labels type it in Cyrillic.
_BULLET = re.compile(
    "\\s*[\u2022\u2023\u2043\u25a0\u25aa\u25ab\u25cb\u25cf\u25e6\u25a1\u27a2\ue000-\uf8ff]\\s*"
    "|(?:^|(?<=\\s))[\u00b7\u043e](?=\\s)"
    "|(?<=\\s)o(?=\\s+[A-Z])"
)
_DASH_LIST = re.compile(r"(?:do not use|uses?)?[\s:]*-(?=[a-z])", re.IGNORECASE)
_DASH = re.compile(r"(?:^|(?<=\s))-(?=[a-z])")

_SUBSECTION = re.compile(r"(?<=\s)(?=[14]\.\d{1,2}\s+[A-Z][a-z]{2})")

# A sentence that only makes sense after the one before it stays with it.
_FOLLOWS_ON = (
    r"(?:This|These|Those|Such|It|They|In (?:these|such|addition)|Also|Likewise|Consult|See|Ask"
    r"|Your|If you (?:are not sure|do not know)|Severe, sometimes|Reactions|Hypersensitivity reactions"
    r"|Serious hypersensitivity reactions|Anaphyla\w+ (?:reactions )?ha(?:s|ve)|Angioedema has"
    r"|Deaths|Fatalities)\b"
)
_SENTENCE = re.compile(
    r"(?<=[a-z)\]]\.)(?<!\bspp\.)(?<!\bvs\.)(?<!\binc\.)(?<!\betc\.)(?<!\be\.g\.)(?<!\bi\.e\.)\s+"
    rf"(?=(?!{_FOLLOWS_ON})[A-Z])"
    rf"|(?<=\.\))\s+(?=(?!{_FOLLOWS_ON})[A-Z])"
    # A small letter after a full stop is the next item of a list.
    r"|(?:(?<=[a-z]{4}\.)|(?<=\)\.))(?<!approx\.)\s+(?=[a-z])"
)

# Words that are capitalised in the middle of a line only where a point begins, or
# in a title such as "Adult Patients", where the word before has a capital too.
_STARTS_A_POINT = re.compile(
    r"((?<![\w-])[a-z][\w'\u2019/-]*|\))\s+(?=(?:Known|History|Hypersensitivity|Concomitant|Concurrent|Coadministration"
    r"|Co-administration|Administration|Patients|Acute|Severe|Significant|These may be|Do not use)"
    r"\s+[a-z(])"
)
_LIST = re.compile(
    r"(?:(?<=\b(?:in|of))|(?<=\bfor)|(?<=\b(?:with|have))|(?<=\bpatients)|(?<=\bconditions)"
    r"|(?<=indicated)):\s+(?=[^\W\d])"
)

# Over-the-counter labels share fixed wording, all in small letters.
_OTC_POINT = re.compile(
    r"(?<=[a-z0-9)])\s+(?="
    r"with any other (?:drug|product) containing\b"
    r"|with other acid reducers\b"
    r"|right before or after heart surgery\b"
    r"|if you (?:have ever had an allergic reaction|are allergic to|have difficulty swallowing"
    r"|are now taking a prescription monoamine)\b"
    r"|for strains, sprains, bruises\b"
    r"|on more than \d+ body areas\b"
    r"|in the eyes, nose or mouth\b"
    r"|to make a child sleepy\b"
    r"|in a child who is taking a prescription monoamine\b"
    r"|as a substitute for sleep\b"
    r"|heartburn with lightheadedness\b"
    r"|chest pain or shoulder pain with\b"
    r"|frequent chest pain\b)"
)

# No point ends with one of these, so what follows still belongs to it.
_UNFINISHED = re.compile(
    r"(?:,|\bdo not use this (?:product|medicine|drug)"
    r"|\b(?:a|an|the|and|or|not|use|used|with|of|in|on|to|for|by|as|if|from|than|together|along|only"
    r"|when|who|are|is))$",
    re.IGNORECASE,
)
_DO_NOT_USE = re.compile(r"do not use\s*:?$", re.IGNORECASE)
_REPEATED_HEADING = re.compile(r"^\s*do not use[\s:]+(?=do not use\b)", re.IGNORECASE)


class _Point(NamedTuple):
    text: str
    is_summary: bool
    #: The line ending in a colon that this point is listed under.
    heading: str


def mark_references(text: str) -> str:
    """Takes out the references, leaving a line break where one ends a point."""

    def replace(match: "re.Match") -> str:
        numbers = match[1] if match.re is _REFERENCE else "0"
        is_summary = numbers is None or bool(_OWN_SECTION.search(numbers))
        ends_a_point = re.match(r"\s*\.?\s*(?:$|[^\w\s.,;:)]|o\s|[A-Z][a-z])", text_now[match.end():])
        if not ends_a_point:
            return ""
        return (_SUMMARY_END if is_summary else "") + "\n"

    for pattern in (_SEE, _REFERENCE):
        text_now = text
        text = pattern.sub(replace, text)
    # The full stop belongs to the point before the reference.
    text = re.sub(rf"\.?({_SUMMARY_END}?)\n\s*\.(?=\s|$)", r".\1\n", text)
    return re.sub(r"\s+([.,;])(?=\s|$)", r"\1", text).strip(" \n")


def points(text: str, generic_name: str) -> str:
    """:func:`mark_references`' text with one point per line, and no repeats."""
    text = _REPEATED_HEADING.sub("", text)
    if _DASH_LIST.match(text):
        text = _DASH.sub("\n", text)
    # "... of eplerenone Spironolactone tablets are contraindicated in ..."
    name = re.escape(generic_name.capitalize())
    text = re.sub(
        rf"(?<=[a-z)])\s+(?={name}\b(?:\s[\w-]+){{0,6}}?\s(?:is|are)\s(?:also\s)?(?:contra)?indicated\b)",
        "\n", text,
    )
    text = _LIST.sub(":\n", text)
    text = _STARTS_A_POINT.sub(r"\1\n", text)
    for pattern in (_BULLET, _SUBSECTION, _SENTENCE, _OTC_POINT):
        text = pattern.sub("\n", text)
    return "\n".join(_without_repeats(_lines(text), generic_name))


def _lines(text: str) -> List[_Point]:
    found: List[_Point] = []
    heading = ""
    for line in text.split("\n"):
        is_summary = _SUMMARY_END in line
        line = " ".join(line.replace(_SUMMARY_END, "").split())
        if not re.search(r"\w", line):
            # Punctuation that a reference left behind.
            if is_summary and found:
                found[-1] = found[-1]._replace(is_summary=True)
            continue
        if found and (_UNFINISHED.search(found[-1].text) or _DO_NOT_USE.match(found[-1].text)):
            before = found.pop()
            line = f"{before.text} {line}"
            heading = before.heading
        found.append(_Point(line, is_summary, heading))
        if line.endswith(":"):
            heading = line
    return found


def _same(text: str) -> str:
    return " ".join(text.lower().split()).rstrip(" .;,")


def _first_sentence(text: str) -> str:
    return re.split(r"(?<=[a-z)]\.)\s+(?=[A-Z])", text, maxsplit=1)[0]


def _without_repeats(found: List[_Point], generic_name: str) -> List[str]:
    """
    Drops a point that is the same as the one before it, and a point of the
    summary that the full text states word for word about the whole medicine.
    """
    # "Amlodipine besylate tablets are", but not "In children, amlodipine is".
    subject = rf"(?:{re.escape(generic_name.lower())}(?:(?!\b(?:and|with|in|for|when)\b)[\w\s-]){{0,60}}?" \
              r"\s(?:is|are)\s+(?:also\s+)?)?contraindicated"
    everyone = re.compile(rf"{subject}\s+(?:in|for)(?:\s+the)?(?:\s+following)?(?:\s+(?:patients|persons|conditions))?"
                          r"(?:\s+with)?\s*:")
    sentence = re.compile(rf"{subject}\s+in\s+((?:patients|persons)\s+(?:with\s+(?:an?\s+)?)?)(.+)")

    kept: List[_Point] = []
    for point in found:
        if not (kept and _same(kept[-1].text) == _same(point.text)):
            kept.append(point)

    def says(other: _Point, summary: str) -> bool:
        if other.heading and not everyone.fullmatch(_same(other.heading)):
            return False
        text = _same(_first_sentence(other.text))
        if text == summary:
            return True
        full = sentence.fullmatch(text)
        return bool(full) and summary in (
            full[2], full[1] + full[2], "contraindicated in " + full[1] + full[2],
        )

    for point in reversed(kept[:]):
        at = next(i for i, other in enumerate(kept) if other is point)
        follows_heading = at > 0 and kept[at - 1].text.endswith(":")
        if point.is_summary and not follows_heading and any(
            other is not point and says(other, _same(point.text)) for other in kept
        ):
            del kept[at]
    return [point.text for point in kept]
