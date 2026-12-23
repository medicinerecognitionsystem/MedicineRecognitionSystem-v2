"""
Words on a label that are not a medicine's name, and how to set them aside.

"Paracetamol Tablets IP 500 mg" names one ingredient; the rest is dosage form,
pharmacopoeia and strength. v1 compared the whole line with the name list, so the
extra words either hid the name or pulled in a neighbour with another strength
("ibuprofen 400mg" came back as "ibuprofen 200mg").
"""

from __future__ import annotations

import re
import unicodedata
from typing import List, Optional

DOSAGE_FORMS = frozenset("""
tablet tablets tab tabs caplet caplets capsule capsules cap caps syrup suspension
injection infusion cream ointment gel lotion drop drops solution powder sachet
sachets spray inhaler suppository suppositories granules elixir expectorant
comprime comprimes gelule gelules sirop creme pommade gouttes injectable sterile
eye ear nasal oral topical ophthalmic vial ampoule ampoules strip strips
""".split())

FILLERS = frozenset("""
ip bp usp ep ph eur np inn nf hydrochloride hcl dihydrochloride hydrobromide hbr
maleate sodium potassium calcium trihydrate dihydrate monohydrate hemihydrate
anhydrous hydrate besylate besilate mesylate tartrate bitartrate succinate
fumarate phosphate sulphate sulfate citrate acetate nitrate bromide chloride
propionate valerate stearate oxalate tromethamine magnesium proxetil axetil
medoxomil potassique sodique chlorhydrate dispersible effervescent chewable film
coated uncoated enteric gastro resistant sustained extended prolonged modified
delayed release sr er xr cr mr dt md od ds forte plus paediatric pediatric
infant children adult for use only each contains containing composition equivalent
to and with of the as in eq per base strength pellets excipients qs q s
de et la le pour contient
""".split())

_STRENGTH = re.compile(
    r"(?<![0-9.])(\d+(?:[.,]\d+)?)\s*(mg|mcg|ug|g|gm|iu|ml|%)"
    r"(?:\s*/\s*(\d*(?:[.,]\d+)?)\s*(ml|g|gm))?(?![a-z])"
)
_DOSE_UNITS = {"mg", "mcg", "ug", "g", "gm", "iu", "%"}
_WORD = re.compile(r"[a-z0-9]+(?:-[a-z0-9]+)*")


def normalised(text: str) -> str:
    """Lowercase, without accents or trademark signs, micro signs as "u"."""
    text = text.replace("µ", "u").replace("μ", "u")
    decomposed = unicodedata.normalize("NFKD", re.sub("[®™©]", " ", text))
    return "".join(c for c in decomposed if not unicodedata.combining(c)).lower()


def strength_in(text: str) -> Optional[str]:
    """The one strength a piece of text gives, or None for none or several."""
    found: List[str] = []
    for amount, unit, per, per_unit in _STRENGTH.findall(normalised(text)):
        if unit not in _DOSE_UNITS:
            continue  # "60 ml" is the size of the bottle
        unit = {"ug": "mcg", "gm": "g", "iu": "IU"}.get(unit, unit)
        strength = f"{amount.replace(',', '.')} {unit}".replace(" %", "%")
        if per_unit:
            strength += f"/{per + ' ' if per else ''}{per_unit}"
        if strength not in found:
            found.append(strength)
    return found[0] if len(found) == 1 else None


def is_filler(word: str) -> bool:
    return word in FILLERS or word in DOSAGE_FORMS or word.isdigit() or len(word) < 2


def words_in(text: str) -> List[str]:
    """The words of a line, with strengths removed."""
    return _WORD.findall(_STRENGTH.sub(" ", normalised(text)))
