import { medicinesIn, spokenSentences } from "./label.js";
import { Speaker } from "./speaker.js";

const NOTHING_FOUND = "No medicine found. Move closer";
const UNREADABLE = "Couldn't read the photo. Try again";
const MESSAGES = { 406: UNREADABLE, 415: "Use a JPEG or PNG photo", 422: NOTHING_FOUND, 500: UNREADABLE };
// The first scan loads the OCR model, which is slow.
const TIMEOUT_MILLIS = 120_000;
const MESSAGE_MILLIS = 8_000;

const byId = (id) => document.getElementById(id);
const file = byId("file");
const message = byId("message");
const start = byId("start");
const result = byId("result");

const speaker = new Speaker(showSpeaking);
let messageTimer;
/** The address of the photo on screen. */
let photoUrl;

/** A failure with a message for the person scanning. */
class ScanError extends Error {}

/** The photo was read, but it does not say which medicine it is. */
class UnresolvedError extends ScanError {}

// --- States: ready, scanning, unresolved, done ------------------------------

function setState(state) {
  document.body.dataset.state = state;
  byId("choices").hidden = state !== "unresolved";
  start.hidden = state === "done";
  result.hidden = state !== "done";
}

const isScanning = () => document.body.dataset.state === "scanning";

function showReady() {
  speaker.stop();
  showPhoto(null);
  setState("ready");
}

async function scan(picked) {
  if (isScanning()) return;
  speaker.stop();
  showMessage("");
  if (!picked.type.startsWith("image/")) return showMessage(MESSAGES[415]);

  showPhoto(picked);
  byId("status").textContent = "Scanning your photo";
  setState("scanning");
  try {
    const medicines = await identify(picked);
    showMedicines(medicines);
    setState("done");
    scrollTo(0, 0);
    result.focus({ preventScroll: true });
    speaker.speak(spokenSentences(medicines));
  } catch (error) {
    if (!(error instanceof ScanError)) throw error;
    if (error instanceof UnresolvedError) {
      // Stays, with the photo, until it is dismissed or another photo is scanned.
      byId("status").textContent = error.message;
      setState("unresolved");
    } else {
      showMessage(error.message);
    }
  } finally {
    if (isScanning()) showReady();
  }
}

async function identify(picked) {
  const body = new FormData();
  body.append("photo", picked);
  // Only the Django backend has this token.
  const token = document.querySelector("[name=csrfmiddlewaretoken]")?.value;

  let response, answer;
  try {
    response = await fetch("/api/upload", {
      method: "POST",
      headers: token ? { "X-CSRFToken": token } : {},
      body,
      signal: AbortSignal.timeout(TIMEOUT_MILLIS),
    });
    answer = await response.json().catch((error) => {
      if (error instanceof SyntaxError) return {};
      throw error;
    });
  } catch (error) {
    throw new ScanError(
      error.name === "TimeoutError" ? "The server took too long" : "Can't reach the server",
    );
  }

  if (!response.ok) {
    const Failure = [409, 422].includes(response.status) ? UnresolvedError : ScanError;
    throw new Failure(
      MESSAGES[response.status] ?? (answer.error || `Something went wrong (${response.status})`),
    );
  }
  const medicines = medicinesIn(answer);
  if (!medicines.length) throw new UnresolvedError(NOTHING_FOUND);
  return medicines;
}

// --- Showing things ---------------------------------------------------------

function showPhoto(picked) {
  if (photoUrl) URL.revokeObjectURL(photoUrl);
  photoUrl = picked && URL.createObjectURL(picked);
  for (const photo of document.querySelectorAll(".photo")) setPhoto(photo);
}

function setPhoto(photo) {
  if (photoUrl) photo.src = photoUrl;
  else photo.removeAttribute("src");
}

function showMessage(text) {
  clearTimeout(messageTimer);
  message.textContent = text;
  message.hidden = !text;
  if (text) messageTimer = setTimeout(showMessage, MESSAGE_MILLIS, "");
}

function showMedicines(medicines) {
  // Label text goes in as text, never as markup.
  const cards = medicines.map((medicine, index) => {
    const card = byId("medicine").content.cloneNode(true);
    const fill = (selector, text) => {
      card.querySelector(selector).textContent = text;
    };
    fill("h2", medicine.name);
    const longest = Math.max(...medicine.name.split(/[\s-]+/).map((word) => word.length));
    card.querySelector("h2").style.setProperty("--longest", longest);
    fill(".recognised", medicine.recognised);
    fillPoints(card.querySelector(".purpose .points"), medicine.purpose);
    card.querySelector(".purpose").hidden = !medicine.purpose;
    fill(".warning h3 span", medicine.warningTitle);
    fillPoints(card.querySelector(".warning .points"), medicine.warning);
    card.querySelector(".warning").hidden = !medicine.warning;
    fill(".no-details", medicine.noDetails);
    const hasDetails = Boolean(medicine.purpose || medicine.warning);
    card.querySelector(".details").hidden = !hasDetails;
    card.querySelector(".no-details").hidden = hasDetails;

    // Narrow screens show the photo beside the first name.
    const thumbnail = card.querySelector(".photo");
    if (index > 0) thumbnail.remove();
    else setPhoto(thumbnail);

    // One button, beside the first name, for all of them.
    const button = card.querySelector(".speech");
    if (index > 0 || !Speaker.isSupported) button.remove();
    button.addEventListener("click", () => {
      if (speaker.isSpeaking) speaker.stop();
      else speaker.speak(spokenSentences(medicines));
    });
    return card;
  });
  byId("medicines").replaceChildren(...cards);
  document.querySelector(".source").hidden = !medicines.some(
    ({ purpose, warning }) => purpose || warning,
  );
  showSpeaking(false);
}

/** A paragraph for each line, because each is a separate point of the label. */
function fillPoints(section, text) {
  section.replaceChildren(
    ...text.split("\n").map((line) => {
      const point = document.createElement("p");
      point.className = "point";
      point.textContent = line;
      return point;
    }),
  );
}

function showSpeaking(isSpeaking) {
  const button = document.querySelector(".speech");
  if (!button) return;
  button.querySelector("use").setAttribute("href", isSpeaking ? "#volume-off" : "#volume-on");
  button.querySelector("span").textContent = isSpeaking ? "Stop reading" : "Read aloud";
}

// --- Choosing a photo -------------------------------------------------------

byId("choose").addEventListener("click", () => file.click());
byId("again").addEventListener("click", () => file.click());
byId("retry").addEventListener("click", () => file.click());
byId("dismiss").addEventListener("click", () => {
  showReady();
  byId("choose").focus();
});

file.addEventListener("change", () => {
  const [picked] = file.files;
  if (picked) scan(picked);
  // So that choosing the same file again counts as a change.
  file.value = "";
});

// The whole page takes a drop, so a near miss does not open the file instead.
let dragDepth = 0;
const setDragging = (depth) => {
  dragDepth = depth;
  document.body.classList.toggle("dragging", depth > 0);
};
addEventListener("dragenter", () => setDragging(dragDepth + 1));
addEventListener("dragleave", () => setDragging(dragDepth - 1));
addEventListener("dragover", (event) => event.preventDefault());
addEventListener("drop", (event) => {
  event.preventDefault();
  setDragging(0);
  const { files } = event.dataTransfer;
  if (files.length === 1) scan(files[0]);
  else if (files.length > 1) showMessage("One photo at a time");
});

addEventListener("paste", ({ clipboardData }) => {
  const [picked] = clipboardData?.files ?? [];
  if (picked) scan(picked);
});
if (navigator.platform.startsWith("Mac")) byId("modifier").textContent = "⌘";
