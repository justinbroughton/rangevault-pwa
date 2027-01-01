import { initializeApp, getApps } from "firebase/app";
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  reauthenticateWithPopup,
  signInWithEmailAndPassword,
  createUserWithEmailAndPassword,
  sendSignInLinkToEmail,
  isSignInWithEmailLink,
  signInWithEmailLink,
  onAuthStateChanged,
  signOut as fbSignOut,
  deleteUser
} from "firebase/auth";
import {
  initializeFirestore,
  persistentLocalCache,
  persistentMultipleTabManager,
  collection,
  doc,
  query,
  orderBy,
  limit as fsLimit,
  onSnapshot,
  onSnapshotsInSync,
  writeBatch,
  increment,
  serverTimestamp,
  getDoc,
  getDocs,
  setDoc,
  addDoc,
  deleteDoc,
  updateDoc
} from "firebase/firestore";
import {
  getStorage,
  ref as storageRef,
  uploadBytes,
  getDownloadURL,
  deleteObject
} from "firebase/storage";
import { analyzeTargetImage } from "./target-analyzer.mjs";

const PHOTO_DB_NAME = "rangevault_offline_media";
const PHOTO_STORE = "pending_photo_uploads";
const MAX_WEBP_EDGE = 1600;
const WEBP_QUALITY = 0.80;
const MAX_UPLOAD_BYTES = 5 * 1024 * 1024;
const MAX_SOURCE_IMAGE_BYTES = 20 * 1024 * 1024;
const MAX_CSV_BYTES = 15 * 1024 * 1024;
const FIRESTORE_CACHE_BYTES = 100 * 1024 * 1024; // 100 MB cache ceiling

let fbApp = null;
let fbAuth = null;
let fbDb = null;
let fbStorage = null;
let googlePhotosAccessToken = null;
let googlePhotosTokenExpiry = 0;
let pendingGooglePhotosPicker = null;
let activePickerPopup = null;
let isGooglePhotosPickerBusy = false;
let googlePhotosPollRunId = 0;
let lastSyncMeta = { fromCache: false, hasPendingWrites: false };
let syncMetaCallback = null;
let swUpdateCallbacks = [];
let pendingSwRegistration = null;

function getFirebaseConfig() {
  const cfg = globalThis.__RANGEVAULT_FIREBASE_CONFIG__;
  if (!cfg || typeof cfg !== "object") return null;
  if (!cfg.apiKey || !cfg.projectId || !cfg.appId) return null;
  return cfg;
}

export function isFirebaseConfigured() {
  return getFirebaseConfig() !== null;
}

function isCloudStorageEnabled() {
  const cfg = getFirebaseConfig();
  return Boolean(cfg && cfg.enableCloudStorage === true);
}

export function isOnline() {
  return typeof navigator !== "undefined" ? navigator.onLine !== false : true;
}

export function todayIsoDate() {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, "0");
  const d = String(now.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

export function nowIsoTimestamp() {
  return new Date().toISOString();
}

export function generateUuid() {
  if (globalThis.crypto && typeof globalThis.crypto.randomUUID === "function") {
    return globalThis.crypto.randomUUID();
  }
  const bytes = new Uint8Array(16);
  globalThis.crypto.getRandomValues(bytes);
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

export function requestPersistentStorage(onResult) {
  if (typeof navigator !== "undefined" && navigator.storage && typeof navigator.storage.persist === "function") {
    navigator.storage.persist()
      .then((granted) => onResult(Boolean(granted)))
      .catch(() => onResult(false));
  } else {
    onResult(false);
  }
}

export function observeOnlineStatus(onChange) {
  if (typeof window === "undefined") return;
  window.addEventListener("online", () => onChange(true));
  window.addEventListener("offline", () => onChange(false));
}

export function observeServiceWorkerUpdate(onUpdateAvailable) {
  swUpdateCallbacks.push(onUpdateAvailable);
  if (globalThis.__RANGEVAULT_SW_UPDATE_WAITING__) {
    onUpdateAvailable();
  }
  if (typeof window !== "undefined") {
    window.addEventListener("rangevault-sw-update", (ev) => {
      pendingSwRegistration = ev.detail || globalThis.__RANGEVAULT_SW_REG__ || null;
      swUpdateCallbacks.forEach((cb) => cb());
    });
  }
}

export function applyServiceWorkerUpdate() {
  const reg = pendingSwRegistration || globalThis.__RANGEVAULT_SW_REG__;
  if (reg && reg.waiting) {
    reg.waiting.postMessage({ type: "SKIP_WAITING" });
  } else if (typeof window !== "undefined") {
    window.location.reload();
  }
}

export function triggerTextDownload(filename, mimeType, content) {
  const safeName = String(filename || "export.txt").replace(/[^A-Za-z0-9._-]/g, "_");
  const blob = new Blob([content], { type: mimeType || "text/plain;charset=utf-8" });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = safeName;
  a.style.display = "none";
  document.body.appendChild(a);
  a.click();
  setTimeout(() => {
    URL.revokeObjectURL(url);
    a.remove();
  }, 500);
}

export function pickCsvFile(onLoaded, onError) {
  const input = document.createElement("input");
  input.type = "file";
  input.accept = ".csv,text/csv,text/plain";
  input.style.display = "none";
  input.addEventListener("change", () => {
    const file = input.files && input.files[0];
    input.remove();
    if (!file) return;
    if (file.size > MAX_CSV_BYTES) {
      onError("CSV file exceeds the 15 MB limit.");
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      onLoaded(file.name || "import.csv", String(reader.result || ""));
    };
    reader.onerror = () => onError("Failed to read CSV file.");
    reader.readAsText(file);
  });
  document.body.appendChild(input);
  input.click();
}

// --- IndexedDB Offline Photo Queue & Client-Side WebP Compression ---

function openPhotoDb() {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(PHOTO_DB_NAME, 1);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(PHOTO_STORE)) {
        db.createObjectStore(PHOTO_STORE, { keyPath: "photoId" });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(new Error("IndexedDB unavailable"));
  });
}

async function putPendingPhotoRecord(record) {
  const db = await openPhotoDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(PHOTO_STORE, "readwrite");
    tx.objectStore(PHOTO_STORE).put(record);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(new Error("Failed to queue offline photo"));
  });
}

async function getAllPendingPhotoRecords() {
  const db = await openPhotoDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(PHOTO_STORE, "readonly");
    const req = tx.objectStore(PHOTO_STORE).getAll();
    req.onsuccess = () => resolve(req.result || []);
    req.onerror = () => reject(new Error("Failed to read offline photo queue"));
  });
}

async function deletePendingPhotoRecord(photoId) {
  const db = await openPhotoDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(PHOTO_STORE, "readwrite");
    tx.objectStore(PHOTO_STORE).delete(photoId);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(new Error("Failed to delete queued photo"));
  });
}

async function clearPendingPhotoRecords() {
  const db = await openPhotoDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(PHOTO_STORE, "readwrite");
    tx.objectStore(PHOTO_STORE).clear();
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(new Error("Failed to clear offline photo queue"));
  });
}

function createSyncedThumbnailDataUrl(sourceCanvas, width, height) {
  // Produce a compact JPEG thumbnail (<= 40 KB base64) so target photos sync cleanly across
  // phone & PC inside Firestore on the free Spark plan and decode reliably in Skia.
  const attempts = [
    { maxEdge: 420, quality: 0.65 },
    { maxEdge: 360, quality: 0.55 },
    { maxEdge: 280, quality: 0.48 }
  ];
  let lastUrl = "";
  for (const { maxEdge, quality } of attempts) {
    const scale = Math.min(1, maxEdge / Math.max(width, height));
    const tc = document.createElement("canvas");
    tc.width = Math.max(1, Math.round(width * scale));
    tc.height = Math.max(1, Math.round(height * scale));
    tc.getContext("2d").drawImage(sourceCanvas, 0, 0, tc.width, tc.height);
    lastUrl = tc.toDataURL("image/jpeg", quality);
    if (lastUrl.length <= 42000) return lastUrl;
  }
  return lastUrl;
}

function createEditorPreviewDataUrl(sourceCanvas, width, height) {
  const scale = Math.min(1, 1280 / Math.max(width, height));
  const ec = document.createElement("canvas");
  ec.width = Math.max(1, Math.round(width * scale));
  ec.height = Math.max(1, Math.round(height * scale));
  ec.getContext("2d").drawImage(sourceCanvas, 0, 0, ec.width, ec.height);
  return ec.toDataURL("image/jpeg", 0.82);
}

function compressImageToWebP(file) {
  return new Promise((resolve, reject) => {
    const allowed = ["image/jpeg", "image/png", "image/webp", "image/heic", "image/heif", "image/avif"];
    const lowerName = (file && typeof file.name === "string") ? file.name.toLowerCase() : "";
    const hasAllowedExt = /\.(jpe?g|png|webp|heic|heif|avif)$/.test(lowerName);
    const isSvg = file.type === "image/svg+xml" || lowerName.endsWith(".svg");
    const hasAllowedMime = Boolean(file.type) && (file.type.startsWith("image/") || allowed.includes(file.type));
    if (isSvg || (!hasAllowedMime && !hasAllowedExt)) {
      reject(new Error("Only raster image files (JPEG, PNG, WebP) are allowed."));
      return;
    }
    if (file.size > MAX_SOURCE_IMAGE_BYTES) {
      reject(new Error("Selected image is larger than 20 MB."));
      return;
    }

    const objectUrl = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      try {
        let width = img.naturalWidth || img.width;
        let height = img.naturalHeight || img.height;
        if (width <= 0 || height <= 0) {
          URL.revokeObjectURL(objectUrl);
          reject(new Error("Invalid image dimensions."));
          return;
        }
        const cvResult = analyzeTargetImage(img);

        const longEdge = Math.max(width, height);
        if (longEdge > MAX_WEBP_EDGE) {
          const scale = MAX_WEBP_EDGE / longEdge;
          width = Math.max(1, Math.round(width * scale));
          height = Math.max(1, Math.round(height * scale));
        }

        const canvas = document.createElement("canvas");
        canvas.width = width;
        canvas.height = height;
        const ctx = canvas.getContext("2d");
        ctx.drawImage(img, 0, 0, width, height);

        const previewDataUrl = createEditorPreviewDataUrl(canvas, width, height);
        const thumbnailDataUrl = createSyncedThumbnailDataUrl(canvas, width, height);

        canvas.toBlob(
          (blob) => {
            URL.revokeObjectURL(objectUrl);
            if (!blob) {
              reject(new Error("WebP compression failed."));
              return;
            }
            if (blob.size > MAX_UPLOAD_BYTES) {
              reject(new Error("Compressed image exceeds 5 MB upload limit."));
              return;
            }
            resolve({
              blob,
              previewDataUrl,
              thumbnailDataUrl,
              mimeType: blob.type || "image/webp",
              cvResult
            });
          },
          "image/webp",
          WEBP_QUALITY
        );
      } catch (e) {
        URL.revokeObjectURL(objectUrl);
        reject(new Error("Could not process image."));
      }
    };
    img.onerror = () => {
      URL.revokeObjectURL(objectUrl);
      reject(new Error("Failed to decode selected image."));
    };
    img.src = objectUrl;
  });
}

