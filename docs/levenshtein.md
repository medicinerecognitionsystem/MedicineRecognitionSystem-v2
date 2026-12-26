# The edit distance code

The edit distance (Levenshtein distance) counts how many letters must be added, removed or changed to turn one word into another.
The program uses it to match misread text to medicine names. We wrote it ourselves, in Python and in C, instead of using `thefuzz`.

## Three approaches

The project required three versions. The tests check that they give the same results.

| Function | Approach | Time | Space |
|----------|----------|------|-------|
| `levenshtein_distance_recursive` | Plain recursion | O(3^n) | O(n) stack |
| `levenshtein_distance_memoized` | Recursion that remembers its results | O(mn) | O(mn) |
| `levenshtein_distance` | **Table filled row by row, keeping two rows** | O(mn) | O(min(m, n)) |

Measured in Python with `python benchmark_levenshtein.py`:

```
Input size            Approach                       ms/call    peak KiB
------------------------------------------------------------------------
Short  (< 10 chars)   Iterative (2-row DP)            0.0113         0.5
                      Memoized (top-down DP)          0.0586       202.8
                      Recursive (naive)               3.3805         0.6
Medium (10-50 chars)  Iterative (2-row DP)            0.7131         1.1
                      Memoized (top-down DP)          1.4317       662.5
                      Recursive (naive)              skipped   (exponential)
Long   (> 50 chars)   Iterative (2-row DP)           15.3028         3.3
                      Memoized (top-down DP)         60.4707      6619.6
                      Recursive (naive)              skipped   (exponential)
```

- **Plain recursion** solves the same small problems again and again. At 8 characters it is already 299 times slower than the row by
  row version, and after about 12 it is unusable, also in C.
- **Remembering the results** fixes the time, but at 120 characters it uses about 2,000 times the memory.
- **Row by row** is the fastest and uses the least memory, so the program uses this one.

The benchmark's memory column does not work for C, because `tracemalloc` only sees Python's memory.

## Different scores from `thefuzz`

`thefuzz.fuzz.ratio` counts a changed letter as two edits (one removed, one added). Ours counts it as one. The scores differ when
letters are missing or added, and ours are then lower:

```
ibuprofen / ibuprofn         ->  levenshtein 88.9,  indel 94.1
acetaminophen / acetaminphn  ->  levenshtein 84.6,  indel 91.7
```

The old score is still in the code as `indel_ratio`, only for the tests.

## Why the threshold is 75

OCR often misses letters, so keeping `thefuzz`'s threshold of 85 with the new score would have lost real matches. On real names with
simulated reading mistakes:

| Configuration | Real names found | Wrong matches |
|---|---|---|
| `thefuzz` score, 85 | 80.2% | 0% |
| Our score, 85 | 72.7% | 0% |
| **Our score, 75 (used in v1)** | **95.3%** | 0% |

A lower threshold would start to mix up medicines with similar names:

```
ofloxacin  / levofloxacin   75.0    <- excluded, comparison is strictly greater
omeprazole / esomeprazole   83.3
prednisone / prednisolone   83.3
```

The threshold alone does not separate the pairs at 83. When the name is read correctly it scores 100, so the right one wins.

# The C code

`src/clevenshtein/levenshtein.c` has the same three approaches and the same scoring. It is compiled during setup and loaded with
`ctypes`. `src/Levenshtein.py` chooses between C and Python:

```
src/Levenshtein.py                 facade, chooses a backend
    ├── src/_levenshtein_native.py  ctypes → liblevenshtein-<platform>.so/.dll
    └── src/_levenshtein_python.py  pure Python, reference and fallback
```

## Building

`src/clevenshtein/build.py` looks for `cl`, `cc`, `gcc` and `clang`. If there is none, the program uses Python and still works, only
slower. The build runs during setup, when `main.py` starts, and when the module is first imported, but only if the library is
missing or out of date.

```bash
python -m src.clevenshtein.build           # build if out of date
python -m src.clevenshtein.build --force   # rebuild
python -m src.clevenshtein.build --clean   # remove the artefact
```

The library's name includes the system and the processor, so a library for another computer is never loaded. It also has a version
number, and if that does not match, Python is used.

We chose a plain shared library because it needs only one compiler command and works with any Python version. A Python extension
would be slightly faster per call, but must be built for one version of Python.

## Passing text to C

The C functions take Unicode code points, not bytes. In UTF-8, `café` and `cafe` differ by two bytes but only one letter, so
comparing bytes would give wrong scores.

How the text is passed made a big difference. With `ctypes.cast` on every call, C was slower than Python on short names:

```
ratio(a, b, cutoff=75), 9-character names
  POINTER(c_uint32) + cast per call :  2.86 us
  c_char_p, bytes passed straight   :  0.89 us   -> 3.2x
```

The converted text is also cached, because each name is compared many times.

## How much faster C is

```
Input size               Python ms        C ms    speed-up
Short  (< 10 chars)         0.0122      0.0049        2.5x
Medium (10-50 chars)        0.7746      0.0098       79.1x
Long   (> 50 chars)        15.1149      0.0239      632.7x

ratio(a, b, score_cutoff=75) on real drug names
  Python   7.78 us/call
  C        1.23 us/call                              6.3x
```

The gain grows with length, because calling C has a fixed cost.

## Moving the whole search into C

A faster distance function did not make the search faster:

```
DrugMatcher.lookup, 13,003 synthetic names, threshold 75
  python loop + python kernel      25.17 ms/lookup
  python loop + C kernel           28.02 ms/lookup     <- no better
  C loop + C kernel                 0.05 ms/lookup     <- ~500x
```

Almost all names are ruled out by quick checks before the distance is computed (see
[How matching is made fast](matching.md#how-matching-is-made-fast)). For one query, 4,250 names went through the checks and only 18
needed the distance. The time was in the Python loop, so we moved the whole loop into C. The Python code now makes one call per
search.

The benchmark shows how much comes from the checks and how much from C:

```
lookup() over 9,680 names, threshold 75
  Python, exhaustive (no gates)     240.22 ms/lookup
  Python, gated (DrugMatcher path)   29.21 ms/lookup      8x
  C batch scan, 1 thread              0.042 ms/lookup    688x
```

These lists are made up, at about the size of the real one. If the C library is missing or fails, the Python loop is used, and the
tests check that both give the same name.

## Threads

The C search can use several threads, and the results are the same with 1, 2, 4 and 8. It normally uses one, because starting a thread
takes about 45 µs and a whole search about 50 µs:

```
~10,000 names, one CPU available
  1 thread      0.042 ms/lookup
  2 threads     0.055 ms
  4 threads     0.106 ms
```

More threads are only used from 40,000 candidates, with at least 20,000 each. We measured this on a computer with one processor core,
so the best limits may be lower on others. `thread_count` sets the number yourself.

## What it gained

The matching step became about 500 times faster, nearly all of it from moving the loop. A whole scan hardly changed, because reading the
text takes at least 95% of the time.
