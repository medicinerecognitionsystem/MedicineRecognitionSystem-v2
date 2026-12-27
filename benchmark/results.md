# EasyOCR and RapidOCR compared

Both engines read the same 143 photos of packets with English names, and the text of both went through the same matcher. Neither
the photos nor their text had been seen when the matcher was written.

Claude, an AI model, read the correct answers from the photos, and Manish Majhi then checked all 143 by
comparing each photo with the saved answer.

Measured on 2026-12-22 on a laptop processor (Intel Core i5-10210U, 4 cores, 20 GB of
memory, no graphics card used).

| | EasyOCR 1.7.2 | EasyOCR + rotation | RapidOCR 3.10 (PP-OCRv6 small) |
|---|---:|---:|---:|
| **Every medicine right**, of 143 photos | 101 (71%) | 108 (76%) | **136 (95%)** |
| Likely range (95% confidence) | 63 to 77% | 68 to 82% | 90 to 98% |
| Wrong medicine named | 0 | 0 | 0 |
| **Ingredient names read letter for letter**, of 164 | 103 (63%) | 117 (71%) | **150 (91%)** |
| **Brand names read letter for letter**, of 124 | 91 (73%) | 90 (73%) | **118 (95%)** |
| Seconds, small web photos (about 500 pixels) | 1.7 | 4.0 * | **1.0** |
| Seconds, large phone photos (up to 2000 pixels) | 11.5 | 41.5 * | **2.8** |
| Most memory, small and large photos | 1.1 and 4.5 GB | not measured | **0.3 and 0.5 GB** |
| Model files | 98 MB | 98 MB | **32 MB** |

**RapidOCR reads more, and faster.** Of the 143 photos, it was right 36 times when EasyOCR
was not, and EasyOCR once when RapidOCR was not. This is very unlikely to be chance
(sign test, p < 0.00001). Against EasyOCR with rotation it is 29 to 1.

"Letter for letter" uses no matcher: the name is in the engine's text or it is not.
"EasyOCR + rotation" also tries text turned by 90, 180 and 270 degrees, which v1 did
not. Seconds are medians for OCR alone, on eight photos with one engine running at a
time (`speed.py`). Those marked * come from the whole accuracy run instead.

## The kind of photo matters

| Every medicine right | EasyOCR | EasyOCR + rotation | RapidOCR |
|---|---:|---:|---:|
| `english`: 118 web photos, mostly clean and upright | 94 (80%) | 90 (76%) | 112 (95%) |
| `test`: 25 phone photos of strips and boxes, many sideways | 7 (28%) | 18 (72%) | 24 (96%) |

On clean, upright photos EasyOCR is a fair choice. On photos taken by hand it falls
to 28%, mostly because the text is sideways: rotation brings back 11 of the 18 it
missed. On upright photos rotation costs time and slightly lowers the score.
RapidOCR gave about the same result on both.

## The whole of v1 and v2

v1 is EasyOCR with v1's matcher. v2 is RapidOCR with v2's.

| | v1 | v2 |
|---|---:|---:|
| Every medicine right, of 143 | 51 (36%) | 136 (95%) |
| Wrong medicine named | 3 | 0 |

Both changes matter. A new matcher alone takes EasyOCR from 51 to 101. RapidOCR with
v1's matcher gets only 65, and names a wrong medicine 7 times.

### english

| | photos | right | partial | wrong | unsure | nothing |
|---|---:|---:|---:|---:|---:|---:|
| EasyOCR + rotation, v1 matcher | 118 | 46 (39%) | 2 (2%) | 3 (3%) | 0 (0%) | 67 (57%) |
| EasyOCR + rotation, v2 matcher | 118 | 90 (76%) | 4 (3%) | 0 (0%) | 0 (0%) | 24 (20%) |
| EasyOCR, v1 matcher | 118 | 48 (41%) | 0 (0%) | 3 (3%) | 0 (0%) | 67 (57%) |
| EasyOCR, v2 matcher | 118 | 94 (80%) | 1 (1%) | 0 (0%) | 0 (0%) | 23 (19%) |
| RapidOCR, v1 matcher | 118 | 53 (45%) | 1 (1%) | 5 (4%) | 0 (0%) | 59 (50%) |
| RapidOCR, v2 matcher | 118 | 112 (95%) | 1 (1%) | 0 (0%) | 0 (0%) | 5 (4%) |

### test

| | photos | right | partial | wrong | unsure | nothing |
|---|---:|---:|---:|---:|---:|---:|
| EasyOCR + rotation, v1 matcher | 25 | 10 (40%) | 2 (8%) | 6 (24%) | 0 (0%) | 7 (28%) |
| EasyOCR + rotation, v2 matcher | 25 | 18 (72%) | 3 (12%) | 0 (0%) | 0 (0%) | 4 (16%) |
| EasyOCR, v1 matcher | 25 | 3 (12%) | 0 (0%) | 0 (0%) | 0 (0%) | 22 (88%) |
| EasyOCR, v2 matcher | 25 | 7 (28%) | 0 (0%) | 0 (0%) | 0 (0%) | 18 (72%) |
| RapidOCR, v1 matcher | 25 | 12 (48%) | 4 (16%) | 2 (8%) | 0 (0%) | 7 (28%) |
| RapidOCR, v2 matcher | 25 | 24 (96%) | 0 (0%) | 0 (0%) | 0 (0%) | 1 (4%) |

