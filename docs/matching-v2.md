# How v2 finds the medicine

`utils/helper/medicine_matcher.py`, with the word rules in `src/label_words.py`.
v1's matcher ([matching.md](matching.md)) is kept only so the benchmark can compare
them. Both use the project's own Levenshtein.

## What went wrong in v1

v1 compared each whole line with 22,261 US product names at a 75% threshold.

| On the packet | v1 answered |
|---|---|
| Ibuprofen 400mg | ibuprofen **200mg** |
| Paracetamol Tablets | nothing |
| Levocetirizine | nothing |

The first is why raising the threshold does not fix v1: one digit out of 15
characters is a 93% match.

## What v2 does

1. **Sets the extra words aside.** Strength, dosage form and marks such as "IP" are
   removed. The strength is not reported, because it was sometimes misread.
2. **Compares ingredient names only**, about 1,900 of them in the international spelling, such as paracetamol.
   Spellings of one medicine (amoxycillin, amoxicillin) count as one.
3. **Accepts 85% or more**, and names under six letters only when exact.
4. **Says when it is unsure.** If a second medicine is within 8 points, the answer
   is "Could be X or Y. Check the packet".
5. **Ignores inactive ingredients**, such as titanium dioxide and iron oxide, which
   colour the tablet.

## Why 85%

See the sweep in [../benchmark/results.md](../benchmark/results.md). At 70 to 75%
wrong medicines rise sharply; at 90% real names with one misread letter are lost.
Look-alike names set the limit too: omeprazole and esomeprazole are 83% alike,
and so are prednisone and prednisolone.

The 8-point margin changed nothing at 85% for either engine's text. It is there for
names that fall between two medicines: "Oxfloxacin" is close to both ofloxacin and
moxifloxacin, so v2 asks.

## Why there are only a few brands

Lists of 150,000 Indian and Bangladeshi brands were tried and dropped. On the
tuning photos they gave two more right answers and one wrong medicine. The same
brand can hold different medicines: the list has Flexon as ibuprofen with
paracetamol, while a Flexon 650 strip in the photos is paracetamol alone.

`MRS/database/brands_nepal.csv` holds the few that could be checked. Add a brand
only after reading its packet. A brand must match exactly, and is used only when
no ingredient could be read.

## Known limits

- A misread letter can turn one real name into another. No threshold catches that.
- When some medicines on a packet are clear and another is doubtful, only the clear
  ones are reported.
- A medicine missing from the list is not found. Add it to `ingredients_extra.txt`.
- Only Latin letters are read.
