import * as crypto from "node:crypto";
import { initializeApp } from "firebase-admin/app";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { defineSecret } from "firebase-functions/params";
import * as functionsV1 from "firebase-functions/v1";
import { HttpsError, onCall } from "firebase-functions/v2/https";

initializeApp();

const DATABASE_ID = "ai-studio-android-wowochat-542a6415-491e-4b4d-a0a1-9f4f5f837a18";
const db = getFirestore(DATABASE_ID);

// Stored exclusively in Google Cloud Secret Manager; NEVER embedded in the Android APK.
const DIRECTORY_HMAC_SECRET = defineSecret("DIRECTORY_HMAC_SECRET");
const HMAC_VERSION = 1;

const MAX_BATCH_PHONES = 250;
const RATE_WINDOW_MS = 15 * 60 * 1000; // 15 minutes
const MAX_EXACT_LOOKUPS_PER_WINDOW = 15;
const MAX_BATCH_SYNCS_PER_WINDOW = 10;

interface PublicProfileSummary {
  uid: string;
  name: string;
  profileImage: string;
  about: string;
  publicKey: string;
  keyFingerprint: string;
  keyVersion: number;
  discoverableByName: boolean;
}

function normalizePhone(raw: unknown, defaultDialCode = "+91"): string {
  if (typeof raw !== "string") return "";
  const cleaned = raw.trim().replace(/[\s\-().]/g, "");
  if (!cleaned) return "";
  const filtered = cleaned.replace(/[^0-9+]/g, "");
  let normalized = "";
  if (filtered.startsWith("+")) {
    normalized = "+" + filtered.slice(1).replace(/\+/g, "");
  } else if (filtered.startsWith("00")) {
    normalized = "+" + filtered.slice(2).replace(/\+/g, "");
  } else {
    const national = filtered.replace(/\+/g, "").replace(/^0+/, "");
    if (!national) return "";
    normalized = `${defaultDialCode}${national}`;
  }
  if (!/^\+[1-9]\d{6,14}$/.test(normalized)) return "";
  if (normalized.startsWith("+91") && normalized.length !== 13) return "";
  return normalized;
}

function normalizeEmail(raw: unknown): string {
  if (typeof raw !== "string") return "";
  const trimmed = raw.trim().toLowerCase();
  if (!trimmed || trimmed.length > 120) return "";
  return /^[a-z0-9+_.-]+@[a-z0-9.-]+\.[a-z]{2,}$/.test(trimmed) ? trimmed : "";
}

function hmacDigest(domain: "phone" | "email", normalizedValue: string, secret: string): string {
  return crypto
    .createHmac("sha256", secret)
    .update(`wowochat:${domain}:v${HMAC_VERSION}:${normalizedValue}`, "utf8")
    .digest("hex");
}

async function consumeRateLimit(uid: string, kind: "lookup" | "batchSync"): Promise<void> {
  const limitRef = db.collection("directory_rate_limits").doc(uid);
  const nowMs = Date.now();

  await db.runTransaction(async (tx) => {
    const snap = await tx.get(limitRef);
    const data = snap.exists ? snap.data() ?? {} : {};
    const windowStartMs =
      typeof data.windowStartMs === "number" && nowMs - data.windowStartMs < RATE_WINDOW_MS
        ? data.windowStartMs
        : nowMs;
    const isSameWindow = windowStartMs === data.windowStartMs;
    let lookupCount = isSameWindow && typeof data.lookupCount === "number" ? data.lookupCount : 0;
    let batchSyncCount =
      isSameWindow && typeof data.batchSyncCount === "number" ? data.batchSyncCount : 0;

    if (kind === "lookup") {
      if (lookupCount >= MAX_EXACT_LOOKUPS_PER_WINDOW) {
        throw new HttpsError(
          "resource-exhausted",
          "Too many exact directory lookups. Please wait 15 minutes before trying again."
        );
      }
      lookupCount += 1;
    } else {
      if (batchSyncCount >= MAX_BATCH_SYNCS_PER_WINDOW) {
        throw new HttpsError(
          "resource-exhausted",
          "Contact sync rate limit reached. Please wait a few minutes before syncing again."
        );
      }
      batchSyncCount += 1;
    }

    tx.set(limitRef, {
      windowStartMs,
      lookupCount,
      batchSyncCount,
      updatedAt: FieldValue.serverTimestamp(),
    });
  });
}