"Partial" is some of the medicines and nothing wrong. "Unsure" is the answer "could be
X or Y".

### Photos with no readable name

On 38 photos, mostly the pill side of a strip, neither engine led to a false name.
(EasyOCR with rotation was not run on them.)

## A misread strength

RapidOCR read "Warfarin 2 mg" as "2 g". The medicine was right and the strength was
wrong by a thousand times, and nothing in the result showed it. Over the 143 photos,
where the medicine was right and one strength is printed, RapidOCR led to 36 right
strengths, this wrong one, and 51 not given. EasyOCR led to 18 right, none wrong and 48
not given. Always read the strength from the packet.

## The match threshold

Set on 148 other photos with RapidOCR's text, before the photos above were scored.
"Unsure when close" adds the "could be X or Y" answer.

| | photos | right | partial | wrong | unsure | nothing |
|---|---:|---:|---:|---:|---:|---:|
| 70% | 148 | 121 (82%) | 3 (2%) | 17 (11%) | 0 (0%) | 7 (5%) |
| 70%, unsure when close | 148 | 124 (84%) | 3 (2%) | 14 (9%) | 0 (0%) | 7 (5%) |
| 75% | 148 | 129 (87%) | 3 (2%) | 7 (5%) | 0 (0%) | 9 (6%) |
| 75%, unsure when close | 148 | 131 (89%) | 3 (2%) | 5 (3%) | 0 (0%) | 9 (6%) |
| 80% | 148 | 135 (91%) | 2 (1%) | 1 (1%) | 0 (0%) | 10 (7%) |
| 80%, unsure when close | 148 | 135 (91%) | 2 (1%) | 1 (1%) | 0 (0%) | 10 (7%) |
| 85% | 148 | 135 (91%) | 2 (1%) | 1 (1%) | 0 (0%) | 10 (7%) |
| 85%, unsure when close | 148 | 135 (91%) | 2 (1%) | 1 (1%) | 0 (0%) | 10 (7%) |
| 90% | 148 | 131 (89%) | 4 (3%) | 1 (1%) | 0 (0%) | 12 (8%) |
| 90%, unsure when close | 148 | 131 (89%) | 4 (3%) | 1 (1%) | 0 (0%) | 12 (8%) |
| 95% | 148 | 123 (83%) | 5 (3%) | 1 (1%) | 0 (0%) | 19 (13%) |
| 95%, unsure when close | 148 | 123 (83%) | 5 (3%) | 1 (1%) | 0 (0%) | 19 (13%) |

85% has the fewest wrong names without losing right ones.

## Tuning photos, not a fair measure

The matcher was adjusted while looking at these. They are here for completeness.
EasyOCR was not run on `foreign`.

### foil

| | photos | right | partial | wrong | unsure | nothing |
|---|---:|---:|---:|---:|---:|---:|
| EasyOCR, v1 matcher | 38 | 4 (11%) | 2 (5%) | 1 (3%) | 0 (0%) | 31 (82%) |
| EasyOCR, v2 matcher | 38 | 9 (24%) | 2 (5%) | 0 (0%) | 0 (0%) | 27 (71%) |
| RapidOCR, v1 matcher | 38 | 9 (24%) | 9 (24%) | 8 (21%) | 0 (0%) | 12 (32%) |
| RapidOCR, v2 matcher | 38 | 36 (95%) | 1 (3%) | 0 (0%) | 0 (0%) | 1 (3%) |

### pack

| | photos | right | partial | wrong | unsure | nothing |
|---|---:|---:|---:|---:|---:|---:|
| EasyOCR, v1 matcher | 30 | 9 (30%) | 0 (0%) | 4 (13%) | 0 (0%) | 17 (57%) |
| EasyOCR, v2 matcher | 30 | 22 (73%) | 0 (0%) | 0 (0%) | 0 (0%) | 8 (27%) |
| RapidOCR, v1 matcher | 30 | 14 (47%) | 0 (0%) | 2 (7%) | 0 (0%) | 14 (47%) |
| RapidOCR, v2 matcher | 30 | 29 (97%) | 1 (3%) | 0 (0%) | 0 (0%) | 0 (0%) |

### foreign

| | photos | right | partial | wrong | unsure | nothing |
|---|---:|---:|---:|---:|---:|---:|
| RapidOCR, v1 matcher | 38 | 16 (42%) | 1 (3%) | 0 (0%) | 0 (0%) | 21 (55%) |
| RapidOCR, v2 matcher | 38 | 32 (84%) | 0 (0%) | 0 (0%) | 0 (0%) | 6 (16%) |

## Limits

- **The matcher was tuned on RapidOCR's text**, which may favour RapidOCR a little. The
  letter-for-letter rows use no matcher and show the same gap.
- **Some photos are related.** Many generics have two photos, sometimes of the same
  product, so 143 photos are worth somewhat fewer independent ones.
- **Mostly Indian packets.** The `english` photos come from the same collection as the
  `pack` tuning photos, and `test` from the same as `foil`, so they are alike in style.
- **Two details were settled after seeing results.** A salt ("fluticasone furoate") and a
  spelling (sulphate, sulfate) of the right medicine count as right, for both engines. An
  alias for dapagliflozin was added to the matcher.
- Each engine ran with its default settings and models. Neither was trained on packets.
