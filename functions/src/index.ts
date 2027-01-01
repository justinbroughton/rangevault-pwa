import * as admin from "firebase-admin";
import * as logger from "firebase-functions/logger";
import { onRequest } from "firebase-functions/v2/https";
import { defineSecret, defineString } from "firebase-functions/params";
import { redactPiiText } from "./redact";

if (!admin.apps.length) {
  admin.initializeApp();
}

const db = admin.firestore();
const geminiApiKey = defineSecret("GEMINI_API_KEY");
const revenueCatSecretKey = defineSecret("REVENUECAT_SECRET_KEY");
// Optional non-secret RevenueCat project ID (e.g. "proj1234abcd"); when set, Pro status
// is verified directly against RevenueCat REST API v2.
const revenueCatProjectId = defineString("REVENUECAT_PROJECT_ID", { default: "" });

const FREE_AI_AMMO_SCAN_LIMIT = 3;
const DAILY_AI_SCAN_CAP = 20;
const ALLOWED_CATEGORIES = new Set([
  "PRACTICE",
  "DEFENSE",
  "SUBSONIC",
  "MATCH",
  "TARGET",
  "HUNTING",
]);
const ALLOWED_ORIGINS = [
  "https://range-vault.web.app",
  "https://range-vault.firebaseapp.com",
  /^http:\/\/localhost(:\d+)?$/,
  /^http:\/\/127\.0\.0\.1(:\d+)?$/,
];

interface ParsedAmmoItemOut {
  caliber: string;
  category: string;
  roundsPerBox: number;
  boxCount: number;
  totalPaid: number | null;
  note: string | null;
}

interface ParsedAmmoResponse {
  source: "RECEIPT" | "BOX_LABEL";
  purchaseDate: string | null;
  items: ParsedAmmoItemOut[];
}

function todayUtcIso(): string {
  return new Date().toISOString().slice(0, 10);
}

async function verifyBearerToken(
  authHeader: string | undefined
): Promise<admin.auth.DecodedIdToken | null> {
  if (!authHeader || !authHeader.startsWith("Bearer ")) return null;
  const token = authHeader.slice("Bearer ".length).trim();
  if (!token) return null;
  try {
    return await admin.auth().verifyIdToken(token);
  } catch {
    return null;
  }
}

async function checkActivePartnerTrial(uid: string): Promise<boolean> {
  try {
    const snap = await db.doc(`users/${uid}/preferences/partner`).get();
    if (!snap.exists) return false;
    const endsAt = snap.get("partnerTrialEndsAt");
    return typeof endsAt === "string" && /^\d{4}-\d{2}-\d{2}$/.test(endsAt) && endsAt >= todayUtcIso();
  } catch {
    return false;
  }
}

let cachedProEntIds: { projId: string; ids: Set<string>; expiresAtMs: number } | null = null;

function normalizeRevenueCatProjectId(raw: string): string {
  const trimmed = raw.trim();
  if (!trimmed) return "";
  return trimmed.startsWith("proj") ? trimmed : `proj${trimmed}`;
}

async function getRevenueCatProEntitlementIds(projId: string, secretKey: string): Promise<Set<string> | null> {
  const nowMs = Date.now();
  if (cachedProEntIds && cachedProEntIds.projId === projId && cachedProEntIds.expiresAtMs > nowMs) {
    return cachedProEntIds.ids;
  }
  try {
    const res = await fetch(
      `https://api.revenuecat.com/v2/projects/${encodeURIComponent(projId)}/entitlements?limit=100`,
      {
        method: "GET",
        headers: {
          Authorization: `Bearer ${secretKey}`,
          Accept: "application/json",
        },
      }
    );
    if (!res.ok) {
      logger.warn(`RevenueCat entitlements lookup returned HTTP ${res.status}`);
      return null;
    }
    const data = (await res.json()) as {
      items?: Array<{ id?: string; lookup_key?: string }>;
    };
    const ids = new Set<string>();
    for (const ent of data.items ?? []) {
      if (ent?.id && (ent.lookup_key ?? "").toLowerCase() === "pro") {
        ids.add(ent.id);
      }
    }
    if (ids.size === 0) return null;
    cachedProEntIds = { projId, ids, expiresAtMs: nowMs + 60 * 60 * 1000 };
    return ids;
  } catch (err) {
    logger.warn("RevenueCat entitlements lookup failed", err);
    return null;
  }
}

