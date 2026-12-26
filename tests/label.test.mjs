// Run with: node --test tests/label.test.mjs
import assert from "node:assert/strict";
import { test } from "node:test";
import { medicinesIn, spokenSentences } from "../static/label.js";

// The label texts are what openFDA answered on 2026-12-22, unless noted.
const IBUPROFEN = {
  genericName: "Ibuprofen",
  purpose: ["Purpose pain reliever/fever reducer"],
  do_not_use: [
    "Do not use if you have ever had an allergic reaction to any other pain reliever/fever reducer right before or after heart surgery",
  ],
};

const say = (answer) => spokenSentences(medicinesIn(answer));
const sayPurpose = (purpose) => say({ genericName: "X", purpose: [purpose] })[1];
const sayWarning = (warning) => say({ genericName: "X", do_not_use: [warning] }).slice(1);

test("the label's own headings move out of the text", () => {
  assert.deepEqual(medicinesIn(IBUPROFEN), [
    {
      name: "Ibuprofen",
      purpose: "Pain reliever/fever reducer",
      warningTitle: "Do not use",
      warning:
        "If you have ever had an allergic reaction to any other pain reliever/fever reducer right before or after heart surgery",
      isUnclear: false,
      noDetails: "No label details",
    },
  ]);
  for (const text of ["Liver warning: contains acetaminophen", "Do not use"]) {
    const [medicine] = medicinesIn({ do_not_use: [text] });
    assert.equal(medicine.warningTitle, "Warning");
    assert.equal(medicine.warning, text);
  }
});

test("joined names are split and matched with their details", () => {
  const medicines = medicinesIn({
    genericName: "  Ibuprofen ,  Aspirin ",
    purpose: ["Pain", "Fever", "Cold"],
    do_not_use: [null, "Ulcers", ""],
  });
  assert.deepEqual(
    medicines.map(({ name, purpose, warning }) => [name, purpose, warning]),
    [["Ibuprofen", "Pain", ""], ["Aspirin", "Fever", "Ulcers"], ["Unnamed medicine", "Cold", ""]],
  );
});

test("empty, missing and wrongly-typed fields give no medicines", () => {
  assert.deepEqual(medicinesIn({ genericName: "", purpose: [], do_not_use: [""] }), []);
  assert.deepEqual(medicinesIn({}), []);
  assert.deepEqual(medicinesIn({ genericName: 42, purpose: "text", do_not_use: null }), []);
});

test("reads as a paragraph", () => {
  assert.equal(
    say(IBUPROFEN).join(" "),
    "The medicine you scanned is Ibuprofen. " +
      "It is commonly used as a pain reliever or fever reducer. " +
      "However, do not use it if you have ever had an allergic reaction to any other " +
      "pain reliever or fever reducer, or right before or after heart surgery.",
  );
});

test("separates points that ran together, and later sentences", () => {
  assert.deepEqual(
    sayWarning(
      "Do not use if you are allergic to paracetamol or any of the inactive ingredients in this product with any other drug containing paracetamol (prescription or nonprescription). if you are not sure whether a drug contains paracetamol, ask a doctor or pharmacist.",
    ),
    [
      "However, do not use it if you are allergic to paracetamol or any of the inactive ingredients in this product, or with any other drug containing paracetamol (prescription or nonprescription).",
      "If you are not sure whether a drug contains paracetamol, ask a doctor or pharmacist.",
    ],
  );
});

test("points on lines of their own are still spoken as sentences", () => {
  assert.deepEqual(
    sayWarning(
      "Do not use if you are allergic to aspirin\nIf you have ever had an allergic reaction\nRight before or after heart surgery",
    ),
    [
      "However, do not use it if you are allergic to aspirin, or if you have ever had an allergic reaction, or right before or after heart surgery.",
    ],
  );
  assert.deepEqual(sayWarning("X is contraindicated in patients with:\nAsthma\nGout.\nUlcers"), [
    "However, the label has this warning.",
    "X is contraindicated in patients with: Asthma.",
    "Gout.",
    "Ulcers.",
  ]);
  assert.equal(medicinesIn({ do_not_use: ["Do not use\nIf A\nIf B"] })[0].warning, "If A\nIf B");
});

test("several medicines are named first and then described by name", () => {
  assert.deepEqual(
    say({
      genericName: "Aspirin, Caffeine",
      purpose: ["", "Purpose alertness aid"],
      do_not_use: ["", "Do not use for children under 12 years of age as a substitute for sleep"],
    }),
    [
      "You scanned 2 medicines: Aspirin and Caffeine.",
      "There are no label details for Aspirin.",
      "Caffeine is commonly used as an alertness aid.",
      "However, do not use it for children under 12 years of age as a substitute for sleep.",
    ],
  );
});

test("other purposes and warnings still read as English", () => {
  assert.equal(sayPurpose("For the relief of pain"), "It is commonly used for the relief of pain.");
  assert.equal(
    sayPurpose("Pain relief"),
    "Its purpose, according to the label, is: pain relief.",
  );
  assert.deepEqual(sayWarning("Do not use this product on wounds"), [
    "However, do not use this product on wounds.",
  ]);
  assert.deepEqual(sayWarning("Do not use together with any other drug containing aspirin"), [
    "However, do not use it together with any other drug containing aspirin.",
  ]);
  assert.deepEqual(sayWarning("Liver damage may occur"), [
    "However, the label has this warning.",
    "Liver damage may occur.",
  ]);
});

test("only a name below 100% is unclear, and no strength or match is passed on", () => {
  const [first, second] = medicinesIn({
    genericName: "Paracetamol, Caffeine",
    medicines: [
      { strength: "500 mg", confidence: 91, matchedBy: "ingredient" },
      { strength: null, confidence: 100, matchedBy: "brand" },
    ],
  });
  assert.equal(first.isUnclear, true);
  assert.equal(second.isUnclear, false);
  // An older server still sends a strength.
  assert.deepEqual(Object.keys(first).sort(), [
    "isUnclear", "name", "noDetails", "purpose", "warning", "warningTitle",
  ]);
});

test("a name that was not read clearly is said to need checking", () => {
  const unclear = { confidence: 91, matchedBy: "ingredient" };
  assert.equal(
    say({ genericName: "Aspirin", medicines: [unclear] })[1],
    "The name was not read clearly, so check it on the packet.",
  );
  assert.equal(
    say({ genericName: "Aspirin, Caffeine", medicines: [{ confidence: 100 }, unclear] })[1],
    "Caffeine was not read clearly, so check it on the packet.",
  );
});

test("an unreachable label service is not reported as a missing label", () => {
  const answer = {
    genericName: "Ibuprofen",
    purpose: [""],
    do_not_use: [""],
    medicines: [{ confidence: 100, matchedBy: "ingredient", labelStatus: "unreachable" }],
  };
  assert.equal(medicinesIn(answer)[0].noDetails, "Can't reach the label service. Try again later");
  assert.deepEqual(say(answer), [
    "The medicine you scanned is Ibuprofen.",
    "The label details for it can't be reached right now.",
  ]);
});
