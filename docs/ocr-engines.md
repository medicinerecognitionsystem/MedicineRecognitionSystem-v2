# The OCR engines

`utils/ocr_engines.py` puts each engine behind one method. `MRS_OCR_ENGINE`
picks one; results are compared in [../benchmark/results.md](../benchmark/results.md).

| `MRS_OCR_ENGINE` | What it is | Setup |
|---|---|---|
| `rapidocr` | RapidOCR 3.10 with its bundled PP-OCRv6 small models, on ONNX Runtime | None: the default |
| `easyocr` | EasyOCR 1.7.2, v1's engine, with v1's models in `MRS/model/` | `requirements-easyocr.txt` |
| `easyocr-rotated` | The same, also trying text turned by 90, 180 and 270 degrees | As above |

EasyOCR brings Torch and older packages, so give it an environment of its own:

```bash
python -m venv .venv-easyocr
.venv-easyocr/Scripts/pip install -r requirements-easyocr.txt
.venv-easyocr/Scripts/python benchmark/run_ocr.py easyocr
```

## Repeating the comparison

```bash
python tools/fetch_dataset.py              # the photos
python benchmark/run_ocr.py rapidocr       # one engine at a time
python benchmark/score.py                  # the tables
python benchmark/score.py --thresholds
python benchmark/speed.py rapidocr         # on an otherwise idle computer
```

## Other engines

Not part of the comparison, but they still work:

* `rapidocr-v5`: RapidOCR with PP-OCRv5 mobile, which it downloads on first use.
* `paddleocr-vl`: PaddleOCR-VL 1.5, a 0.9B vision-language model.

PaddleOCR-VL runs through [llama.cpp](https://github.com/ggml-org/llama.cpp/releases).
Download the model and its `mmproj` file from
[PaddleOCR-VL-1.5-GGUF](https://huggingface.co/PaddlePaddle/PaddleOCR-VL-1.5-GGUF), then:

```bash
llama-server -m model.gguf --mmproj mmproj.gguf --port 8111 --temp 0 -c 8192 -t 8
```

`MRS_VL_URL` changes the address. It is a language model: it gives no confidence
for what it read, and it can write a plausible word that is not on the packet.
It waits up to five minutes for a photo, longer than the page and the phone apps do.