async function checkRevenueCatPro(uid: string, secretKey: string): Promise<boolean | null> {
  const projId = normalizeRevenueCatProjectId(revenueCatProjectId.value());
  if (!projId || !secretKey) return null;
  try {
    const url = `https://api.revenuecat.com/v2/projects/${encodeURIComponent(projId)}/customers/${encodeURIComponent(uid)}`;
    const res = await fetch(url, {
      method: "GET",
      headers: {
        Authorization: `Bearer ${secretKey}`,
        Accept: "application/json",
      },
    });
    if (res.status === 404) return false;
    if (!res.ok) {
      logger.warn(`RevenueCat customer lookup returned HTTP ${res.status} for project ${projId}`);
      return null;
    }
    const data = (await res.json()) as {
      active_entitlements?: { items?: Array<{ entitlement_id?: string; expires_at?: number | null }> };
    };
    const items = data.active_entitlements?.items ?? [];
    if (items.length === 0) return false;

    const nowMs = Date.now();
    const proIds = await getRevenueCatProEntitlementIds(projId, secretKey);
    return items.some((ent) => {
      if (!ent) return false;
      const notExpired = ent.expires_at == null || ent.expires_at > nowMs;
      if (!notExpired) return false;
      if (proIds) return Boolean(ent.entitlement_id && proIds.has(ent.entitlement_id));
      // Fallback if key lacks entitlements-read scope: RangeVault only sells the Pro entitlement
      return true;
    });
  } catch (err) {
    logger.warn("RevenueCat customer lookup failed", err);
    return null;
  }
}