async function fetchPublicProfileSummary(uid: string): Promise<PublicProfileSummary | null> {
  const snap = await db.collection("public_profiles").doc(uid).get();
  if (!snap.exists) return null;
  const d = snap.data() ?? {};
  // Strictly return ONLY approved non-PII public fields. Never expose email or phoneNumber.
  return {
    uid: typeof d.uid === "string" && d.uid ? d.uid : uid,
    name: typeof d.name === "string" && d.name ? d.name : "WOWO User",
    profileImage: typeof d.profileImage === "string" ? d.profileImage : "",
    about: typeof d.about === "string" ? d.about : "",
    publicKey: typeof d.publicKey === "string" ? d.publicKey : "",
    keyFingerprint: typeof d.keyFingerprint === "string" ? d.keyFingerprint : "",
    keyVersion: typeof d.keyVersion === "number" ? d.keyVersion : 1,
    discoverableByName: d.discoverableByName === true,
  };
}

async function reconcileUserDirectoryCollection(
  collectionName: "phone_directory" | "email_directory",
  uid: string,
  targetHash: string | null
): Promise<void> {
  const existingDocs = await db.collection(collectionName).where("uid", "==", uid).get();
  const batch = db.batch();
  let hasWrites = false;

  for (const doc of existingDocs.docs) {
    if (doc.id !== targetHash) {
      batch.delete(doc.ref);
      hasWrites = true;
    }
  }

  if (targetHash) {
    const targetRef = db.collection(collectionName).doc(targetHash);
    const targetSnap = await targetRef.get();
    if (targetSnap.exists && targetSnap.data()?.uid && targetSnap.data()?.uid !== uid) {
      throw new HttpsError(
        "already-exists",
        "This identifier is already registered to another verified account."
      );
    }
    batch.set(targetRef, {
      uid,
      hmacVersion: HMAC_VERSION,
      updatedAt: FieldValue.serverTimestamp(),
    });
    hasWrites = true;
  }

  if (hasWrites) {
    await batch.commit();
  }
}

/**
 * Publishes ONLY the authenticated user's Firebase-verified phone number and verified email
 * into server-only HMAC-SHA256 directory indexes, pruning stale/unlinked hashes automatically.
 */
export const syncVerifiedDirectory = onCall(
  {
    region: "us-central1",
    enforceAppCheck: true,
    secrets: [DIRECTORY_HMAC_SECRET],
  },
  async (request) => {
    const auth = request.auth;
    if (!auth?.uid) {
      throw new HttpsError("unauthenticated", "Authentication is required.");
    }
    const secret = DIRECTORY_HMAC_SECRET.value();
    if (!secret) {
      throw new HttpsError("failed-precondition", "Directory HMAC secret is not configured.");
    }

    const verifiedPhone = normalizePhone(auth.token.phone_number ?? "");
    const verifiedEmail =
      auth.token.email_verified === true ? normalizeEmail(auth.token.email ?? "") : "";

    const phoneHash = verifiedPhone ? hmacDigest("phone", verifiedPhone, secret) : null;
    const emailHash = verifiedEmail ? hmacDigest("email", verifiedEmail, secret) : null;

    await reconcileUserDirectoryCollection("phone_directory", auth.uid, phoneHash);
    await reconcileUserDirectoryCollection("email_directory", auth.uid, emailHash);

    return {
      phonePublished: Boolean(phoneHash),
      emailPublished: Boolean(emailHash),
      hmacVersion: HMAC_VERSION,
    };
  }
);

/**
 * Safely removes the caller's phone or email directory hashes when unlinked.
 */
export const unlinkDirectoryEntry = onCall(
  {
    region: "us-central1",
    enforceAppCheck: true,
    secrets: [DIRECTORY_HMAC_SECRET],
  },
  async (request) => {
    const auth = request.auth;
    if (!auth?.uid) {
      throw new HttpsError("unauthenticated", "Authentication is required.");
    }
    const type = request.data?.type;
    if (type !== "phone" && type !== "email" && type !== "all") {
      throw new HttpsError("invalid-argument", "Invalid unlink target type.");
    }

    if (type === "phone" || type === "all") {
      await reconcileUserDirectoryCollection("phone_directory", auth.uid, null);
    }
    if (type === "email" || type === "all") {
      await reconcileUserDirectoryCollection("email_directory", auth.uid, null);
    }
    return { removed: true };
  }
);

/**
 * Privacy-preserving contact synchronization:
 * Receives transient normalized E.164 phone numbers, computes HMAC-SHA256 server-side,
 * checks /phone_directory without storing the user's address book, and returns public profiles only.
 */
