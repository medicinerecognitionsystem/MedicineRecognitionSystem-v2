# Medicine Recognition System v2

Take a photo of a medicine packet to see what the medicine is for and who should avoid it.

This is the third version. It reads packets with RapidOCR instead of EasyOCR and has new name matching, a new
web page, RxIntel, and new phone apps, [SwetSandhya](swetsandhya/README.md), for Android and iPhone.
The iPhone app has not been compiled or run yet.

## EasyOCR and RapidOCR compared

We tested both on 143 photos of packets with English names. None of them was used while writing the
name matching.

| | EasyOCR | RapidOCR |
| --- | ---: | ---: |
| Every medicine right, same matching | 101 (71%) | **136 (95%)** |
| Ingredient names read letter for letter | 63% | **91%** |
| Brand names read letter for letter | 73% | **95%** |
| Seconds for a small photo, a large photo | 1.7, 11.5 | **1.0, 2.8** |
| Memory, at most | 4.5 GB | **0.5 GB** |

These figures are provisional: Claude, an AI model, read the correct answers from the photos, and no person has
checked them yet. All the results are in [benchmark/results.md](benchmark/results.md) and on the
[website](https://medicinerecognitionsystem.github.io).

## What changed from v0 and v1

| | v0 (Django) | v1 (FastAPI) | v2 (this) |
| --- | --- | --- | --- |
| OCR | EasyOCR | EasyOCR | RapidOCR; EasyOCR can be chosen |
| Names searched | US products | US products | Ingredients, international spelling |
| Match threshold | 85% | 75% | 85%, and "could be X or Y" when two are close |
| Says when a name was not read clearly | No | No | Yes, when read aloud |
| openFDA unreachable | "No medicine found" | The medicine, and "No label details" | The medicine, and "Can't reach the label service" |
| Phone apps | MedRec (Java) | MedRec (Java) | SwetSandhya (Kotlin, Swift) |

[v3](https://github.com/medicinerecognitionsystem/MedicineRecognitionSystem-v3) is v2 rewritten in C++, with an Android app that
needs no server.

**This is not medical advice.** The program can misread a packet or pick the wrong name, and a wrong
answer looks just like a right one. The label information is for US products, which may differ from
yours. Always read the packet, and ask a pharmacist or doctor if you are unsure.

Strengths are not shown, because they were sometimes misread. When a result is read aloud, it says if a
name was not read clearly.

## Requirements

- **Python 3.12 to 3.14.**
- An internet connection, for openFDA.
- Optional: a **C compiler** (`cl`, `gcc` or `clang`), which makes the name matching faster.
- For the apps: **JDK 17 and the Android SDK**, or a **Mac with Xcode 16 or later** for iPhone.

## Running it

```bash
git clone https://github.com/medicinerecognitionsystem/MedicineRecognitionSystem-v2
cd MedicineRecognitionSystem-v2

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

To see whether the C or the Python matching is in use:

```bash
python -c "from src.Levenshtein import backend_report; print(backend_report())"
```

RapidOCR comes with its models. To use EasyOCR instead, set `MRS_OCR_ENGINE` to `easyocr` and follow
[docs/ocr-engines.md](docs/ocr-engines.md).

### Data files

All of these are in the repository.

| Path | What it is |
|---|---|
| `MRS/database/ingredients.txt` | The names it searches. Rebuild with `python tools/build_vocabulary.py` |
| `MRS/database/ingredients_extra.txt`, `brands_nepal.csv` | Names added by hand |
| `MRS/database/ndc_generic-names.txt`, `MRS/model/*.pth` | v1's name list and EasyOCR's models, for the comparison |

## How it works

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

More detail is in:

- [docs/matching-v2.md](docs/matching-v2.md): how v2 decides which medicine it is
- [docs/api.md](docs/api.md): the HTTP interface
- [docs/levenshtein.md](docs/levenshtein.md): the edit distance code in Python and C, with benchmarks
- [docs/internals.md](docs/internals.md): the database layer and the HTTP client
- [docs/matching.md](docs/matching.md): v1's matching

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

## Testing

```bash
pytest                        # everything
pytest tests/test_uploads.py  # one file
```

The tests need no network and no OCR models. The edit distance tests run twice, for the C code and the
Python code.

The web page has its own tests, which need Node 22 or later:

```bash
node --test tests/label.test.mjs
```

## Security

- **File names:** an upload is stored under a generated name, never the one that was sent, so it cannot be
  written outside its folder.
- **File types:** both the extension and the first bytes of the file must match an allowed image format.
- **OCR cache:** it holds JSON. Older versions stored Python code there and ran it with `eval()`. If you have
  such a cache, convert it once with `tools/convert_ocr_cache.py`.

`tests/test_uploads.py` and `tests/test_upload_endpoint.py` cover the upload rules.

## Known gaps

- **A doubtful second medicine is not mentioned** when another one was clear.
- **The test photos are mostly Indian packets.** See [dataset/README.md](dataset/README.md).
- **There is no sign-in and no rate limit,** and each scan takes a lot of processing.

## License

Free for personal, non-commercial use. You may use, study and modify the software for
yourself. You may not use it commercially, or share or publish it, modified or not. The full
terms are in [LICENSE](LICENSE).

## Contributors

- Manish Majhi
