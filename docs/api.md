# The API

`POST /api/upload`, a multipart form with one `photo`: JPEG, PNG or WebP, up to 10 MB.

```json
{
  "genericName": "Ibuprofen, Paracetamol",
  "purpose":     ["Pain reliever/fever reducer", ""],
  "do_not_use":  ["Do not use if ...", ""],
  "medicines": [
    {"name": "Ibuprofen", "strength": "400 mg", "confidence": 100,
     "matchedBy": "ingredient", "printedAs": "ibuprofen", "labelStatus": "found"},
    {"name": "Paracetamol", "strength": null, "confidence": 91,
     "matchedBy": "ingredient", "printedAs": "paracetamo1", "labelStatus": "unreachable"}
  ]
}
```

In `purpose` and `do_not_use`, each separate point of the label is on its own line,
divided by `\n`. Bullet marks are taken out, and so is a point that the label
repeats word for word. Nothing else is left out or reworded. A label cached before this
was added is looked up again; if openFDA cannot be reached, the old text is shown.

The first three fields are v1's, so an older app keeps working. `medicines` is
new, in the same order.

| Field | Meaning |
|---|---|
| `strength` | As printed. Null when none was read, or when the line names two medicines and it could belong to either |
| `confidence` | How closely the printed text matches the name, 0 to 100. Not the chance of being right: a clearly printed name that is not the medicine still gets 100 |
| `matchedBy` | `ingredient`, or `brand` when only a known brand was readable |
| `labelStatus` | `found`; `no_label`: openFDA has none; `unreachable`: openFDA could not be asked, so try again |

| Status | Meaning |
|---|---|
| 200 | At least one medicine was recognised, with or without label details |
| 409 | One name was read, but it could be more than one medicine. `error` names them |
| 422 | No medicine found |
| 413, 415 | The file is too large, or not an accepted format |

Errors are `{"error": "..."}`.

## The misleading message

When openFDA could not be reached, v0 and v1 dropped the medicine and answered
with an empty list, and the apps said "No medicine found. Move closer". A better
photo could never have helped. Now the medicine is always reported, and the page
and both apps say "Can't reach the label service. Try again later".

openFDA can also be slow. A lookup now stops after ten seconds in all; before, the
limit applied to each piece of the reply, and one scan waited over a minute.
