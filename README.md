# Medicine Recognition System

Photograph a medicine packet; get back what the medicine is for and who should
avoid it.

A FastAPI backend runs OCR over the image, matches the text against a list of
ingredient names as printed on English-language packets, using a custom Levenshtein
implementation, and looks the result up in the openFDA label database. Two front
ends talk to it: the web page in `static/`, and **SwetSandhya**, the phone app in
`swetsandhya/`, written natively for Android (Kotlin) and iOS (Swift).

This is v2. It is also a comparison of two OCR engines for this job, EasyOCR (used by
v1) and RapidOCR (used by v2): the results are in [benchmark/results.md](benchmark/results.md).

On 143 photos of packets with English names, unseen while the matcher was written:

| | EasyOCR | RapidOCR |
| --- | ---: | ---: |
| Every medicine right, same matcher | 101 (71%) | **136 (95%)** |
| Ingredient names read letter for letter | 63% | **91%** |
| Brand names read letter for letter | 73% | **95%** |
| Seconds for a small photo, a large photo | 1.7, 11.5 | **1.0, 2.8** |
| Memory, at most | 4.5 GB | **0.5 GB** |

The versions differ in more than the engine:

| | v0 (Django) | v1 (FastAPI) | v2 (this) |
| --- | --- | --- | --- |
| OCR | EasyOCR | EasyOCR | RapidOCR; EasyOCR can be chosen |
| Names searched | US products | US products | Ingredients, international spelling |
| Match threshold | 85% | 75% | 85%, and "could be X or Y" when two are close |
| Says when a name was not read clearly | No | No | Yes, when read aloud |
| openFDA unreachable | "No medicine found" | The medicine, and "No label details" | The medicine, and "Can't reach the label service" |
| Phone apps | MedRec (Java) | MedRec (Java) | SwetSandhya (Kotlin, Swift) |

---

## Read this before using it on a real medicine

**This tells you what a medicine probably is. It does not tell you what to
take.** Every step in the chain can be wrong, and none of them announces it:

- **OCR misreads packaging.** Foil, curved surfaces, small print and glare all
  produce wrong characters.
- **The matcher is fuzzy by design.** It finds the closest name above a
  similarity threshold. "Closest" is not "correct", and drug names are full of
  near-neighbours — a wrong match between two real drugs is the dangerous
  failure, and it looks exactly like a right one.
- **The label may not be the one in your hand.** openFDA describes US products.
  The same generic name is sold elsewhere in different strengths and
  combinations.

So: **always verify against the packaging before acting on anything this
returns.** It is a reading aid, not a source of medical advice, and it is not a
substitute for a pharmacist.

The strength is not shown, because it was sometimes misread. Read it from the
packet. When the result is read aloud, it says if a name was not read clearly.
Without that caution a name can still be wrong: a clearly printed name may not
be the medicine in the packet.

---

## Requirements

- **Python 3.12 – 3.14.** Developed against 3.12.
- A **C compiler** (`cl`, `gcc` or `clang`), optional. Setup compiles
  `src/clevenshtein/levenshtein.c` if one is present and falls back to pure
  Python if not.
- An internet connection, for the openFDA API.
- Only to build the mobile apps: **JDK 17 and the Android SDK** for Android, a
  **Mac with Xcode 16+** for iOS. See
  [swetsandhya/README.md](swetsandhya/README.md).

---

## Getting it running

From the project folder:

```bash
setup.bat          # Windows
./setup.sh         # Linux / macOS

python main.py     # then open http://localhost:8000
```

Manually, on any platform:

```bash
python -m venv .venv
source .venv/bin/activate            # Windows: .venv\Scripts\activate
pip install -r requirements.txt
python -m src.clevenshtein.build     # compile the C kernel; optional
python main.py
```

The compile step is optional; `main.py` also attempts it at startup, and the
pure-Python implementation is used if no compiler is found. To see which is
live:

```bash
python -c "from src.Levenshtein import backend_report; print(backend_report())"
```

### Data files

| Path | What it is | How to get it |
|---|---|---|
| `MRS/database/ingredients.txt` | The names the matcher searches | In the repository. Rebuild with `python tools/build_vocabulary.py` |
| `MRS/database/ingredients_extra.txt`, `brands_nepal.csv` | Additions kept by hand | In the repository |
| `MRS/database/ndc_generic-names.txt`, `MRS/model/*.pth` | v1's name list and EasyOCR's models, only for the comparison | In the repository |
| `logs/application.log` | Application log | Created on first run |

RapidOCR brings its own models, so nothing else is downloaded. The first scan
loads them.

### Choosing the OCR engine

Set `MRS_OCR_ENGINE` to `rapidocr` (the default) or `easyocr`. EasyOCR needs extra setup:
see [docs/ocr-engines.md](docs/ocr-engines.md).

---

## How it fits together

```
POST /api/upload  (routes/api.py)
      |
      |  validate: extension, signature, size          utils/helper/uploads.py
      |  store under a generated name
      v
  OCR, cached by image digest and engine               utils/image_processor.py
      |  the engines                                    utils/ocr_engines.py
      |
      v
  find the ingredient names                            utils/helper/medicine_matcher.py
      |  custom Levenshtein, C kernel or pure Python    src/Levenshtein.py
      |  regional names resolved to their INN           src/synonym_resolver.py
      v
  look up the label                                    utils/helper/fda_client.py
      |  minimal urllib-based client                    src/http_client.py
      v
  JSON: genericName, purpose, do_not_use, medicines    docs/api.md
```

