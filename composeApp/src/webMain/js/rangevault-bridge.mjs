import { initializeApp, getApps } from "firebase/app";
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  signInWithEmailAndPassword,
  createUserWithEmailAndPassword,
  sendSignInLinkToEmail,
  isSignInWithEmailLink,
  signInWithEmailLink,
  onAuthStateChanged,
  signOut as fbSignOut
} from "firebase/auth";
import {
  initializeFirestore,
  persistentLocalCache,
  persistentMultipleTabManager,
  collection,
  doc,
  query,
  orderBy,
  onSnapshot,
  onSnapshotsInSync,
  writeBatch,
  increment,
  serverTimestamp,
  getDoc,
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
  const scale = Math.min(1, 960 / Math.max(width, height));
  const ec = document.createElement("canvas");
  ec.width = Math.max(1, Math.round(width * scale));
  ec.height = Math.max(1, Math.round(height * scale));
  ec.getContext("2d").drawImage(sourceCanvas, 0, 0, ec.width, ec.height);
  return ec.toDataURL("image/jpeg", 0.82);
}

function compressImageToWebP(file) {
  return new Promise((resolve, reject) => {
    const allowed = ["image/jpeg", "image/png", "image/webp", "image/heic", "image/heif", "image/avif"];
    if (!file.type || file.type === "image/svg+xml" || (!file.type.startsWith("image/") && !allowed.includes(file.type))) {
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

export function captureAndQueuePhoto(userId, sessionId, onCaptured, onError) {
  const input = document.createElement("input");
  input.type = "file";
  input.accept = "image/jpeg,image/png,image/webp";
  input.style.display = "none";

  input.addEventListener("change", async () => {
    const file = input.files && input.files[0];
    input.remove();
    if (!file) return;
    try {
      const { blob, previewDataUrl, thumbnailDataUrl, mimeType, cvResult } = await compressImageToWebP(file);
      const photoId = generateUuid();
      const storagePath = `users/${userId}/sessions/${sessionId}/${photoId}.webp`;
      await putPendingPhotoRecord({
        photoId,
        userId,
        sessionId,
        storagePath,
        mimeType,
        blob,
        createdAt: Date.now()
      });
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
      onError(err && err.message ? err.message : "Unable to capture photo.");
    }
  });

  document.body.appendChild(input);
  input.click();
}

export function getPendingPhotoCount(onCount) {
  getAllPendingPhotoRecords()
    .then((records) => onCount(records.length))
    .catch(() => onCount(0));
}

export function deletePendingPhoto(photoId) {
  deletePendingPhotoRecord(photoId).catch(() => {});
}

export function flushPendingPhotos(userId, onUploaded, onPendingCountChanged) {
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
    fbStorage = getStorage(fbApp);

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

export function subscribeSessions(userId, onUpdate, onError) {
  if (!fbDb) return () => {};
  const q = query(collection(fbDb, "users", userId, "sessions"), orderBy("sessionDate", "desc"));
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

export function saveFirearm(userId, firearmJson, baselineDelta, isNew, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  try {
    const firearm = JSON.parse(firearmJson);
    const ref = doc(fbDb, "users", userId, "firearms", firearm.id);
    const batch = writeBatch(fbDb);
    if (isNew) {
      batch.set(ref, {
        ...firearm,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      });
    } else {
      const updatePayload = {
        name: firearm.name,
        manufacturer: firearm.manufacturer ?? null,
        model: firearm.model ?? null,
        caliber: firearm.caliber,
        baselineRounds: firearm.baselineRounds,
        cleaningIntervalRounds: firearm.cleaningIntervalRounds,
        attachmentsConfig: firearm.attachmentsConfig || {},
        isActive: firearm.isActive,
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

    for (const [firearmId, delta] of Object.entries(deltas)) {
      if (delta !== 0) {
        const fRef = doc(fbDb, "users", userId, "firearms", firearmId);
        batch.update(fRef, {
          lifetimeRounds: increment(delta),
          roundsSinceCleaning: increment(delta),
          updatedAt: serverTimestamp()
        });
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

    for (const [firearmId, delta] of Object.entries(deltas)) {
      if (delta !== 0) {
        const fRef = doc(fbDb, "users", userId, "firearms", firearmId);
        batch.update(fRef, {
          lifetimeRounds: increment(delta),
          roundsSinceCleaning: increment(delta),
          updatedAt: serverTimestamp()
        });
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

export function logMaintenanceBatch(userId, logJson, resetCleaningCounter, onSuccess, onError) {
  if (!fbDb) { onError("Firestore unavailable"); return; }
  try {
    const log = JSON.parse(logJson);
    const batch = writeBatch(fbDb);
    const logRef = doc(fbDb, "users", userId, "maintenance_logs", log.id);
    batch.set(logRef, {
      ...log,
      createdAt: serverTimestamp()
    });
    if (resetCleaningCounter && log.firearmId) {
      const fRef = doc(fbDb, "users", userId, "firearms", log.firearmId);
      batch.update(fRef, {
        roundsSinceCleaning: 0,
        updatedAt: serverTimestamp()
      });
    }
    batch.commit().then(() => onSuccess()).catch(() => onError("Failed to log maintenance."));
  } catch (_) {
    onError("Invalid maintenance payload.");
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
