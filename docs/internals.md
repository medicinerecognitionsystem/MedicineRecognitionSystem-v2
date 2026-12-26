# The database layer (`models/database.py`)

The program stores one thing: the label information of medicines it has looked up. That takes three SQL statements, written directly
with Python's built-in `sqlite3`:

```sql
CREATE TABLE IF NOT EXISTS medicines (...)
SELECT generic_name, purpose, do_not_use FROM medicines WHERE generic_name = ?
INSERT OR IGNORE INTO medicines (generic_name, purpose, do_not_use) VALUES (?, ?, ?)
```

- **If the database fails,** the scan continues without it.
- **SQL injection:** values are always passed as parameters (`?`), never put into the SQL text. The tests check this with names such as
  `'); DROP TABLE medicines;--`.
- **Several requests at once:** each call opens its own connection, because a `sqlite3` connection cannot be shared between threads.
  `INSERT OR IGNORE` lets two requests save the same medicine at the same time. The earlier code, which checked first and then
  inserted, failed in 7 of 8 threads in a test made to provoke this. The new code failed in none.

# The HTTP client (`src/http_client.py`)

A small client for GET requests, built on `urllib.request`. Its errors have the same names as in `requests`: `RequestException`,
`Timeout`, `ConnectionError` and `HTTPError`.

`urllib` raises an error for 4xx and 5xx answers. This client returns them as normal answers, as `requests` does, because `FDAClient`
checks for 404 and 429 itself.

The tests use a real local web server, not mocks.

# API

See [api.md](api.md).

# Libraries we replaced

| Removed | Replaced by | Why |
|---------|-------------|-----|
| `thefuzz`, `RapidFuzz`, `python-Levenshtein` | `src/Levenshtein.py` | Required by the project |
| `SQLAlchemy` | `models/database.py` | Too much for three SQL statements |
| `requests` | `src/http_client.py` | The program only sends GET requests |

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
