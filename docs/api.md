# The API

`POST /api/upload`, a multipart form with one `photo`: JPEG, PNG or WebP, up to 10 MB.

```json
{
  "genericName": "Ibuprofen, Paracetamol",
  "purpose":     ["Pain reliever/fever reducer", "Pain reliever/fever reducer"],
  "do_not_use":  ["Do not use if ...", "Do not use with ..."],
  "medicines": [
    {"name": "Ibuprofen", "confidence": 100,
     "matchedBy": "ingredient", "printedAs": "ibuprofen", "labelStatus": "found"},
    {"name": "Paracetamol", "confidence": 91,
     "matchedBy": "ingredient", "printedAs": "paracetamo1", "labelStatus": "found"}
  ]
}
```

In `purpose` and `do_not_use`, each separate point of the label is on its own line,
divided by `\n`. Bullet marks are taken out, and so is a point that the label
repeats word for word. The descriptions are stored on the server
([more](internals.md)), so a scan needs no internet.

The first three fields are v1's, so an older app keeps working. `medicines` is
new, in the same order.

| Field | Meaning |
|---|---|
| `confidence` | How closely the printed text matches the name, 0 to 100. Not the chance of being right: a clearly printed name that is not the medicine still gets 100. Below 100, the page and the apps say aloud that the name was not read clearly |
| `matchedBy` | `ingredient`, or `brand` when only a known brand was readable |
| `labelStatus` | `found`, or `no_label` when there is no description |

| Status | Meaning |
|---|---|
| 200 | At least one medicine was recognised, with or without label details |
| 409 | One name was read, but it could be more than one medicine. `error` names them |
| 422 | No medicine found |
| 413, 415 | The file is too large, or not an accepted format |

Errors are `{"error": "..."}`.

The answer has no strength. It was sometimes misread, such as 2 mg as "2 g".