Three dependencies were deliberately removed and reimplemented: the fuzzy
matcher (`thefuzz`), the ORM (`SQLAlchemy`) and the HTTP client (`requests`).
The reasoning, the measurements and the trade-offs are in:

- **[docs/levenshtein.md](docs/levenshtein.md)** — the three implementations,
  the compiled kernel, why ctypes rather than a CPython extension, benchmarks,
  and why threading is off by default.
- **[docs/matching-v2.md](docs/matching-v2.md)** — how v2 decides which medicine it is.
- **[docs/matching.md](docs/matching.md)** — v1's matcher: how the scan is made fast, what was
  measured and rejected, and the synonym resolver for regional drug names.
- **[docs/internals.md](docs/internals.md)** — the database layer, the HTTP
  client, and the custom-implementation rationale.

---

## Layout

```
main.py                  Application entry point
routes/                  HTTP endpoints
utils/                   Image processing and the drug pipeline
  helper/uploads.py      Upload validation and safe naming
src/                     Levenshtein, the C kernel, the HTTP client, synonyms
models/                  The medicine database
dataset/                 The benchmark photos' labels and sources
benchmark/               The OCR comparison and its results
tools/                   One-off and maintenance scripts
tests/                   The test suite
docs/                    Design notes
static/                  The web page, RxIntel
swetsandhya/             The native mobile apps: android/ and ios/
MRS/                     Runtime data: models, media, cache, temp, database
```

---

## Testing

```bash
pytest                        # everything
pytest tests/test_uploads.py  # one file
```

No OCR engine is loaded: each test injects a fake, so the suite runs in seconds
without a model or a network.

The page has its own tests, for how label text is shown and spoken. They need
Node 22 or later and nothing else:

```bash
node --test tests/label.test.mjs
```

Two areas are worth knowing about before you change them.

**The upload tests are the security boundary.** `tests/test_uploads.py` covers
the rules and `tests/test_upload_endpoint.py` proves the endpoint applies them.
Eight of those endpoint tests fail against the pre-2026-09-05 handler, which is
the point of them.

**The Levenshtein tests run twice.** Once against the C kernel and once against
the pure-Python implementation, because the whole argument for the kernel is
that it is indistinguishable except in speed.

---

## Security notes

**The stored filename never comes from the request.** `photo.filename` is chosen
by the caller, and joining it onto a directory does not confine it: a relative
name walks up, and `pathlib` discards the base entirely when the right-hand side
is absolute, so `Path("MRS/temp") / "C:/inetpub/wwwroot/x.png"` *is* that
absolute path. Uploads are validated and then stored under a generated name.
See `utils/helper/uploads.py`.

**Uploads are checked on two axes.** The extension must be on the allowlist and
the file's leading bytes must identify it as that format. Either check alone is
bypassable in one direction.

**The OCR cache is data, not code.** It holds JSON. It previously held `repr()`
of the OCR result and was read back with `eval()`, so anything able to write
into `MRS/cache/` could run code in the server process — and the upload path
above was exactly such a way. `tools/convert_ocr_cache.py` converts files in the
old format; run it once if you have a cache predating this change.

---

## Known gaps

- **A doubtful second medicine is not mentioned** when another one was clear.
- **The benchmark photos are mostly Indian packets.** See
  [dataset/README.md](dataset/README.md).
- **No rate limiting.** OCR is expensive and the endpoint is unauthenticated.
- **`FDAClient._replace_generic_name` has branches that cannot run.**
  `_parse_response` lowercases its values first, so only the lowercase case
  fires. The others are documented as deliberate defensive code; they are
  untested by construction.

### Behavioural changes made previously, kept here for the record

- `identify_drugs` de-duplicates by default; packaging repeats the drug name and
  the response used to read "Ibuprofen, Ibuprofen". Pass `deduplicate=False` for
  the old behaviour.
- `MedicineDatabase` no longer leaks its database session. It called
  `next(self.get_db())`, starting a generator it never finished, so
  `finally: db.close()` ran whenever that generator was collected. SQLAlchemy
  tolerated it; raw `sqlite3` did not.
- Saving a medicine is one atomic statement.
- Regional drug names are handled by `SynonymResolver` rather than an
  `if generic_name.lower() == "paracetamol"` in `FDAClient`.
- `setup.bat` no longer regenerates the package `__init__.py` files. It used to
  overwrite them on every run with a version importing a module that does not
  exist, so a fresh clone could not start and the failure looked like a broken
  checkout.
- The openFDA URL percent-encodes the drug name. `requests` did that silently;
  `urllib` does not, so multi-word names produced a malformed URL.

---

## License

Free for personal, non-commercial use. You may use, study and modify this
software for yourself, but you may not use it commercially, and you may not
share or publish it, in its original form or modified. See [LICENSE](LICENSE)
for the full terms.

## Contributors

- Manish Majhi