async function callGeminiParser(
  redactedText: string,
  hintMode: "RECEIPT" | "BOX_LABEL",
  todayIso: string,
  apiKey: string
): Promise<ParsedAmmoResponse> {
  const prompt = [
    `You extract structured firearm ammunition purchases or box labels from OCR text.`,
    `Today's date is ${todayIso}. Hint mode: ${hintMode}.`,
    `Rules:`,
    `- Include ONLY actual ammunition line items. Exclude shipping insurance, package protection, optics, magazines, apparel, gift cards, and delivery/tracking headers.`,
    `- Caliber examples: "9mm", ".45 ACP", ".40 S&W", ".380 ACP", "10mm", ".38 Special", ".357 Mag", "5.56 / .223", ".300 BLK", "7.62x39", ".308", "6.5 Creedmoor", ".22 LR", "12 ga", "20 ga".`,
    `- Category MUST be one of: PRACTICE, DEFENSE, SUBSONIC, MATCH, TARGET, HUNTING.`,
    `  * Hollow-point / JHP / Critical Duty / HST / Gold Dot / Buckshot / defensive slugs -> DEFENSE.`,
    `  * Explicitly labeled subsonic, or 147gr 9mm / 220gr .300 BLK FMJ -> SUBSONIC (unless clearly Defense JHP).`,
    `  * Match / SMK / BTHP / Gold Medal Match -> MATCH.`,
    `  * Birdshot / clay / #7.5 / #8 shot -> TARGET.`,
    `  * Hunting / soft point / JSP / Core-Lokt / SST / deer -> HUNTING.`,
    `  * Standard FMJ / range / training ammo -> PRACTICE.`,
    `- roundsPerBox is the rounds inside one box/pack/case (e.g., 50, 1000, 2000, 4000). boxCount is how many of that box/pack were bought (e.g., "× 2" or table Qty 2 -> boxCount=2).`,
    `- Carefully check trailing or column quantity multipliers ("2", "x2", "× 2", "Qty: 2", or a standalone small integer near the item SKU/description/price). When a pack size like "1000 Rounds" / "1000rd" / "[20 Boxes] 1000" appears alongside quantity "2", set roundsPerBox=1000 and boxCount=2 (2000 total rounds).`,
    `- Sanity-check implied cost per round (totalPaid / (roundsPerBox * boxCount)) when totalPaid is in USD: if bulk 9mm FMJ looks unusually high (e.g. ~$0.50–$0.70/rd instead of ~$0.20–$0.40/rd), re-check the text for a missed quantity multiplier (like 2 cases of 1000).`,
    `- If the receipt says "Quantity: 4000" for a single ammo SKU with no smaller pack size, set roundsPerBox=4000 and boxCount=1.`,
    `- Ignore tiny thumbnail badge numbers (like "1" on top of an image or "50" printed on a box photo next to variant "1000").`,
    `- For receipts with Subtotal + Taxes + Shipping + Total, allocate taxes/shipping proportionally across the ammo items' totalPaid so their sum equals the order total.`,
    `- purchaseDate: ISO YYYY-MM-DD if a purchase/confirmation/paid date is present (never in the future relative to ${todayIso}), else null.`,
    `- note: short brand/grain summary (e.g., "MaxxTech 115gr FMJ"), max 60 chars, no SKU codes or boilerplate.`,
    `- Never invent items if no ammo is present (return items: []).`,
    ``,
    `OCR TEXT:`,
    redactedText,
  ].join("\n");

  const schema = {
    type: "OBJECT",
    properties: {
      source: { type: "STRING", enum: ["RECEIPT", "BOX_LABEL"] },
      purchaseDate: { type: "STRING", nullable: true },
      items: {
        type: "ARRAY",
        items: {
          type: "OBJECT",
          properties: {
            caliber: { type: "STRING" },
            category: {
              type: "STRING",
              enum: ["PRACTICE", "DEFENSE", "SUBSONIC", "MATCH", "TARGET", "HUNTING"],
            },
            roundsPerBox: { type: "INTEGER" },
            boxCount: { type: "INTEGER" },
            totalPaid: { type: "NUMBER", nullable: true },
            note: { type: "STRING", nullable: true },
          },
          required: ["caliber", "category", "roundsPerBox", "boxCount"],
        },
      },
    },
    required: ["source", "items"],
  };

  const url = `https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent`;
  const res = await fetch(url, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "x-goog-api-key": apiKey,
    },
    body: JSON.stringify({
      contents: [{ parts: [{ text: prompt }] }],
      generationConfig: {
        temperature: 0,
        maxOutputTokens: 1024,
        responseMimeType: "application/json",
        responseSchema: schema,
      },
    }),
  });

  if (!res.ok) {
    const errText = await res.text().catch(() => "");
    throw new Error(`Gemini API error (${res.status}): ${errText.slice(0, 200)}`);
  }

  const payload = (await res.json()) as {
    candidates?: Array<{ content?: { parts?: Array<{ text?: string }> } }>;
  };
  const jsonText = payload.candidates?.[0]?.content?.parts?.[0]?.text;
  if (!jsonText) {
    throw new Error("Empty response from Gemini API.");
  }

  const raw = JSON.parse(jsonText) as Partial<ParsedAmmoResponse>;
  const safeDate =
    typeof raw.purchaseDate === "string" &&
    /^\d{4}-\d{2}-\d{2}$/.test(raw.purchaseDate) &&
    raw.purchaseDate <= todayIso
      ? raw.purchaseDate
      : null;

  const safeItems: ParsedAmmoItemOut[] = Array.isArray(raw.items)
    ? raw.items
        .slice(0, 20)
        .map((item) => {
          const cal = String(item?.caliber ?? "9mm").trim().slice(0, 40) || "9mm";
          const catRaw = String(item?.category ?? "PRACTICE").toUpperCase();
          const cat = ALLOWED_CATEGORIES.has(catRaw) ? catRaw : "PRACTICE";
          const rpb = Math.max(1, Math.min(50000, Math.round(Number(item?.roundsPerBox ?? 50) || 50)));
          const bc = Math.max(1, Math.min(999, Math.round(Number(item?.boxCount ?? 1) || 1)));
          const paidRaw = item?.totalPaid;
          const paid =
            typeof paidRaw === "number" && Number.isFinite(paidRaw) && paidRaw > 0 && paidRaw <= 100000
              ? Math.round(paidRaw * 100) / 100
              : null;
          const note =
            typeof item?.note === "string" && item.note.trim().length > 0
              ? item.note.trim().slice(0, 80)
              : null;
          return { caliber: cal, category: cat, roundsPerBox: rpb, boxCount: bc, totalPaid: paid, note };
        })
    : [];

  return {
    source: raw.source === "BOX_LABEL" ? "BOX_LABEL" : "RECEIPT",
    purchaseDate: safeDate,
    items: safeItems,
  };
}

