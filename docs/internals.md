# The descriptions (`utils/helper/drug_information.py`)

What each medicine is for and who should avoid it stands in `MRS/database/ingredient_descriptions.db`, an SQLite file of 1 MB. It is copied
unchanged from [version 3](https://github.com/medicinerecognitionsystem/MedicineRecognitionSystem-v3/tree/main/core/tools/descriptions),
which made it from openFDA's drug labels of 25 December 2026. The server needs no internet.

- **1,107 ingredients have a description.** The others have no label at openFDA, or one that does not fit them.
- **The file is only read.** The server does not start if it is missing or has another format.
- **Several requests at once:** each lookup opens its own connection, because a `sqlite3` connection cannot be shared between threads.
- **New descriptions** are made in version 3 and copied here.

The earlier version asked openFDA during each scan. On a phone that took 1.1 seconds for one ingredient (median), against about a millisecond
from the file.

# API

See [api.md](api.md).

# Libraries we replaced

| Removed | Replaced by | Why |
|---------|-------------|-----|
| `thefuzz`, `RapidFuzz`, `python-Levenshtein` | `src/Levenshtein.py` | Required by the project |
| `SQLAlchemy` | Python's own `sqlite3` | Too much for one query |
| `requests` | Nothing | The server asks nobody any more |

Removing `SQLAlchemy`, `requests` and the four packages that `requests` needs took `requirements.txt` from 50 entries to 44.

The edit distance is in these files:

| File | Language | Role |
|-----------|----------|------|
| `src/Levenshtein.py` | Python | What the rest of the program uses. Chooses C or Python |
| `src/clevenshtein/levenshtein.c` | C | The algorithms, compiled during setup |
| `src/_levenshtein_python.py` | Python | The same algorithms, used if C is not available |
| `src/_levenshtein_native.py` | Python | Connects Python to the C code |

## Speed

Writing it ourselves did not make it faster. The library we removed was written in C and was 105 times faster than our Python code:

```
5,000 distance computations on 12-character strings
  our pure-Python Levenshtein :  191.1 ms
  C-extension Levenshtein     :    1.8 ms   -> the library was 105x faster
```

That is why we also wrote it in C. The biggest gain came from the way names are searched: see
[How matching is made fast](matching.md#how-matching-is-made-fast) and [What it gained](levenshtein.md#what-it-gained). The database
and HTTP code make no measurable difference.
