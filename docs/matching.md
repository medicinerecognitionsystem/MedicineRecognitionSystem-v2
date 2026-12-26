# How matching is made fast

*This describes v1's matching, kept for the comparison. For v2's, see
[matching-v2.md](matching-v2.md).*

For each piece of text on the packet, the program looks for the closest name in a long list. Computing the edit distance to every name
is too slow, so three quick checks first rule out names that cannot win. They never rule out a name that could have won, and the
tests check this.

For `ibuprofn` against 13,003 names:

| Check | Names left | Cost per name |
|------|-----------|--------------------|
| None | 13,003 | |
| 1. Length | 3,794 | none (names are grouped by length) |
| 2. Best score so far | 2,587 | about 2 operations |
| 3. Letter count | **2** | about 26 operations |
| Edit distance | 2 | about 96 operations |

1. **Length.** Names much shorter or longer than the text cannot reach the threshold. At 75, a name must be between about 0.75 and 1.33
   times as long.
2. **Best score so far.** Once a good match is found, a name must be able to beat it.
3. **Letter count.** This compares how often each letter occurs:

```
ibuprofn   ->  {i:1, b:1, u:1, p:1, r:1, o:1, f:1, n:1}
ibuprofen  ->  {i:1, b:1, u:1, p:1, r:1, o:1, f:1, e:1, n:1}
total difference D = 1
```

   One edit changes at most two letter counts, so at least half of the difference, rounded up, is needed in edits. If that is already
   too many, the name is skipped.

The letter count made the matching step 7.3 times faster in Python:

```
13,003 names, threshold 75, averaged over 6 queries
  length band + score ceiling      156.2 ms/lookup   -> matching stage ~1.56 s
  + character-count prefilter       21.5 ms/lookup   -> matching stage ~0.22 s
```

The same three checks were later moved to C, which made matching about 500 times faster again. See
[Moving the whole search into C](levenshtein.md#moving-the-whole-search-into-c). A whole scan hardly changed, because reading the text
takes at least 95% of the time.

**Rounding.** A name exactly at the threshold can score `30.000000000000004` instead of `30`. The checks allow for this with a margin
of `1e-9`, so such names still get a full comparison.

**What did not work.** A BK-tree, an index made for edit distances, was 10 times slower than the letter count (207 ms against 19.5 ms
per search). It works well for one or two edits, but a 75% threshold on a 12-letter name allows about three.

# Regional names

Packets in Nepal, India and the UK use international names (INN). The FDA list and openFDA use US names (USAN), which can be completely
different:

| International (INN) | US (USAN) | Score |
|------------------|-----------|-------------------|
| paracetamol | acetaminophen | **31** |
| adrenaline | epinephrine | **36** |
| salbutamol | albuterol | 70 |
| lignocaine | lidocaine | 84 |

Comparing letters cannot solve this, so `src/synonym_resolver.py` translates the names. It is needed in two places:

1. **In the name list.** `python tools/expand_name_list.py` adds the international names. Without them, `paracetamol` is not found at
   all.
2. **Before asking openFDA.** The program asks for `acetaminophen` and shows the answer as `paracetamol`, the name on the packet.

It looks for the US name in this order:

1. `INN_TO_USAN`, a short list in the code, which also works offline.
2. The SQLite cache of names looked up before.
3. RxNorm, a free service of the US National Library of Medicine, through its [RxNav API](https://rxnav.nlm.nih.gov/).

If none of them has the name, it is used as it is, so a failed lookup never stops a scan.

RxNorm does not know South Asian brand names. A box that says only "Sitamol" is not recognised unless the name is added to
`INN_TO_USAN`.
