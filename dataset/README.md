# The benchmark photos

`python tools/fetch_dataset.py` downloads the photos into `photos/`. They are not
in the repository, because they belong to their authors. `labels.csv` is in the repository. It lists
the ingredients, strength and brand printed on each packet. Claude, an AI model, read them from the
photos. Manish Majhi then compared the medicine names of the `english` and `test` groups, the 143 photos of the comparison, with the
photos and found no mistake. No person has checked the other groups.

| Photos | Source | Licence |
|---|---|---|
| `english_*`, `strip_*` | [Medicine strip dataset](https://www.kaggle.com/datasets/amirbr/medicine-strip-dataset): web images of packets with English generic and brand names, sorted by generic | MIT |
| `test_*`, `foil_*` | [Medicine package images](https://www.kaggle.com/datasets/gomathiprabu304/medicine-package-images): Indian strips and boxes photographed by hand | CC BY-SA 4.0 |
| `tunisia_*` | [Tunisian medicine boxes](https://huggingface.co/datasets/Malek-Messaoudi/Tunisian_Medicine_Boxes), in French | MIT |
| `nepal_*` | [7 type of Nepali medicine strip images](https://www.kaggle.com/datasets/achbipin/7-type-of-nepali-medicine-strip-images): only as photos with no readable name | CC BY-NC 4.0 |

## Groups in `labels.csv`

| Group | Photos | Used for |
|---|---:|---|
| `english` | 118 | **The comparison.** Added after the matcher was final |
| `test` | 25 | **The comparison.** Held out while the matcher was written |
| `foil`, `pack`, `foreign` | 38, 30, 38 | Writing and tuning the matcher |
| `blank` | 38 | No readable medicine name, mostly the pill side of a strip. The right answer is nothing |

`english` covers about 60 generics, up to two photos each. Two photos of one
generic are sometimes the same product, so they are not fully independent. The
folder names in the source are sometimes wrong (boxes of febuxostat are filed under
cisatracurium), so the labels follow the packet, not the folder.

`also_printed` lists active ingredients the label mentions besides its main name;
finding one is not counted as a mistake.

Not every downloaded photo is labelled. Left out: copies of the same picture,
mock-ups, multivitamins, names hidden by a sticker, and photos too small to read.

## The name list

`tools/build_vocabulary.py` builds `MRS/database/ingredients.txt` from the
[Indian-Medicine-Dataset](https://github.com/junioralive/Indian-Medicine-Dataset) (MIT) and the
[Assorted Medicine Dataset of Bangladesh](https://www.kaggle.com/datasets/ahmedshahriarsakib/assorted-medicine-dataset-of-bangladesh) (CC0).