export const parseAmmoText = onRequest(
  {
    region: "us-central1",
    cors: ALLOWED_ORIGINS,
    maxInstances: 10,
    memory: "256MiB",
    timeoutSeconds: 30,
    secrets: [geminiApiKey, revenueCatSecretKey],
  },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).json({ error: "method_not_allowed" });
      return;
    }

    const decoded = await verifyBearerToken(req.headers.authorization);
    if (!decoded) {
      res.status(401).json({ error: "auth_required" });
      return;
    }

    const body = (req.body ?? {}) as {
      text?: unknown;
      mode?: unknown;
      todayIso?: unknown;
      clientIsPro?: unknown;
    };
    const rawText = typeof body.text === "string" ? body.text.trim() : "";
    if (!rawText) {
      res.status(400).json({ error: "missing_text" });
      return;
    }
    const hintMode: "RECEIPT" | "BOX_LABEL" = body.mode === "BOX_LABEL" ? "BOX_LABEL" : "RECEIPT";
    const todayIso =
      typeof body.todayIso === "string" && /^\d{4}-\d{2}-\d{2}$/.test(body.todayIso)
        ? body.todayIso
        : todayUtcIso();

    const usageRef = db.doc(`server_ai_usage/${decoded.uid}`);
    const usageSnap = await usageRef.get();
    const usageData = usageSnap.exists ? (usageSnap.data() ?? {}) : {};
    const freeUsed = Number(usageData.freeUsed ?? 0) || 0;
    const utcDay = todayUtcIso();
    const dailyCount = usageData.dailyDate === utcDay ? Number(usageData.dailyCount ?? 0) || 0 : 0;

    if (dailyCount >= DAILY_AI_SCAN_CAP) {
      res.status(429).json({
        error: "daily_limit_reached",
        dailyCap: DAILY_AI_SCAN_CAP,
        remainingFreeScans: Math.max(0, FREE_AI_AMMO_SCAN_LIMIT - freeUsed),
        freeLimit: FREE_AI_AMMO_SCAN_LIMIT,
      });
      return;
    }

    // Determine effective Pro status server-side where configured
    let isPro = false;
    if (await checkActivePartnerTrial(decoded.uid)) {
      isPro = true;
    } else {
      const rcResult = await checkRevenueCatPro(decoded.uid, revenueCatSecretKey.value());
      if (rcResult !== null) {
        isPro = rcResult;
      } else {
        // Until REVENUECAT_PROJECT_ID is configured, honor client entitlement hint bounded by DAILY_AI_SCAN_CAP
        isPro = body.clientIsPro === true;
      }
    }

    if (!isPro && freeUsed >= FREE_AI_AMMO_SCAN_LIMIT) {
      res.status(402).json({
        error: "pro_required",
        remainingFreeScans: 0,
        freeLimit: FREE_AI_AMMO_SCAN_LIMIT,
      });
      return;
    }

    const redacted = redactPiiText(rawText, 8000);
    if (!redacted) {
      res.status(400).json({ error: "empty_after_redaction" });
      return;
    }

    try {
      const parsed = await callGeminiParser(redacted, hintMode, todayIso, geminiApiKey.value());

      // Commit usage increment only after a successful parse so failed API calls never burn a free scan
      const nextFreeUsed = await db.runTransaction(async (tx) => {
        const snap = await tx.get(usageRef);
        const cur = snap.exists ? (snap.data() ?? {}) : {};
        const curFree = Number(cur.freeUsed ?? 0) || 0;
        const curDaily = cur.dailyDate === utcDay ? Number(cur.dailyCount ?? 0) || 0 : 0;
        const nextFree = isPro ? curFree : curFree + 1;
        tx.set(
          usageRef,
          {
            freeUsed: nextFree,
            dailyDate: utcDay,
            dailyCount: curDaily + 1,
            updatedAt: admin.firestore.FieldValue.serverTimestamp(),
          },
          { merge: true }
        );
        return nextFree;
      });

      res.status(200).json({
        ...parsed,
        remainingFreeScans: Math.max(0, FREE_AI_AMMO_SCAN_LIMIT - nextFreeUsed),
        freeLimit: FREE_AI_AMMO_SCAN_LIMIT,
        aiScansUsed: nextFreeUsed,
        isPro,
      });
    } catch (err) {
      logger.error("parseAmmoText upstream error", err);
      res.status(502).json({ error: "ai_unavailable" });
    }
  }
);

export const reportAmmoParse = onRequest(
  {
    region: "us-central1",
    cors: ALLOWED_ORIGINS,
    maxInstances: 5,
    memory: "128MiB",
    timeoutSeconds: 15,
  },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).json({ error: "method_not_allowed" });
      return;
    }
    const decoded = await verifyBearerToken(req.headers.authorization);
    if (!decoded) {
      res.status(401).json({ error: "auth_required" });
      return;
    }
    const body = (req.body ?? {}) as {
      text?: unknown;
      parsedSummary?: unknown;
      note?: unknown;
    };
    const rawText = typeof body.text === "string" ? body.text : "";
    const redacted = redactPiiText(rawText, 4000);
    const parsedSummary = typeof body.parsedSummary === "string" ? body.parsedSummary.slice(0, 1000) : "";
    const note = typeof body.note === "string" ? body.note.slice(0, 500) : "";

    await db.collection("server_ai_reports").add({
      uid: decoded.uid,
      redactedText: redacted,
      parsedSummary,
      note,
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
    });

    res.status(200).json({ ok: true });
  }
);