export const matchPhoneContacts = onCall(
  {
    region: "us-central1",
    enforceAppCheck: true,
    secrets: [DIRECTORY_HMAC_SECRET],
  },
  async (request) => {
    const auth = request.auth;
    if (!auth?.uid) {
      throw new HttpsError("unauthenticated", "Authentication is required.");
    }
    const secret = DIRECTORY_HMAC_SECRET.value();
    if (!secret) {
      throw new HttpsError("failed-precondition", "Directory HMAC secret is not configured.");
    }

    const rawPhones = request.data?.phoneNumbers;
    const defaultDialCode =
      typeof request.data?.defaultDialCode === "string" ? request.data.defaultDialCode : "+91";
    if (!Array.isArray(rawPhones)) {
      throw new HttpsError("invalid-argument", "phoneNumbers array is required.");
    }
    if (rawPhones.length > MAX_BATCH_PHONES) {
      throw new HttpsError(
        "invalid-argument",
        `At most ${MAX_BATCH_PHONES} phone numbers may be checked per request.`
      );
    }

    await consumeRateLimit(auth.uid, "batchSync");

    const normalizedSet = new Set<string>();
    for (const item of rawPhones) {
      const normalized = normalizePhone(item, defaultDialCode);
      if (normalized) normalizedSet.add(normalized);
    }
    if (normalizedSet.size === 0) {
      return { matches: [] };
    }

    const hashToPhone = new Map<string, string>();
    const refs = Array.from(normalizedSet).map((phone) => {
      const hash = hmacDigest("phone", phone, secret);
      hashToPhone.set(hash, phone);
      return db.collection("phone_directory").doc(hash);
    });

    const directorySnaps = await db.getAll(...refs);
    const matchedEntries: Array<{ phone: string; uid: string }> = [];
    const seenUids = new Set<string>();

    for (const snap of directorySnaps) {
      if (!snap.exists) continue;
      const uid = snap.data()?.uid;
      if (typeof uid !== "string" || !uid || uid === auth.uid || seenUids.has(uid)) continue;
      seenUids.add(uid);
      const phone = hashToPhone.get(snap.id);
      if (phone) {
        matchedEntries.push({ phone, uid });
      }
    }

    const profiles = await Promise.all(
      matchedEntries.map(async (entry) => ({
        phone: entry.phone,
        profile: await fetchPublicProfileSummary(entry.uid),
      }))
    );

    return {
      matches: profiles.filter((item) => item.profile !== null),
    };
  }
);

/**
 * Rate-limited exact phone or verified-email lookup.
 * Returns ONLY approved non-PII public profile fields.
 */
export const lookupExactUser = onCall(
  {
    region: "us-central1",
    enforceAppCheck: true,
    secrets: [DIRECTORY_HMAC_SECRET],
  },
  async (request) => {
    const auth = request.auth;
    if (!auth?.uid) {
      throw new HttpsError("unauthenticated", "Authentication is required.");
    }
    const secret = DIRECTORY_HMAC_SECRET.value();
    if (!secret) {
      throw new HttpsError("failed-precondition", "Directory HMAC secret is not configured.");
    }

    const rawQuery = typeof request.data?.query === "string" ? request.data.query.trim() : "";
    const defaultDialCode =
      typeof request.data?.defaultDialCode === "string" ? request.data.defaultDialCode : "+91";

    if (!rawQuery) {
      throw new HttpsError("invalid-argument", "Enter an exact email address or phone number.");
    }

    const isEmail = rawQuery.includes("@");
    const normalizedEmail = isEmail ? normalizeEmail(rawQuery) : "";
    const normalizedPhone = !isEmail ? normalizePhone(rawQuery, defaultDialCode) : "";

    if (!normalizedEmail && !normalizedPhone) {
      throw new HttpsError(
        "invalid-argument",
        "Enter a valid email address or mobile number with country code."
      );
    }

    await consumeRateLimit(auth.uid, "lookup");

    const collection = normalizedEmail ? "email_directory" : "phone_directory";
    const digest = normalizedEmail
      ? hmacDigest("email", normalizedEmail, secret)
      : hmacDigest("phone", normalizedPhone, secret);

    const dirSnap = await db.collection(collection).doc(digest).get();
    if (!dirSnap.exists) {
      return { profile: null };
    }

    const targetUid = dirSnap.data()?.uid;
    if (typeof targetUid !== "string" || !targetUid || targetUid === auth.uid) {
      return { profile: null };
    }

    const profile = await fetchPublicProfileSummary(targetUid);
    return { profile };
  }
);

/**
 * Safely deletes all directory hashes, rate limits, and profile documents upon account deletion.
 */
export const cleanupDirectoryOnAccountDelete = functionsV1.auth
  .user()
  .onDelete(async (user) => {
    const uid = user.uid;
    await reconcileUserDirectoryCollection("phone_directory", uid, null);
    await reconcileUserDirectoryCollection("email_directory", uid, null);

    const batch = db.batch();
    batch.delete(db.collection("directory_rate_limits").doc(uid));
    batch.delete(db.collection("public_profiles").doc(uid));
    batch.delete(db.collection("users").doc(uid));
    await batch.commit();
  });