async function processCapturedFile(userId, sessionId, file, onCaptured, onError) {
  try {
    const { blob, previewDataUrl, thumbnailDataUrl, mimeType, cvResult } = await compressImageToWebP(file);
    const photoId = generateUuid();
    const storagePath = `users/${userId}/sessions/${sessionId}/${photoId}.webp`;
    if (isCloudStorageEnabled()) {
      await putPendingPhotoRecord({
        photoId,
        userId,
        sessionId,
        storagePath,
        mimeType,
        blob,
        createdAt: Date.now()
      });
    }
    onCaptured(JSON.stringify({
      photoId,
      previewDataUrl,
      thumbnailDataUrl,
      byteSize: blob.size,
      mimeType,
      calibration: cvResult.calibration,
      candidateShots: cvResult.candidateShots,
      autoCalibrated: cvResult.autoCalibrated,
      hasRaggedCluster: cvResult.hasRaggedCluster
    }));
  } catch (err) {
    onError(err && err.message ? err.message : "Unable to process target photo.");
  }
}

export function captureAndQueuePhoto(userId, sessionId, onCaptured, onError) {
  cancelGooglePhotosPicker();
  const input = document.createElement("input");
  input.type = "file";
  // Using "image/*" lets Android Chrome open the native Android Photo Picker (with Google Photos built in);
  // strict raster-only MIME validation (excluding SVG) is still enforced inside compressImageToWebP.
  input.accept = "image/*";
  input.style.display = "none";

  input.addEventListener("change", async () => {
    const file = input.files && input.files[0];
    input.remove();
    if (!file) return;
    await processCapturedFile(userId, sessionId, file, onCaptured, onError);
  });

  document.body.appendChild(input);
  input.click();
}

export function copyTextToClipboard(text) {
  try {
    if (typeof navigator !== "undefined" && navigator.clipboard && typeof navigator.clipboard.writeText === "function") {
      navigator.clipboard.writeText(String(text || "")).catch(() => {});
    }
  } catch (_) {}
}

let pdfJsPromise = null;
async function loadPdfJsLazy() {
  if (!pdfJsPromise) {
    pdfJsPromise = import(/* webpackChunkName: "pdfjs-lazy" */ "pdfjs-dist").then((mod) => {
      try {
        mod.GlobalWorkerOptions.workerSrc = new URL("pdfjs-dist/build/pdf.worker.min.mjs", import.meta.url).toString();
      } catch (_) {}
      return mod;
    });
  }
  return pdfJsPromise;
}

function reconstructPdfRows(items) {
  const boxes = [];
  for (const item of items || []) {
    const txt = String(item && item.str ? item.str : "").trim();
    if (!txt) continue;
    const tr = item.transform || [1, 0, 0, 1, 0, 0];
    const x = Number(tr[4]) || 0;
    const y = Number(tr[5]) || 0;
    const h = Math.max(Math.abs(Number(item.height) || Number(tr[3]) || 10), 4);
    boxes.push({ text: txt, x, y, h });
  }
  if (boxes.length === 0) return "";
  // PDF coordinates have y=0 at bottom, increasing upward: sort descending y (top-to-bottom)
  boxes.sort((a, b) => b.y - a.y);
  const heights = boxes.map((b) => b.h).sort((a, b) => a - b);
  const medianH = heights[Math.floor(heights.length / 2)] || 10;
  const rowTol = Math.max(medianH * 0.55, 4);
  const rows = [];
  for (const b of boxes) {
    const last = rows.length > 0 ? rows[rows.length - 1] : null;
    if (last) {
      const anchorY = last.reduce((s, item) => s + item.y, 0) / last.length;
      if (Math.abs(b.y - anchorY) <= rowTol) {
        last.push(b);
        continue;
      }
    }
    rows.push([b]);
  }
  return rows
    .map((row) => row.sort((a, b) => a.x - b.x).map((r) => r.text).join("  "))
    .join("\n");
}

export function importAmmoPdf(onText, onError) {
  const MAX_PDF_BYTES = 15 * 1024 * 1024;
  const MAX_PAGES = 5;
  const input = document.createElement("input");
  input.type = "file";
  input.accept = "application/pdf,.pdf";
  input.style.display = "none";

  let settled = false;
  const finishErr = (msg) => {
    if (settled) return;
    settled = true;
    input.remove();
    onError(msg);
  };

  input.addEventListener("cancel", () => finishErr(""));
  input.addEventListener("change", async () => {
    const file = input.files && input.files[0];
    input.remove();
    if (!file) {
      finishErr("");
      return;
    }
    if (file.size > MAX_PDF_BYTES) {
      finishErr("PDF file exceeds the 15 MB limit.");
      return;
    }
    try {
      const pdfjs = await loadPdfJsLazy();
      const buf = await file.arrayBuffer();
      const task = pdfjs.getDocument({ data: new Uint8Array(buf) });
      const pdf = await task.promise;
      const pageCount = Math.min(pdf.numPages || 0, MAX_PAGES);
      const pageTexts = [];
      for (let i = 1; i <= pageCount; i++) {
        const page = await pdf.getPage(i);
        const tc = await page.getTextContent();
        const reconstructed = reconstructPdfRows(tc.items).trim();
        if (reconstructed) pageTexts.push(reconstructed);
      }
      if (typeof pdf.destroy === "function") {
        pdf.destroy().catch(() => {});
      }
      const combined = pageTexts.join("\n").trim();
      settled = true;
      if (combined) {
        onText(combined);
      } else {
        onError("No selectable text found in PDF. Try a screenshot on mobile or paste the order text.");
      }
    } catch (err) {
      finishErr((err && err.message) ? String(err.message) : "Could not read PDF file.");
    }
  });

  document.body.appendChild(input);
  input.click();
}

export function pasteTargetPhotoFromClipboard(userId, sessionId, onCaptured, onError) {
  cancelGooglePhotosPicker();
  if (typeof navigator === "undefined" || !navigator.clipboard || typeof navigator.clipboard.read !== "function") {
    onError("Clipboard image paste isn't supported in this browser. Use Attach Target Photo instead.");
    return;
  }
  (async () => {
    try {
      const items = await navigator.clipboard.read();
      for (const item of items) {
        const imgType = item.types.find((t) => t === "image/png" || t === "image/jpeg" || t === "image/webp");
        if (imgType) {
          const blob = await item.getType(imgType);
          await processCapturedFile(userId, sessionId, blob, onCaptured, onError);
          return;
        }
      }
      onError("No image found in clipboard. Right-click a photo in Google Photos -> Copy image, then click Paste Image.");
    } catch (_) {
      onError("Clipboard access denied or empty. Copy a target image first, or use Attach Target Photo.");
    }
  })();
}

function hasValidGooglePhotosToken() {
  return Boolean(googlePhotosAccessToken && Date.now() < googlePhotosTokenExpiry - 60000);
}

async function acquireGooglePhotosToken() {
  if (hasValidGooglePhotosToken()) {
    return googlePhotosAccessToken;
  }
  if (!fbAuth) {
    throw new Error("Sign in with Google first to use Google Photos Picker.");
  }
  const provider = new GoogleAuthProvider();
  provider.addScope("https://www.googleapis.com/auth/photospicker.mediaitems.readonly");
  let result;
  try {
    result = fbAuth.currentUser
      ? await reauthenticateWithPopup(fbAuth.currentUser, provider)
      : await signInWithPopup(fbAuth, provider);
  } catch (err) {
    const code = err && err.code ? String(err.code) : "";
    if (code === "auth/popup-closed-by-user" || code === "auth/cancelled-popup-request") {
      throw new Error("Google sign-in popup was closed before finishing. Click 'Google Photos' to try again.");
    }
    if (code === "auth/popup-blocked") {
      throw new Error("Sign-in popup was blocked by your browser. Allow popups for range-vault.web.app and try again.");
    }
    throw new Error(friendlyAuthError(err));
  }
  const cred = GoogleAuthProvider.credentialFromResult(result);
  if (!cred || !cred.accessToken) {
    throw new Error("Could not obtain Google Photos authorization token.");
  }
  googlePhotosAccessToken = cred.accessToken;
  googlePhotosTokenExpiry = Date.now() + 50 * 60 * 1000;
  return googlePhotosAccessToken;
}

function parsePollSeconds(durationStr) {
  if (!durationStr || typeof durationStr !== "string") return 3;
  const num = parseFloat(durationStr.replace(/s$/i, ""));
  if (!Number.isFinite(num)) return 3;
  return Math.max(2, Math.min(8, num));
}

function populateBlankPopupLoading(popup) {
  try {
    const doc = popup.document;
    doc.title = "RangeVault — Opening Google Photos";
    if (doc.body) {
      doc.body.style.background = "#121212";
      doc.body.style.color = "#e5e5e5";
      doc.body.style.fontFamily = "system-ui, -apple-system, sans-serif";
      doc.body.style.display = "flex";
      doc.body.style.alignItems = "center";
      doc.body.style.justifyContent = "center";
      doc.body.style.height = "100vh";
      doc.body.style.margin = "0";
      const msg = doc.createElement("p");
      msg.textContent = "Connecting to Google Photos Picker...";
      doc.body.appendChild(msg);
    }
  } catch (_) {
    // Cross-origin or closed popup; ignore safely
  }
}

async function parseGoogleApiErrorMessage(res) {
  try {
    const json = await res.json();
    if (json && json.error && typeof json.error.message === "string") {
      return json.error.message;
    }
  } catch (_) {
    // Ignore non-JSON body
  }
  return "";
}

export function cancelGooglePhotosPicker() {
  googlePhotosPollRunId += 1;
  isGooglePhotosPickerBusy = false;
  if (activePickerPopup && !activePickerPopup.closed) {
    try { activePickerPopup.close(); } catch (_) {}
  }
  activePickerPopup = null;
}

function waitForNextPoll(ms) {
  return new Promise((resolve) => {
    let settled = false;
    const done = () => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      if (typeof window !== "undefined") {
        window.removeEventListener("focus", onWake);
      }
      if (typeof document !== "undefined") {
        document.removeEventListener("visibilitychange", onVis);
      }
      resolve();
    };
    const onWake = () => {
      // Short grace delay so Google's backend finishes marking mediaItemsSet after /autoclose
      setTimeout(done, 350);
    };
    const onVis = () => {
      if (typeof document !== "undefined" && document.visibilityState === "visible") {
        onWake();
      }
    };
    const timer = setTimeout(done, ms);
    if (typeof window !== "undefined") {
      window.addEventListener("focus", onWake);
    }
    if (typeof document !== "undefined") {
      document.addEventListener("visibilitychange", onVis);
    }
  });
}

export function pickTargetPhotoFromGooglePhotos(userId, sessionId, onCaptured, onError) {
  if (!fbAuth) {
    onError("Google Photos Picker requires live Firebase Google Sign-In.");
    return;
  }
  if (!isOnline()) {
    onError("Google Photos Picker requires an internet connection. Use Attach Target Photo offline.");
    return;
  }

  if (isGooglePhotosPickerBusy) {
    if (activePickerPopup && !activePickerPopup.closed) {
      try { activePickerPopup.focus(); } catch (_) {}
    }
    onError("Google Photos picker is already active — finish selecting a photo and click Done, or click Cancel.");
    return;
  }

  // Open popup synchronously inside the user-gesture click handler whenever possible
  // so Chrome/Safari do not block window.open after an async fetch.
  let preopenedPopup = null;
  let resumedPending = null;
  if (pendingGooglePhotosPicker && Date.now() - pendingGooglePhotosPicker.createdAt < 5 * 60 * 1000) {
    resumedPending = pendingGooglePhotosPicker;
    pendingGooglePhotosPicker = null;
    preopenedPopup = window.open(resumedPending.autocloseUrl, "rangevault_gphotos_picker", "width=960,height=740");
  } else if (hasValidGooglePhotosToken()) {
    preopenedPopup = window.open("about:blank", "rangevault_gphotos_picker", "width=960,height=740");
    if (preopenedPopup) {
      populateBlankPopupLoading(preopenedPopup);
    }
  }

  isGooglePhotosPickerBusy = true;
  const runId = ++googlePhotosPollRunId;

  (async () => {
    let pickerPopup = preopenedPopup;
    activePickerPopup = pickerPopup;
    try {
      let token;
      let pickerSessionId;
      let pollMs;

      if (resumedPending) {
        token = resumedPending.token;
        pickerSessionId = resumedPending.pickerSessionId;
        pollMs = resumedPending.pollMs;
        if (!pickerPopup) {
          pendingGooglePhotosPicker = resumedPending;
          throw new Error("Popup blocked by browser. Allow popups for range-vault.web.app and click 'Google Photos' again, or use 'Paste Image'.");
        }
      } else {
        const hadCachedToken = hasValidGooglePhotosToken();
        token = await acquireGooglePhotosToken();
        if (runId !== googlePhotosPollRunId) return;

        // Create Picker API session
        const createRes = await fetch("https://photospicker.googleapis.com/v1/sessions", {
          method: "POST",
          headers: {
            "Authorization": `Bearer ${token}`,
            "Content-Type": "application/json"
          },
          body: JSON.stringify({
            pickingConfig: { maxItemCount: "1" }
          })
        });
        if (runId !== googlePhotosPollRunId) return;

        if (!createRes.ok) {
          const apiMsg = await parseGoogleApiErrorMessage(createRes);
          if (createRes.status === 401) {
            googlePhotosAccessToken = null;
            googlePhotosTokenExpiry = 0;
            throw new Error("Google Photos authorization expired. Click 'Google Photos' again to reconnect.");
          }
          if (createRes.status === 403) {
            if (/insufficient|scope|permission/i.test(apiMsg)) {
              googlePhotosAccessToken = null;
              googlePhotosTokenExpiry = 0;
              throw new Error("Google Photos permission was not granted. Click 'Google Photos' again and check the access box, or use 'Paste Image'.");
            }
            throw new Error(
              "Google Photos Picker API is not enabled in Google Cloud Console for project 'range-vault'. Enable 'Google Photos Picker API' in Cloud Console, or copy a photo and click 'Paste Image'."
            );
          }
          throw new Error(
            `Google Photos Picker session failed (HTTP ${createRes.status})${apiMsg ? `: ${apiMsg.slice(0, 140)}` : ""}.`
          );
        }

        const pickerSession = await createRes.json();
        pickerSessionId = pickerSession.id;
        const pickerUri = pickerSession.pickerUri;
        if (!pickerSessionId || !pickerUri) {
          throw new Error("Invalid Google Photos Picker session response.");
        }

        const autocloseUrl = pickerUri.endsWith("/autoclose") ? pickerUri : `${pickerUri}/autoclose`;
        pollMs = parsePollSeconds(pickerSession.pollingConfig && pickerSession.pollingConfig.pollInterval) * 1000;

        if (pickerPopup && !pickerPopup.closed) {
          pickerPopup.location.href = autocloseUrl;
        } else {
          pickerPopup = window.open(autocloseUrl, "rangevault_gphotos_picker", "width=960,height=740");
          activePickerPopup = pickerPopup;
        }

        if (!pickerPopup) {
          // On the first click, OAuth consent consumes the user-gesture window; save the ready session
          // so the second click opens the picker synchronously with zero popup blocking.
          pendingGooglePhotosPicker = {
            pickerSessionId,
            autocloseUrl,
            pollMs,
            token,
            createdAt: Date.now()
          };
          if (!hadCachedToken) {
            onError("Google Photos authorized! Click 'Google Photos' once more to open the picker window.");
          } else {
            onError("Popup blocked by browser. Allow popups for range-vault.web.app and click 'Google Photos' again, or use 'Paste Image'.");
          }
          return;
        }
      }

      // Poll until Google marks mediaItemsSet=true, session expires, or user cancels.
      // IMPORTANT: Do NOT abort on pickerPopup.closed because photospicker.google.com sends
      // Cross-Origin-Opener-Policy: same-origin, which flips pickerPopup.closed=true in Chrome
      // immediately while the user is still choosing a photo in the popup!
      const deadline = Date.now() + 3 * 60 * 1000;
      let itemsReady = false;

      while (Date.now() < deadline && runId === googlePhotosPollRunId) {
        await waitForNextPoll(pollMs);
        if (runId !== googlePhotosPollRunId) return;

        const statusRes = await fetch(
          `https://photospicker.googleapis.com/v1/sessions/${encodeURIComponent(pickerSessionId)}`,
          { headers: { "Authorization": `Bearer ${token}` } }
        );
        if (runId !== googlePhotosPollRunId) return;

        if (statusRes.ok) {
          const statusData = await statusRes.json();
          if (statusData.mediaItemsSet) {
            itemsReady = true;
            break;
          }
          if (statusData.pollingConfig && statusData.pollingConfig.pollInterval) {
            pollMs = parsePollSeconds(statusData.pollingConfig.pollInterval) * 1000;
          }
        } else if (statusRes.status === 401) {
          googlePhotosAccessToken = null;
          googlePhotosTokenExpiry = 0;
          throw new Error("Google Photos session token expired. Click 'Google Photos' again.");
        } else if (statusRes.status === 404 || statusRes.status === 410) {
          break;
        }
      }

      if (runId !== googlePhotosPollRunId) return;

      if (pickerPopup && !pickerPopup.closed) {
        try { pickerPopup.close(); } catch (_) {}
      }
      if (!itemsReady) {
        onError("Timed out waiting for a photo from Google Photos. Try again or use 'Paste Image'.");
        return;
      }

      // Fetch selected media item metadata
      const listRes = await fetch(
        `https://photospicker.googleapis.com/v1/mediaItems?sessionId=${encodeURIComponent(pickerSessionId)}`,
        { headers: { "Authorization": `Bearer ${token}` } }
      );
      if (!listRes.ok) {
        throw new Error(`Could not list selected Google Photos item (HTTP ${listRes.status}).`);
      }
      const listData = await listRes.json();
      const mediaItem = (listData.mediaItems || []).find((m) => m && m.mediaFile && m.mediaFile.baseUrl);
      if (!mediaItem) {
        throw new Error("Selected Google Photos item is not a supported image.");
      }

      // Download bytes from baseUrl (requires Bearer token; note Google's image CDN may block browser CORS without a backend proxy)
      const downloadUrl = `${mediaItem.mediaFile.baseUrl}=w1600`;
      let imgRes;
      try {
        imgRes = await fetch(downloadUrl, {
          headers: { "Authorization": `Bearer ${token}` }
        });
      } catch (_) {
        throw new Error(
          "Google Photos selected your image, but Google's image CDN blocks direct browser downloads (CORS) without a paid server proxy. Quickest workaround: right-click the photo in Google Photos -> Copy image -> click 'Paste Image' here (or on Android use 'Attach & Analyze Target Photo')."
        );
      }

      if (!imgRes.ok) {
        throw new Error(`Could not download image from Google Photos (HTTP ${imgRes.status}).`);
      }
      const rawBlob = await imgRes.blob();
      const headerMime = (imgRes.headers.get("content-type") || "").split(";")[0].trim();
      const resolvedMime = (rawBlob.type && rawBlob.type.startsWith("image/"))
        ? rawBlob.type
        : (mediaItem.mediaFile.mimeType || (headerMime.startsWith("image/") ? headerMime : "image/jpeg"));
      const imgBlob = rawBlob.type === resolvedMime ? rawBlob : new Blob([rawBlob], { type: resolvedMime });
      await processCapturedFile(userId, sessionId, imgBlob, onCaptured, onError);

      // Best-effort cleanup of picker session
      fetch(`https://photospicker.googleapis.com/v1/sessions/${encodeURIComponent(pickerSessionId)}`, {
        method: "DELETE",
        headers: { "Authorization": `Bearer ${token}` }
      }).catch(() => {});
    } catch (err) {
      if (runId !== googlePhotosPollRunId) return;
      if (pickerPopup && !pickerPopup.closed) {
        try { pickerPopup.close(); } catch (_) {}
      }
      onError(err && err.message ? err.message : "Google Photos Picker failed.");
    } finally {
      if (runId === googlePhotosPollRunId) {
        isGooglePhotosPickerBusy = false;
        activePickerPopup = null;
      }
    }
  })();
}

export function getPendingPhotoCount(onCount) {
  if (!isCloudStorageEnabled()) {
    clearPendingPhotoRecords().catch(() => {}).finally(() => onCount(0));
    return;
  }
  getAllPendingPhotoRecords()
    .then((records) => onCount(records.length))
    .catch(() => onCount(0));
}

export function deletePendingPhoto(photoId) {
  deletePendingPhotoRecord(photoId).catch(() => {});
}

export function flushPendingPhotos(userId, onUploaded, onPendingCountChanged) {
  if (!isCloudStorageEnabled()) {
    clearPendingPhotoRecords().catch(() => {}).finally(() => onPendingCountChanged(0));
    return;
  }
  if (!fbStorage || !isOnline()) {
    getPendingPhotoCount(onPendingCountChanged);
    return;
  }

  (async () => {
    try {
      const records = await getAllPendingPhotoRecords();
      const userRecords = records.filter((r) => r.userId === userId);
      onPendingCountChanged(userRecords.length);

      let remaining = userRecords.length;
      for (const rec of userRecords) {
        if (!isOnline()) break;
        try {
          const targetRef = storageRef(fbStorage, rec.storagePath);
          await uploadBytes(targetRef, rec.blob, {
            contentType: rec.mimeType || "image/webp",
            cacheControl: "private, max-age=31536000"
          });
          const downloadUrl = await getDownloadURL(targetRef);
          await deletePendingPhotoRecord(rec.photoId);
          remaining = Math.max(0, remaining - 1);
          onPendingCountChanged(remaining);
          onUploaded(JSON.stringify({
            sessionId: rec.sessionId,
            photoId: rec.photoId,
            storagePath: rec.storagePath,
            downloadUrl
          }));
        } catch (_) {
          // Retain blob in IndexedDB for retry on next online event
        }
      }
    } catch (_) {
      onPendingCountChanged(0);
    }
  })();
}

// --- Firebase Auth & Firestore (persistentLocalCache + persistentMultipleTabManager) ---

function emitSyncMeta(patch) {
  lastSyncMeta = { ...lastSyncMeta, ...patch };
  if (syncMetaCallback) {
    syncMetaCallback(JSON.stringify(lastSyncMeta));
  }
}

export function initFirebase(onAuthChanged, onSyncMetaChanged) {
  const cfg = getFirebaseConfig();
  if (!cfg) {
    onAuthChanged("");
    return;
  }

  syncMetaCallback = onSyncMetaChanged;
  if (!fbApp) {
    fbApp = getApps().length > 0 ? getApps()[0] : initializeApp(cfg);
    fbAuth = getAuth(fbApp);
    fbDb = initializeFirestore(fbApp, {
      localCache: persistentLocalCache({
        cacheSizeBytes: FIRESTORE_CACHE_BYTES,
        tabManager: persistentMultipleTabManager()
      })
    });
    fbStorage = isCloudStorageEnabled() ? getStorage(fbApp) : null;

    onSnapshotsInSync(fbDb, () => {
      emitSyncMeta({ hasPendingWrites: false });
    });

    // Complete redirect OAuth if returning from mobile signInWithRedirect
    getRedirectResult(fbAuth).catch(() => {});

    // Handle Firebase Email Magic Link sign-in if present in URL
    if (typeof window !== "undefined" && isSignInWithEmailLink(fbAuth, window.location.href)) {
      const pendingEmail = globalThis.__RANGEVAULT_PENDING_MAGIC_EMAIL__;
      if (pendingEmail) {
        signInWithEmailLink(fbAuth, pendingEmail, window.location.href)
          .then(() => {
            window.history.replaceState({}, document.title, window.location.pathname);
          })
          .catch(() => {});
      }
    }
  }

  onAuthStateChanged(fbAuth, (user) => {
    if (!user) {
      onAuthChanged("");
    } else {
      onAuthChanged(JSON.stringify({
        uid: user.uid,
        displayName: user.displayName || null,
        email: user.email || null
      }));
    }
  });
}

function friendlyAuthError(err) {
  const code = err && err.code ? String(err.code) : "";
  switch (code) {
    case "auth/invalid-credential":
    case "auth/wrong-password":
    case "auth/user-not-found":
      return "Invalid email or password.";
    case "auth/email-already-in-use":
      return "An account with that email already exists.";
    case "auth/weak-password":
      return "Please choose a stronger password (12+ characters recommended).";
    case "auth/popup-closed-by-user":
      return "Sign-in popup was closed before completing.";
    case "auth/network-request-failed":
      return "Network unavailable. Connect once to sign in, then offline mode works automatically.";
    default:
      return "Authentication could not be completed. Please try again.";
  }
}

export function signInWithGoogle(onSuccess, onError) {
  if (!fbAuth) {
    onError("Firebase is not configured.");
    return;
  }
  const provider = new GoogleAuthProvider();
  provider.setCustomParameters({ prompt: "select_account" });
  // Prefer signInWithPopup on both desktop and mobile (avoids mobile third-party storage partitioning),
  // falling back to same-origin signInWithRedirect only when popups are blocked or unsupported.
  signInWithPopup(fbAuth, provider)
    .then(() => onSuccess())
    .catch((err) => {
      const code = err && err.code ? String(err.code) : "";
      if (code === "auth/popup-blocked" || code === "auth/operation-not-supported-in-this-environment") {
        signInWithRedirect(fbAuth, provider)
          .then(() => onSuccess())
          .catch((redirectErr) => onError(friendlyAuthError(redirectErr)));
      } else {
        onError(friendlyAuthError(err));
      }
    });
}

export function signInWithEmail(email, password, onSuccess, onError) {
  if (!fbAuth) { onError("Firebase is not configured."); return; }
  signInWithEmailAndPassword(fbAuth, email, password)
    .then(() => onSuccess())
    .catch((err) => onError(friendlyAuthError(err)));
}

export function signUpWithEmail(email, password, onSuccess, onError) {
  if (!fbAuth) { onError("Firebase is not configured."); return; }
  createUserWithEmailAndPassword(fbAuth, email, password)
    .then(() => onSuccess())
    .catch((err) => onError(friendlyAuthError(err)));
}

export function sendEmailMagicLink(email, onSuccess, onError) {
  if (!fbAuth) { onError("Firebase is not configured."); return; }
  // Keep in-memory only (not localStorage) to adhere to strict storage security rules
  globalThis.__RANGEVAULT_PENDING_MAGIC_EMAIL__ = email;
  sendSignInLinkToEmail(fbAuth, email, {
    url: window.location.origin + window.location.pathname,
    handleCodeInApp: true
  })
    .then(() => onSuccess())
    .catch((err) => onError(friendlyAuthError(err)));
}

export function signOut(onComplete) {
  googlePhotosAccessToken = null;
  googlePhotosTokenExpiry = 0;
  pendingGooglePhotosPicker = null;
  cancelGooglePhotosPicker();
  if (!fbAuth) {
    onComplete();
    return;
  }
  fbSignOut(fbAuth)
    .then(() => {
      onComplete();
      // Trigger clean reload to clear in-memory sensitive state
      if (typeof window !== "undefined") {
        window.location.reload();
      }
    })
    .catch(() => onComplete());
}

function normalizeDocData(docSnap) {
  const data = docSnap.data();
  const out = { ...data, id: docSnap.id };
  if (out.createdAt && typeof out.createdAt.toDate === "function") {
    out.createdAt = out.createdAt.toDate().toISOString();
  }
  if (out.updatedAt && typeof out.updatedAt.toDate === "function") {
    out.updatedAt = out.updatedAt.toDate().toISOString();
  }
  return out;
}

export function subscribeFirearms(userId, onUpdate, onError) {
  if (!fbDb) return () => {};
  const colRef = collection(fbDb, "users", userId, "firearms");
  return onSnapshot(
    colRef,
    { includeMetadataChanges: true },
    (snap) => {
      emitSyncMeta({
        fromCache: snap.metadata.fromCache,
        hasPendingWrites: snap.metadata.hasPendingWrites
      });
      const items = snap.docs.map(normalizeDocData);
      onUpdate(JSON.stringify(items));
    },
    () => onError("Failed to sync firearms.")
  );
}

export function subscribeRanges(userId, onUpdate, onError) {
  if (!fbDb) return () => {};
  const colRef = collection(fbDb, "users", userId, "ranges");
  return onSnapshot(
    colRef,
    { includeMetadataChanges: true },
    (snap) => {
      emitSyncMeta({
        fromCache: snap.metadata.fromCache,
        hasPendingWrites: snap.metadata.hasPendingWrites
      });
      const items = snap.docs.map(normalizeDocData);
      onUpdate(JSON.stringify(items));
    },
    () => onError("Failed to sync ranges.")
  );
}

export function subscribeSessions(userId, limitCount, onUpdate, onError) {
  if (!fbDb) return () => {};
  const col = collection(fbDb, "users", userId, "sessions");
  const q = limitCount > 0
    ? query(col, orderBy("sessionDate", "desc"), fsLimit(limitCount))
    : query(col, orderBy("sessionDate", "desc"));
  return onSnapshot(
    q,
    { includeMetadataChanges: true },
    (snap) => {
      emitSyncMeta({
        fromCache: snap.metadata.fromCache,
        hasPendingWrites: snap.metadata.hasPendingWrites
      });
      const items = snap.docs.map(normalizeDocData);
      onUpdate(JSON.stringify(items));
    },
    () => onError("Failed to sync sessions.")
  );
}

export function savePhotoBlob(userId, photoId, sessionId, dataUrl, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  if (!photoId || !dataUrl) { onSuccess(); return; }
  const ref = doc(fbDb, "users", userId, "session_photos", photoId);
  const p = setDoc(ref, { sessionId, dataUrl, updatedAt: serverTimestamp() });
  if (typeof navigator !== "undefined" && !navigator.onLine) {
    onSuccess();
    return;
  }
  p.then(() => onSuccess()).catch((err) => onError(err?.message || "Failed to save target photo."));
}

export function loadPhotoBlob(userId, photoId, onLoaded, onError) {
  if (!fbDb || !photoId) { onLoaded(""); return; }
  const ref = doc(fbDb, "users", userId, "session_photos", photoId);
  getDoc(ref)
    .then((snap) => {
      const dataUrl = snap.exists() ? (snap.data()?.dataUrl || "") : "";
      onLoaded(dataUrl);
    })
    .catch((err) => onError(err?.message || "Failed to load target photo."));
}

export function deletePhotoBlob(userId, photoId) {
  if (!fbDb || !photoId) return;
  deleteDoc(doc(fbDb, "users", userId, "session_photos", photoId)).catch(() => {});
}

export function subscribeMaintenanceLogs(userId, onUpdate, onError) {
  if (!fbDb) return () => {};
  const q = query(collection(fbDb, "users", userId, "maintenance_logs"), orderBy("serviceDate", "desc"));
  return onSnapshot(
    q,
    { includeMetadataChanges: true },
    (snap) => {
      emitSyncMeta({
        fromCache: snap.metadata.fromCache,
        hasPendingWrites: snap.metadata.hasPendingWrites
      });
      const items = snap.docs.map(normalizeDocData);
      onUpdate(JSON.stringify(items));
    },
    () => onError("Failed to sync maintenance logs.")
  );
}

export function subscribeAmmoBuckets(userId, onUpdate, onError) {
  if (!fbDb) return () => {};
  const q = collection(fbDb, "users", userId, "ammo_buckets");
  return onSnapshot(
    q,
    { includeMetadataChanges: true },
    (snap) => {
      emitSyncMeta({
        fromCache: snap.metadata.fromCache,
        hasPendingWrites: snap.metadata.hasPendingWrites
      });
      const items = snap.docs.map(normalizeDocData);
      onUpdate(JSON.stringify(items));
    },
    () => onError("Failed to sync ammo inventory.")
  );
}

export function saveAmmoBucket(userId, bucketJson, isNew, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  try {
    const bucket = JSON.parse(bucketJson);
    const ref = doc(fbDb, "users", userId, "ammo_buckets", bucket.id);
    const payload = { ...bucket, updatedAt: serverTimestamp() };
    if (isNew || payload.createdAt == null) payload.createdAt = serverTimestamp();
    setDoc(ref, payload).then(() => onSuccess()).catch(() => onError("Failed to save ammo bucket."));
  } catch (_) {
    onError("Invalid ammo bucket payload.");
  }
}

export function deleteAmmoBucket(userId, bucketId, onSuccess, onError) {
  if (!fbDb || !bucketId) { onError("Invalid delete request."); return; }
  deleteDoc(doc(fbDb, "users", userId, "ammo_buckets", bucketId))
    .then(() => onSuccess())
    .catch(() => onError("Failed to delete ammo bucket."));
}

export function saveFirearm(userId, firearmJson, baselineDelta, isNew, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  try {
    const firearm = JSON.parse(firearmJson);
    const ref = doc(fbDb, "users", userId, "firearms", firearm.id);
    const batch = writeBatch(fbDb);
    const resolvedDefault = Boolean(firearm.isDefault && firearm.isActive);
    const isBorrowedOrRented = Boolean(firearm.isBorrowedOrRented);
    const firearmType = firearm.firearmType || "PISTOL";
    if (isNew) {
      batch.set(ref, {
        ...firearm,
        firearmType,
        isDefault: resolvedDefault,
        isBorrowedOrRented,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      });
    } else {
      const updatePayload = {
        name: firearm.name,
        manufacturer: firearm.manufacturer ?? null,
        model: firearm.model ?? null,
        caliber: firearm.caliber,
        firearmType,
        baselineRounds: firearm.baselineRounds,
        cleaningIntervalRounds: firearm.cleaningIntervalRounds,
        attachmentsConfig: firearm.attachmentsConfig || {},
        dryFireClickProfile: firearm.dryFireClickProfile ?? null,
        isActive: firearm.isActive,
        isDefault: resolvedDefault,
        isBorrowedOrRented,
        updatedAt: serverTimestamp()
      };
      if (baselineDelta !== 0) {
        updatePayload.lifetimeRounds = increment(baselineDelta);
      }
      batch.update(ref, updatePayload);
    }
    batch.commit().then(() => onSuccess()).catch(() => onError("Failed to save firearm."));
  } catch (_) {
    onError("Invalid firearm payload.");
  }
}

export function setDefaultFirearmBatch(userId, firearmId, previousDefaultIdsJson, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  try {
    const previousIds = JSON.parse(previousDefaultIdsJson || "[]");
    const batch = writeBatch(fbDb);
    for (const prevId of previousIds) {
      if (prevId && prevId !== firearmId) {
        const prevRef = doc(fbDb, "users", userId, "firearms", prevId);
        batch.update(prevRef, {
          isDefault: false,
          updatedAt: serverTimestamp()
        });
      }
    }
    if (firearmId) {
      const targetRef = doc(fbDb, "users", userId, "firearms", firearmId);
      batch.update(targetRef, {
        isDefault: true,
        updatedAt: serverTimestamp()
      });
    }
    batch.commit().then(() => onSuccess()).catch(() => onError("Failed to update default firearm."));
  } catch (_) {
    onError("Invalid default firearm request.");
  }
}

export function saveSessionBatch(userId, sessionJson, roundDeltasJson, isNew, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  try {
    const session = JSON.parse(sessionJson);
    const deltas = JSON.parse(roundDeltasJson || "{}");
    const batch = writeBatch(fbDb);
    const sessionRef = doc(fbDb, "users", userId, "sessions", session.id);

    const sanitizedPhotos = (session.photos || []).map(({ localPreviewUrl, ...rest }) => rest);
    const payload = {
      ...session,
      photos: sanitizedPhotos,
      updatedAt: serverTimestamp()
    };
    if (isNew) {
      payload.createdAt = serverTimestamp();
    }
    batch.set(sessionRef, payload, { merge: !isNew });

    for (const [firearmId, raw] of Object.entries(deltas)) {
      const lifetimeDelta = typeof raw === "number" ? raw : Number(raw?.lifetime || 0);
      const cleaningDelta = typeof raw === "number" ? raw : Number(raw?.cleaning || 0);
      if (lifetimeDelta !== 0 || cleaningDelta !== 0) {
        const fRef = doc(fbDb, "users", userId, "firearms", firearmId);
        const updates = { updatedAt: serverTimestamp() };
        if (lifetimeDelta !== 0) updates.lifetimeRounds = increment(lifetimeDelta);
        if (cleaningDelta !== 0) updates.roundsSinceCleaning = increment(cleaningDelta);
        batch.update(fRef, updates);
      }
    }

    batch.commit().then(() => onSuccess()).catch(() => onError("Failed to save session."));
  } catch (_) {
    onError("Invalid session payload.");
  }
}

export function deleteSessionBatch(userId, sessionId, roundDeltasJson, photoStoragePathsJson, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  try {
    const deltas = JSON.parse(roundDeltasJson || "{}");
    const paths = JSON.parse(photoStoragePathsJson || "[]");
    const batch = writeBatch(fbDb);
    batch.delete(doc(fbDb, "users", userId, "sessions", sessionId));

    for (const [firearmId, raw] of Object.entries(deltas)) {
      const lifetimeDelta = typeof raw === "number" ? raw : Number(raw?.lifetime || 0);
      const cleaningDelta = typeof raw === "number" ? raw : Number(raw?.cleaning || 0);
      if (lifetimeDelta !== 0 || cleaningDelta !== 0) {
        const fRef = doc(fbDb, "users", userId, "firearms", firearmId);
        const updates = { updatedAt: serverTimestamp() };
        if (lifetimeDelta !== 0) updates.lifetimeRounds = increment(lifetimeDelta);
        if (cleaningDelta !== 0) updates.roundsSinceCleaning = increment(cleaningDelta);
        batch.update(fRef, updates);
      }
    }

    batch.commit()
      .then(() => {
        if (fbStorage && isOnline()) {
          paths.forEach((p) => {
            deleteObject(storageRef(fbStorage, p)).catch(() => {});
          });
        }
        onSuccess();
      })
      .catch(() => onError("Failed to delete session."));
  } catch (_) {
    onError("Invalid delete request.");
  }
}

export function saveMaintenanceBatch(userId, logJson, isNew, updatedRoundsSinceCleaning, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  try {
    const log = JSON.parse(logJson);
    const batch = writeBatch(fbDb);
    const logRef = doc(fbDb, "users", userId, "maintenance_logs", log.id);
    const payload = { ...log, updatedAt: serverTimestamp() };
    if (isNew || payload.createdAt == null) {
      payload.createdAt = serverTimestamp();
    }
    batch.set(logRef, payload);
    if (updatedRoundsSinceCleaning >= 0 && log.firearmId) {
      const fRef = doc(fbDb, "users", userId, "firearms", log.firearmId);
      batch.update(fRef, {
        roundsSinceCleaning: updatedRoundsSinceCleaning,
        updatedAt: serverTimestamp()
      });
    }
    batch.commit().then(() => onSuccess()).catch(() => onError("Failed to save maintenance."));
  } catch (_) {
    onError("Invalid maintenance payload.");
  }
}

export function deleteMaintenanceBatch(userId, logId, firearmId, updatedRoundsSinceCleaning, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  try {
    const batch = writeBatch(fbDb);
    const logRef = doc(fbDb, "users", userId, "maintenance_logs", logId);
    batch.delete(logRef);
    if (updatedRoundsSinceCleaning >= 0 && firearmId) {
      const fRef = doc(fbDb, "users", userId, "firearms", firearmId);
      batch.update(fRef, {
        roundsSinceCleaning: updatedRoundsSinceCleaning,
        updatedAt: serverTimestamp()
      });
    }
    batch.commit().then(() => onSuccess()).catch(() => onError("Failed to delete maintenance."));
  } catch (_) {
    onError("Failed to delete maintenance.");
  }
}

export function commitImportChunk(userId, firearmsJson, sessionsJson, roundIncrementsJson, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  try {
    const firearms = JSON.parse(firearmsJson || "[]");
    const sessions = JSON.parse(sessionsJson || "[]");
    const increments = JSON.parse(roundIncrementsJson || "{}");
    const batch = writeBatch(fbDb);

    for (const f of firearms) {
      const fRef = doc(fbDb, "users", userId, "firearms", f.id);
      const initialDelta = increments[f.id] || 0;
      batch.set(fRef, {
        ...f,
        lifetimeRounds: (f.baselineRounds || 0) + initialDelta,
        roundsSinceCleaning: initialDelta,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      });
      delete increments[f.id];
    }

    for (const s of sessions) {
      const sRef = doc(fbDb, "users", userId, "sessions", s.id);
      batch.set(sRef, {
        ...s,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      });
    }

    for (const [firearmId, delta] of Object.entries(increments)) {
      if (delta !== 0) {
        const fRef = doc(fbDb, "users", userId, "firearms", firearmId);
        batch.update(fRef, {
          lifetimeRounds: increment(delta),
          roundsSinceCleaning: increment(delta),
          updatedAt: serverTimestamp()
        });
      }
    }

    batch.commit().then(() => onSuccess()).catch(() => onError("Failed to commit CSV import batch."));
  } catch (_) {
    onError("Invalid import batch payload.");
  }
}

export function saveRange(userId, rangeJson, isNew, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  try {
    const range = JSON.parse(rangeJson);
    const ref = doc(fbDb, "users", userId, "ranges", range.id);
    const batch = writeBatch(fbDb);
    const payload = {
      id: range.id,
      name: range.name,
      address: range.address ?? null,
      latitude: typeof range.latitude === "number" ? range.latitude : null,
      longitude: typeof range.longitude === "number" ? range.longitude : null,
      radiusFeet: typeof range.radiusFeet === "number" ? Math.max(100, Math.min(5000, Math.round(range.radiusFeet))) : 500,
      mapsUrl: range.mapsUrl ?? null,
      isHome: Boolean(range.isHome),
      autoTrackEnabled: range.isHome ? false : Boolean(range.autoTrackEnabled),
      visitFee: range.isHome ? null : (typeof range.visitFee === "number" && range.visitFee >= 0 && range.visitFee <= 10000 ? range.visitFee : null),
      notes: range.notes ?? null,
      updatedAt: serverTimestamp()
    };
    if (isNew) {
      payload.createdAt = serverTimestamp();
    }
    batch.set(ref, payload, { merge: !isNew });
    batch.commit().then(() => onSuccess()).catch(() => onError("Failed to save range."));
  } catch (_) {
    onError("Invalid range payload.");
  }
}

export function deleteRange(userId, rangeId, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  if (!rangeId || rangeId === "home") {
    onError("The Home location cannot be deleted.");
    return;
  }
  const batch = writeBatch(fbDb);
  batch.delete(doc(fbDb, "users", userId, "ranges", rangeId));
  batch.commit().then(() => onSuccess()).catch(() => onError("Failed to delete range."));
}

export function renameRangeSessionsBatch(userId, rangeId, newRangeName, sessionIdsJson, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  (async () => {
    try {
      const ids = JSON.parse(sessionIdsJson || "[]").filter((s) => typeof s === "string" && s.length > 0);
      for (let i = 0; i < ids.length; i += 400) {
        const chunk = ids.slice(i, i + 400);
        const batch = writeBatch(fbDb);
        for (const sid of chunk) {
          const sRef = doc(fbDb, "users", userId, "sessions", sid);
          batch.update(sRef, {
            rangeId,
            location: newRangeName,
            updatedAt: serverTimestamp()
          });
        }
        await batch.commit();
      }
      onSuccess();
    } catch (_) {
      onError("Failed to update linked sessions.");
    }
  })();
}

function formatPhotonAddress(props) {
  if (!props || typeof props !== "object") return "";
  const streetLine = [props.housenumber, props.street].filter(Boolean).join(" ").trim();
  const parts = [streetLine, props.city || props.town || props.village, props.state, props.postcode]
    .filter((v) => typeof v === "string" && v.trim().length > 0);
  if (parts.length > 0) return parts.join(", ");
  return [props.name, props.county, props.country].filter(Boolean).join(", ");
}

export function searchAddress(queryText, onResults, onError) {
  const trimmed = (queryText || "").trim();
  if (!trimmed) {
    onResults("[]");
    return;
  }
  (async () => {
    const combined = [];
    const seen = new Set();
    const pushUnique = (item) => {
      if (!item || !Number.isFinite(item.latitude) || !Number.isFinite(item.longitude)) return;
      const key = `${item.latitude.toFixed(4)},${item.longitude.toFixed(4)}`;
      if (seen.has(key)) return;
      seen.add(key);
      combined.push(item);
    };

    let hadSuccess = false;

    // 1. Photon fuzzy POI + street search (great for business names like "Reed's Indoor Range")
    try {
      const pRes = await fetch(`https://photon.komoot.io/api/?limit=6&lang=en&q=${encodeURIComponent(trimmed)}`, {
        headers: { "Accept": "application/json" }
      });
      if (pRes.ok) {
        hadSuccess = true;
        const pData = await pRes.json();
        const features = Array.isArray(pData && pData.features) ? pData.features : [];
        for (const f of features) {
          const coords = f && f.geometry && Array.isArray(f.geometry.coordinates) ? f.geometry.coordinates : null;
          if (!coords || coords.length < 2) continue;
          const lon = parseFloat(coords[0]);
          const lat = parseFloat(coords[1]);
          const props = (f && f.properties) || {};
          const addr = formatPhotonAddress(props);
          const name = (typeof props.name === "string" && props.name.trim()) ? props.name.trim() : (addr || trimmed);
          pushUnique({ displayName: name, address: addr || name, latitude: lat, longitude: lon });
        }
      }
    } catch (_) {
      // Fall through to Nominatim
    }

    // 2. Nominatim fallback (especially strong for exact US street addresses)
    if (combined.length < 3) {
      try {
        const nRes = await fetch(
          `https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=5&q=${encodeURIComponent(trimmed)}`,
          { headers: { "Accept": "application/json" } }
        );
        if (nRes.ok) {
          hadSuccess = true;
          const rows = await nRes.json();
          for (const r of (Array.isArray(rows) ? rows : [])) {
            const lat = parseFloat(r.lat);
            const lon = parseFloat(r.lon);
            const display = String(r.display_name || "").trim();
            const name = String(r.name || "").trim() || display.split(",")[0] || trimmed;
            pushUnique({ displayName: name, address: display, latitude: lat, longitude: lon });
          }
        }
      } catch (_) {
        // Ignore if Photon already succeeded
      }
    }

    if (!hadSuccess && combined.length === 0) {
      onError("Address search unavailable offline. Paste a Google Maps link or use Current GPS instead.");
      return;
    }
    onResults(JSON.stringify(combined.slice(0, 6)));
  })();
}

export function openExternalUrl(url) {
  if (typeof window === "undefined" || !url) return;
  if (/^tel:/i.test(url)) {
    window.location.href = url;
    return;
  }
  if (!/^https?:\/\//i.test(url)) return;
  window.open(url, "_blank", "noopener,noreferrer");
}

export function getLocalBoolPref(key, defaultValue) {
  try {
    const raw = window.localStorage.getItem(`rv_flag_${key}`);
    if (raw === null) return Boolean(defaultValue);
    return raw === "true";
  } catch (_) {
    return Boolean(defaultValue);
  }
}

export function setLocalBoolPref(key, value) {
  try {
    window.localStorage.setItem(`rv_flag_${key}`, value ? "true" : "false");
  } catch (_) {}
}

export function getLocalStringPref(key, defaultValue) {
  try {
    const raw = window.localStorage.getItem(`rv_str_${key}`);
    return raw === null ? String(defaultValue || "") : String(raw);
  } catch (_) {
    return String(defaultValue || "");
  }
}

export function setLocalStringPref(key, value) {
  try {
    window.localStorage.setItem(`rv_str_${key}`, String(value ?? ""));
  } catch (_) {}
}

export function getDeviceLanguageCode() {
  try {
    const lang = (navigator.languages && navigator.languages[0]) || navigator.language || "en";
    return String(lang).split(/[-_]/)[0].toLowerCase() || "en";
  } catch (_) {
    return "en";
  }
}

export function getDeviceRegionCode() {
  try {
    const lang = (navigator.languages && navigator.languages[0]) || navigator.language || "";
    const parts = String(lang).split(/[-_]/);
    if (parts.length >= 2) {
      const region = parts.slice(1).find((p) => /^[A-Za-z]{2}$/.test(p));
      if (region) return region.toUpperCase();
    }
    return "";
  } catch (_) {
    return "";
  }
}

export function getDeviceMeasurementSystem() {
  try {
    const lang = (navigator.languages && navigator.languages[0]) || navigator.language || "";
    if (!lang || typeof Intl === "undefined" || typeof Intl.Locale !== "function") return "";
    const loc = new Intl.Locale(String(lang));
    const ms = loc.measurementSystem || (typeof loc.getMeasurementSystem === "function" ? loc.getMeasurementSystem() : "");
    if (ms === "metric") return "metric";
    if (ms === "ussystem" || ms === "uksystem") return "imperial";
    return "";
  } catch (_) {
    return "";
  }
}

function haversineMiles(lat1, lon1, lat2, lon2) {
  const toRad = (deg) => (deg * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLon = toRad(lon2 - lon1);
  const a =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
  return 3958.7613 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

export function findNearbyRanges(latitude, longitude, radiusMiles, onResults, onError) {
  (async () => {
    const safeMiles = Math.max(5, Math.min(100, Number(radiusMiles) || 50));
    const dLat = safeMiles / 69.0;
    const cosLat = Math.max(0.15, Math.cos((latitude * Math.PI) / 180));
    const dLon = safeMiles / (69.0 * cosLat);
    const minLat = Math.max(-89.9, latitude - dLat);
    const maxLat = Math.min(89.9, latitude + dLat);
    const minLon = Math.max(-179.9, longitude - dLon);
    const maxLon = Math.min(179.9, longitude + dLon);
    const photonBbox = `${minLon.toFixed(4)},${minLat.toFixed(4)},${maxLon.toFixed(4)},${maxLat.toFixed(4)}`;
    const overpassBbox = `${minLat.toFixed(4)},${minLon.toFixed(4)},${maxLat.toFixed(4)},${maxLon.toFixed(4)}`;

    const combined = [];
    const seenCoords = new Set();
    const seenNames = new Set();
    let hadSuccess = false;

    const excludedOsmKeys = new Set(["highway", "waterway", "natural", "place", "boundary", "railway"]);
    const excludedOsmValues = new Set(["pier", "ruins", "footway", "residential", "unclassified", "road", "path", "track", "street"]);

    const isExcluded = (name, osmKey = "", osmValue = "") => {
      if (excludedOsmKeys.has(String(osmKey).toLowerCase())) return true;
      if (excludedOsmValues.has(String(osmValue).toLowerCase())) return true;
      const lower = `${name} ${osmKey} ${osmValue}`.toLowerCase();
      return (
        lower.includes("golf") ||
        lower.includes("driving range") ||
        lower.includes("archery") ||
        lower.includes("paintball") ||
        lower.includes("airsoft") ||
        lower.includes("laser tag") ||
        lower.includes("nerf") ||
        lower.includes("bb gun") ||
        lower.includes("bb  gun") ||
        lower.includes("pier") ||
        lower.includes("ruins") ||
        lower.includes("bocce") ||
        /\broad\b|\bstreet\b|\bavenue\b|\bdrive\b|\blane\b|\btrail\b/i.test(name)
      );
    };

    const pushUnique = (name, address, lat, lon, osmKey = "", osmValue = "") => {
      const cleanName = (name || "").trim();
      if (!cleanName || !Number.isFinite(lat) || !Number.isFinite(lon) || isExcluded(cleanName, osmKey, osmValue)) return;
      const distMi = haversineMiles(latitude, longitude, lat, lon);
      if (distMi > safeMiles) return;
      const coordKey = `${Math.trunc(lat * 800)},${Math.trunc(lon * 800)}`;
      const nameKey = cleanName.toLowerCase().replace(/[^a-z0-9]/g, "");
      if (seenCoords.has(coordKey) || (nameKey.length >= 5 && seenNames.has(nameKey))) return;
      seenCoords.add(coordKey);
      if (nameKey.length >= 5) seenNames.add(nameKey);
      combined.push({
        displayName: cleanName,
        address: (address || "").trim() || `${lat.toFixed(4)}, ${lon.toFixed(4)}`,
        latitude: lat,
        longitude: lon,
        distanceMiles: Math.round(distMi * 10) / 10
      });
    };

    const fetchWithTimeout = async (url, timeoutMs) => {
      const controller = typeof AbortController !== "undefined" ? new AbortController() : null;
      const timer = controller ? setTimeout(() => controller.abort(), timeoutMs) : null;
      try {
        return await fetch(url, {
          headers: { Accept: "application/json" },
          signal: controller ? controller.signal : undefined
        });
      } finally {
        if (timer) clearTimeout(timer);
      }
    };

    const formatNominatimAddr = (row) => {
      const a = row?.address || {};
      const streetLine = [a.house_number, a.road].filter(Boolean).join(" ");
      const city = a.city || a.town || a.village || a.hamlet || a.municipality || "";
      const built = [streetLine, city, a.state, a.postcode].filter(Boolean).join(", ");
      return built || String(row?.display_name || "").split(",").slice(1, 5).map((s) => s.trim()).filter(Boolean).join(", ");
    };

    // 1. Primary: Nominatim bounded viewbox search (fast CDN, CORS *, reliable when Photon/Overpass rate-limit)
    const nominatimViewbox = `${minLon.toFixed(4)},${maxLat.toFixed(4)},${maxLon.toFixed(4)},${minLat.toFixed(4)}`;
    const nominatimTerms = [
      "rifle and pistol range",
      "indoor shooting range",
      "rod & gun club",
      "shooting range",
      "gun club"
    ];
    for (const term of nominatimTerms) {
      try {
        const nRes = await fetchWithTimeout(
          `https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&bounded=1&viewbox=${encodeURIComponent(nominatimViewbox)}&limit=15&q=${encodeURIComponent(term)}`,
          7000
        );
        if (nRes.ok) {
          hadSuccess = true;
          const rows = await nRes.json();
          for (const r of Array.isArray(rows) ? rows : []) {
            const name = String(r?.name || "").trim();
            if (!name) continue;
            pushUnique(
              name,
              formatNominatimAddr(r),
              parseFloat(r.lat),
              parseFloat(r.lon),
              r.class || r.category || "",
              r.type || ""
            );
          }
        }
      } catch (_) {}
    }

    // 2. Secondary enrichment: opportunistic Photon + Overpass in parallel (short 4.5s timeout so outages never stall)
    const extraTasks = [
      ...["shooting range", "rifle pistol range"].map(async (term) => {
        const pRes = await fetchWithTimeout(
          `https://photon.komoot.io/api/?limit=15&lang=en&bbox=${encodeURIComponent(photonBbox)}&lat=${latitude}&lon=${longitude}&q=${encodeURIComponent(term)}`,
          4500
        );
        if (!pRes.ok) return;
        hadSuccess = true;
        const pData = await pRes.json();
        for (const f of pData.features || []) {
          const coords = f?.geometry?.coordinates;
          const props = f?.properties || {};
          if (!coords || coords.length < 2 || !props.name) continue;
          const streetLine = [props.housenumber, props.street].filter(Boolean).join(" ");
          const city = props.city || props.town || props.village || "";
          const addr = [streetLine, city, props.state, props.postcode].filter(Boolean).join(", ");
          pushUnique(props.name, addr, Number(coords[1]), Number(coords[0]), props.osm_key || "", props.osm_value || "");
        }
      }),
      (async () => {
        const q = `[out:json][timeout:4][bbox:${overpassBbox}];(nwr["sport"="shooting"];nwr["club"="shooting"];nwr["amenity"="shooting_range"];nwr["leisure"="shooting_ground"];);out center tags 60;`;
        const oRes = await fetchWithTimeout(
          `https://overpass-api.de/api/interpreter?data=${encodeURIComponent(q)}`,
          4500
        );
        if (!oRes.ok) return;
        hadSuccess = true;
        const oData = await oRes.json();
        for (const el of oData.elements || []) {
          const lat = el.lat ?? el.center?.lat;
          const lon = el.lon ?? el.center?.lon;
          const t = el.tags || {};
          if (!t.name) continue;
          const streetLine = [t["addr:housenumber"], t["addr:street"]].filter(Boolean).join(" ");
          const addr = [streetLine, t["addr:city"], t["addr:state"], t["addr:postcode"]].filter(Boolean).join(", ");
          pushUnique(t.name, addr, Number(lat), Number(lon), "", t.sport || "");
        }
      })()
    ];

    await Promise.allSettled(extraTasks);

    combined.sort((a, b) => (a.distanceMiles ?? 999) - (b.distanceMiles ?? 999));
    if (!hadSuccess && combined.length === 0) {
      onError("Could not search nearby ranges right now. Check your connection or add a range manually.");
    } else {
      onResults(JSON.stringify(combined.slice(0, 30)));
    }
  })();
}

export function getCurrentLocation(onLocation, onError) {
  if (typeof navigator === "undefined" || !navigator.geolocation) {
    onError("Geolocation is not supported by this browser.");
    return;
  }
  navigator.geolocation.getCurrentPosition(
    (pos) => {
      onLocation(pos.coords.latitude, pos.coords.longitude);
    },
    (err) => {
      if (err && err.code === 1) {
        onError("Location permission denied. Allow location access in your browser or paste a Google Maps link.");
      } else {
        onError("Could not determine current GPS location. Try again or paste a Google Maps link.");
      }
    },
    { enableHighAccuracy: true, timeout: 12000, maximumAge: 30000 }
  );
}

export function updateSessionPhotoUploaded(userId, sessionId, photoId, downloadUrl, onComplete) {
  if (!fbDb) { onComplete(); return; }
  const sessionRef = doc(fbDb, "users", userId, "sessions", sessionId);
  getDoc(sessionRef)
    .then((snap) => {
      if (!snap.exists()) return;
      const data = snap.data();
      const updatedPhotos = (data.photos || []).map((p) =>
        p.photoId === photoId ? { ...p, downloadUrl, uploadStatus: "UPLOADED" } : p
      );
      return updateDoc(sessionRef, { photos: updatedPhotos, updatedAt: serverTimestamp() });
    })
    .finally(() => onComplete());
}

export function deleteUserAccount(userId, onSuccess, onError) {
  if (!fbAuth || !fbDb || !fbAuth.currentUser) {
    onError("No active signed-in account found.");
    return;
  }
  const user = fbAuth.currentUser;
  const subcollections = ["firearms", "ranges", "sessions", "session_photos", "maintenance_logs", "ammo_buckets", "preferences"];

  (async () => {
    try {
      const refs = [];
      for (const colName of subcollections) {
        const snap = await getDocs(collection(fbDb, "users", userId, colName));
        snap.forEach((d) => refs.push(d.ref));
      }
      for (let i = 0; i < refs.length; i += 400) {
        const batch = writeBatch(fbDb);
        const slice = refs.slice(i, i + 400);
        slice.forEach((r) => batch.delete(r));
        await batch.commit();
      }
      try { await clearPendingPhotoRecords(); } catch (_) {}
      await deleteUser(user);
      onSuccess();
    } catch (err) {
      const code = String(err?.code || "");
      const msg = String(err?.message || "");
      if (code.includes("requires-recent-login") || msg.toLowerCase().includes("recent")) {
        onError("For security, please sign out and sign back in, then tap Delete Account again.");
      } else {
        onError(msg || "Could not delete account.");
      }
    }
  })();
}

// --- Dry-Fire Par Timer Audio Tone & Local-Only Mic Click Detection ---

let dryFireToneCtx = null;
let dryFireMicStream = null;
let dryFireMicCtx = null;
let dryFireMicInterval = null;
let dryFireMicSensitivity = 0.65;
let dryFireToneBlankingUntilMs = 0;

export function prepareTimerAudio(_micEnabled) {
  try {
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return;
    if (!dryFireToneCtx) dryFireToneCtx = new AudioCtx({ latencyHint: "interactive" });
    if (dryFireToneCtx.state === "suspended") {
      dryFireToneCtx.resume().catch(() => {});
    }
  } catch (_) {}
}

export function stopTimerAudio() {
  // Keep Web AudioContext alive so Safari doesn't require a fresh user gesture on next run
}

export function playTimerTone(frequencyHz, durationMs, onStarted) {
  const notifyStarted = () => {
    try {
      if (typeof onStarted === "function") onStarted();
    } catch (_) {}
  };
  try {
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) {
      notifyStarted();
      return;
    }
    if (!dryFireToneCtx) dryFireToneCtx = new AudioCtx({ latencyHint: "interactive" });
    const startOsc = () => {
      const safeFreq = Math.max(300, Math.min(6000, Number(frequencyHz) || 2400));
      const safeMs = Math.max(40, Math.min(1200, Number(durationMs) || 200));
      const safeSec = safeMs / 1000;
      const outLatencyMs = Math.min(
        250,
        Math.max(0, Math.round(((dryFireToneCtx.baseLatency || 0) + (dryFireToneCtx.outputLatency || 0)) * 1000))
      );
      dryFireToneBlankingUntilMs = Math.max(dryFireToneBlankingUntilMs, Date.now() + outLatencyMs + safeMs + 100);
      const now = dryFireToneCtx.currentTime;
      const osc = dryFireToneCtx.createOscillator();
      const gain = dryFireToneCtx.createGain();
      osc.type = "sine";
      osc.frequency.setValueAtTime(safeFreq, now);
      gain.gain.setValueAtTime(0.0001, now);
      gain.gain.linearRampToValueAtTime(0.45, now + 0.008);
      gain.gain.setValueAtTime(0.45, Math.max(now + 0.01, now + safeSec - 0.012));
      gain.gain.linearRampToValueAtTime(0.0001, now + safeSec);
      osc.connect(gain);
      gain.connect(dryFireToneCtx.destination);
      osc.start(now);
      osc.stop(now + safeSec + 0.015);
      if (outLatencyMs > 5) {
        setTimeout(notifyStarted, outLatencyMs);
      } else {
        notifyStarted();
      }
    };
    if (dryFireToneCtx.state === "suspended") {
      dryFireToneCtx.resume().then(startOsc).catch(notifyStarted);
    } else {
      startOsc();
    }
  } catch (_) {
    notifyStarted();
  }
}

let dryFireMicOnLevel = null;
let dryFireMicOnSpikeJson = null;
let dryFireMicOnError = null;

export function startDryFireMicListener(sensitivity, onLevel, onSpikeJson, onError) {
  dryFireMicSensitivity = Math.max(0, Math.min(1, Number(sensitivity) || 0.65));
  dryFireMicOnLevel = onLevel;
  dryFireMicOnSpikeJson = onSpikeJson;
  dryFireMicOnError = onError;
  if (dryFireMicInterval) {
    // Already running — sensitivity & callbacks updated live
    return;
  }
  if (typeof navigator === "undefined" || !navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
    onError("Microphone access is not available in this browser.");
    return;
  }
  (async () => {
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: {
          echoCancellation: false,
          noiseSuppression: false,
          autoGainControl: false
        }
      });
      stopDryFireMicListener();
      dryFireMicOnLevel = onLevel;
      dryFireMicOnSpikeJson = onSpikeJson;
      dryFireMicOnError = onError;
      dryFireMicStream = stream;
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      const ctx = new AudioCtx();
      dryFireMicCtx = ctx;
      const src = ctx.createMediaStreamSource(stream);
      const analyser = ctx.createAnalyser();
      analyser.fftSize = 1024;
      analyser.smoothingTimeConstant = 0.0;
      src.connect(analyser);

      const buf = new Float32Array(analyser.fftSize);
      const freqBuf = new Float32Array(analyser.frequencyBinCount);
      const startedAt = Date.now();
      let lastSpikeAt = 0;
      let lastLevelAt = 0;
      let displayPeak = 0;

      dryFireMicInterval = setInterval(() => {
        if (!dryFireMicStream) return;
        analyser.getFloatTimeDomainData(buf);
        let peak = 0;
        let sumSq = 0;
        for (let i = 0; i < buf.length; i++) {
          const s = buf[i];
          const a = Math.abs(s);
          if (a > peak) peak = a;
          sumSq += s * s;
        }
        const rms = Math.max(1e-5, Math.sqrt(sumSq / buf.length));
        const crestFactor = peak / rms;
        const now = Date.now();
        if (now < dryFireToneBlankingUntilMs) return;

        // Smooth 200ms peak-hold decay for meter visibility
        const rawLvl = Math.max(0, Math.min(1, peak / 0.45));
        displayPeak = rawLvl >= displayPeak ? rawLvl : Math.max(rawLvl, displayPeak * 0.90);

        if (now - startedAt > 250 &&
            now - lastSpikeAt > 180 &&
            peak >= 0.020 &&
            crestFactor >= 2.35) {
          lastSpikeAt = now;
          analyser.getFloatFrequencyData(freqBuf);
          const binHz = ctx.sampleRate / analyser.fftSize;
          const bands = new Array(16).fill(0);
          let totalE = 1e-12, lowE = 0, hi5E = 0, hi10E = 0, hi12E = 0, centNum = 0;
          // Scale Web Audio dBFS bins to approximate 512-sample FFT energy scale
          const scale = 512 * 0.5;
          for (let k = 1; k < freqBuf.length; k++) {
            const f = k * binHz;
            const db = freqBuf[k];
            const mag = Number.isFinite(db) ? Math.pow(10, db / 20) * scale : 0;
            const e = mag * mag;
            totalE += e;
            centNum += f * e;
            const b = Math.min(15, Math.floor(f / 1000));
            bands[b] += e;
            if (f < 2500) lowE += e;
            if (f >= 5000) hi5E += e;
            if (f >= 10000) hi10E += e;
            if (f >= 12000) hi12E += e;
          }
          const rawNorm = bands.map(v => v / totalE);
          const l2 = Math.sqrt(rawNorm.reduce((a, b) => a + b * b, 1e-12));
          const bandSpectrum = rawNorm.map(v => v / l2);
          const spike = {
            peak,
            crestFactor,
            centroidHz: centNum / totalE,
            hiLoRatio: hi5E / Math.max(1e-9, lowE),
            pct10k: hi10E / totalE,
            pct12k: hi12E / totalE,
            abs10k: Math.sqrt(hi10E),
            abs12k: Math.sqrt(hi12E),
            dur20Ms: 12,
            bandSpectrum
          };
          try { dryFireMicOnSpikeJson?.(JSON.stringify(spike)); } catch (_) {}
        }

        if (now - lastLevelAt >= 40) {
          lastLevelAt = now;
          try { dryFireMicOnLevel?.(displayPeak); } catch (_) {}
        }
      }, 12);
    } catch (err) {
      stopDryFireMicListener();
      dryFireMicOnError?.(err?.message || "Microphone permission denied. You can still use Par-Time-Only mode.");
    }
  })();
}

export function stopDryFireMicListener() {
  if (dryFireMicInterval) {
    clearInterval(dryFireMicInterval);
    dryFireMicInterval = null;
  }
  if (dryFireMicStream) {
    try { dryFireMicStream.getTracks().forEach((t) => t.stop()); } catch (_) {}
    dryFireMicStream = null;
  }
  if (dryFireMicCtx) {
    try { dryFireMicCtx.close(); } catch (_) {}
    dryFireMicCtx = null;
  }
}

let screenWakeLock = null;

export function setKeepScreenOn(enabled) {
  if (typeof navigator === "undefined" || !navigator.wakeLock) return;
  if (enabled) {
    if (screenWakeLock) return;
    navigator.wakeLock.request("screen")
      .then((sentinel) => {
        screenWakeLock = sentinel;
        sentinel.addEventListener("release", () => {
          if (screenWakeLock === sentinel) screenWakeLock = null;
        });
      })
      .catch(() => {});
  } else if (screenWakeLock) {
    const sentinel = screenWakeLock;
    screenWakeLock = null;
    try { sentinel.release().catch(() => {}); } catch (_) {}
  }
}

export function getDeviceInfoSummary() {
  if (typeof navigator === "undefined") return "Web PWA";
  return (navigator.userAgent || "Web PWA").slice(0, 160);
}

export function submitDryFireReport(reportId, reportJson, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  let payload;
  try {
    payload = JSON.parse(reportJson);
  } catch (e) {
    onError("Invalid report payload");
    return;
  }
  payload.serverCreatedAt = serverTimestamp();
  const docId = reportId || generateUuid();
  setDoc(doc(fbDb, "dry_fire_reports", docId), payload)
    .then(() => onSuccess())
    .catch((err) => onError(err?.message || "Failed to send click report."));
}

export function fetchDryFireModelBetaFlag(userId, onResult) {
  if (!fbDb || !userId) { onResult(false); return; }
  getDoc(doc(fbDb, "users", userId))
    .then((snap) => onResult(Boolean(snap.exists() && snap.data()?.dryFireModelBeta === true)))
    .catch(() => onResult(false));
}

export function subscribeUserPreferences(userId, onUpdate) {
  if (!fbDb || !userId) { return () => {}; }
  return onSnapshot(
    doc(fbDb, "users", userId, "preferences", "profile"),
    (snap) => {
      const d = snap.exists() ? (snap.data() || {}) : {};
      const hand = typeof d.shooterHandedness === "string" ? d.shooterHandedness.trim() : "";
      const units = typeof d.measurementSystem === "string" ? d.measurementSystem.trim() : "";
      onUpdate(`${hand}|${units}`);
    },
    () => {}
  );
}

export function saveShooterHandednessPref(userId, handednessKey, updatedAt) {
  if (!fbDb || !userId) { return; }
  setDoc(
    doc(fbDb, "users", userId, "preferences", "profile"),
    { shooterHandedness: handednessKey, updatedAt },
    { merge: true }
  ).catch(() => {});
}

export function saveMeasurementSystemPref(userId, systemKey, updatedAt) {
  if (!fbDb || !userId) { return; }
  setDoc(
    doc(fbDb, "users", userId, "preferences", "profile"),
    { measurementSystem: systemKey, updatedAt },
    { merge: true }
  ).catch(() => {});
}

export function subscribePartnerPreference(userId, onUpdate) {
  if (!fbDb || !userId) { return () => {}; }
  return onSnapshot(
    doc(fbDb, "users", userId, "preferences", "partner"),
    (snap) => {
      const raw = snap.exists() && typeof snap.data()?.partnerJson === "string"
        ? snap.data().partnerJson.trim()
        : "";
      onUpdate(raw);
    },
    () => {}
  );
}

export function savePartnerPreference(userId, partnerJson, trialCode, trialEndsAt, updatedAt, onSuccess, onError) {
  if (!fbDb || !userId) {
    if (onSuccess) onSuccess();
    return;
  }
  const payload = { partnerJson, updatedAt };
  if (trialCode) payload.partnerTrialCode = trialCode;
  if (trialEndsAt) payload.partnerTrialEndsAt = trialEndsAt;
  setDoc(doc(fbDb, "users", userId, "preferences", "partner"), payload, { merge: true })
    .then(() => { if (onSuccess) onSuccess(); })
    .catch((err) => { if (onError) onError(err?.message || "Could not save partner preference."); });
}

export function fetchPartnerShop(code, onResult) {
  if (!fbDb || !code) {
    onResult("");
    return;
  }
  getDoc(doc(fbDb, "partner_shops", code))
    .then((snap) => {
      if (!snap.exists()) {
        onResult("");
        return;
      }
      const data = snap.data() || {};
      if (data.active === false) {
        onResult("");
        return;
      }
      const obj = {
        code: typeof data.code === "string" && data.code ? data.code : code,
        name: typeof data.name === "string" ? data.name : "",
        city: typeof data.city === "string" ? data.city : "",
        tagline: typeof data.tagline === "string" ? data.tagline : "",
        trialDays: typeof data.trialDays === "number" ? data.trialDays : 90,
        active: true
      };
      if (typeof data.phone === "string") obj.phone = data.phone;
      if (typeof data.address === "string") obj.address = data.address;
      if (typeof data.website === "string") obj.website = data.website;
      if (typeof data.mapsUrl === "string") obj.mapsUrl = data.mapsUrl;
      onResult(JSON.stringify(obj));
    })
    .catch(() => onResult(""));
}

export function recordPartnerRedemption(shopCode, redeemedDate, platform) {
  if (!fbDb || !shopCode || !redeemedDate) return;
  const safePlatform = ["android", "ios", "web"].includes(String(platform).toLowerCase())
    ? String(platform).toLowerCase()
    : "web";
  addDoc(collection(fbDb, "partner_redemptions"), {
    shopCode,
    redeemedDate,
    platform: safePlatform
  }).catch(() => {});
}

export function callParseAmmoAi(requestJson, onSuccess, onError) {
  const user = fbAuth && fbAuth.currentUser;
  if (!user) {
    onError(401, "Sign in required for Smart AI parsing.");
    return;
  }
  user.getIdToken(false)
    .then((token) =>
      fetch("/api/parse-ammo", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "Authorization": `Bearer ${token}`
        },
        body: requestJson
      })
    )
    .then(async (res) => {
      const body = await res.text();
      if (res.ok) {
        onSuccess(body);
      } else {
        onError(res.status, body || `HTTP ${res.status}`);
      }
    })
    .catch((err) => onError(0, (err && err.message) || "Network error."));
}

export function callReportAmmoParse(requestJson, onSuccess, onError) {
  const user = fbAuth && fbAuth.currentUser;
  if (!user) {
    onError("Sign in required.");
    return;
  }
  user.getIdToken(false)
    .then((token) =>
      fetch("/api/report-ammo", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "Authorization": `Bearer ${token}`
        },
        body: requestJson
      })
    )
    .then((res) => {
      if (res.ok) onSuccess();
      else onError(`HTTP ${res.status}`);
    })
    .catch((err) => onError((err && err.message) || "Network error."));
}
