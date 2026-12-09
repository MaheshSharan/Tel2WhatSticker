export interface DeviceCertPayload {
  cid: string;
  pub: string;
  iat: number;
  exp: number;
}

const encoder = new TextEncoder();
const decoder = new TextDecoder();

// Cache imported Web Crypto keys within the isolate to keep per-request CPU < 1 ms.
let cachedHmacSecret: string | null = null;
let cachedHmacKey: CryptoKey | null = null;
let cachedAppPubRaw: string | null = null;
let cachedAppPubKey: CryptoKey | null = null;
const deviceKeyCache = new Map<string, CryptoKey>();
const MAX_DEVICE_KEY_CACHE = 500;

// Short-window per-isolate replay cache for authenticated pack/file requests.
const recentNonces = new Map<string, number>();
const MAX_NONCE_CACHE = 5000;

export function base64UrlEncode(bytes: Uint8Array): string {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) {
    bin += String.fromCharCode(bytes[i]);
  }
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

export function base64UrlDecode(str: string): Uint8Array | null {
  if (!str || str.length > 4096) return null;
  try {
    const padded = str.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (str.length % 4)) % 4);
    const bin = atob(padded);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) {
      out[i] = bin.charCodeAt(i);
    }
    return out;
  } catch {
    return null;
  }
}

export async function sha256Hex(input: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", encoder.encode(input));
  const bytes = new Uint8Array(digest);
  let hex = "";
  for (let i = 0; i < bytes.length; i++) {
    hex += bytes[i].toString(16).padStart(2, "0");
  }
  return hex;
}

async function getHmacKey(secret: string): Promise<CryptoKey> {
  if (cachedHmacKey && cachedHmacSecret === secret) return cachedHmacKey;
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign", "verify"]
  );
  cachedHmacSecret = secret;
  cachedHmacKey = key;
  return key;
}

export async function importEcdsaPublicKey(spkiB64Url: string, cacheKey?: string): Promise<CryptoKey | null> {
  if (cacheKey) {
    const hit = deviceKeyCache.get(cacheKey);
    if (hit) return hit;
  }
  const spki = base64UrlDecode(spkiB64Url);
  if (!spki || spki.length < 64 || spki.length > 160) return null;
  try {
    const key = await crypto.subtle.importKey(
      "spki",
      spki,
      { name: "ECDSA", namedCurve: "P-256" },
      false,
      ["verify"]
    );
    if (cacheKey) {
      if (deviceKeyCache.size >= MAX_DEVICE_KEY_CACHE) {
        const firstKey = deviceKeyCache.keys().next().value;
        if (firstKey !== undefined) deviceKeyCache.delete(firstKey);
      }
      deviceKeyCache.set(cacheKey, key);
    }
    return key;
  } catch {
    return null;
  }
}

export async function getAppRegistrationKey(spkiB64Url: string): Promise<CryptoKey | null> {
  if (cachedAppPubKey && cachedAppPubRaw === spkiB64Url) return cachedAppPubKey;
  const key = await importEcdsaPublicKey(spkiB64Url);
  if (key) {
    cachedAppPubRaw = spkiB64Url;
    cachedAppPubKey = key;
  }
  return key;
}

export async function verifyEcdsaSignature(
  publicKey: CryptoKey,
  signatureB64Url: string,
  canonicalMessage: string
): Promise<boolean> {
  const sig = base64UrlDecode(signatureB64Url);
  // IEEE P1363 signature for P-256 is always exactly 64 bytes (r || s).
  if (!sig || sig.length !== 64) return false;
  return crypto.subtle.verify(
    { name: "ECDSA", hash: "SHA-256" },
    publicKey,
    sig,
    encoder.encode(canonicalMessage)
  );
}

export async function issueDeviceCert(
  payload: DeviceCertPayload,
  secret: string
): Promise<string> {
  const payloadBytes = encoder.encode(JSON.stringify(payload));
  const payloadB64 = base64UrlEncode(payloadBytes);
  const hmacKey = await getHmacKey(secret);
  const mac = await crypto.subtle.sign("HMAC", hmacKey, encoder.encode(payloadB64));
  return `${payloadB64}.${base64UrlEncode(new Uint8Array(mac))}`;
}

export async function verifyDeviceCert(
  token: string,
  secret: string,
  nowMs: number
): Promise<DeviceCertPayload | null> {
  const dot = token.indexOf(".");
  if (dot <= 0 || dot >= token.length - 1) return null;
  const payloadB64 = token.slice(0, dot);
  const macB64 = token.slice(dot + 1);
  const macBytes = base64UrlDecode(macB64);
  if (!macBytes || macBytes.length !== 32) return null;

  const hmacKey = await getHmacKey(secret);
  const validMac = await crypto.subtle.verify(
    "HMAC",
    hmacKey,
    macBytes,
    encoder.encode(payloadB64)
  );
  if (!validMac) return null;

  const payloadBytes = base64UrlDecode(payloadB64);
  if (!payloadBytes) return null;
  try {
    const parsed = JSON.parse(decoder.decode(payloadBytes)) as DeviceCertPayload;
    if (
      typeof parsed.cid !== "string" ||
      typeof parsed.pub !== "string" ||
      typeof parsed.exp !== "number" ||
      parsed.exp <= nowMs
    ) {
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

export function checkAndRecordIsolateNonce(cid: string, nonce: string, nowMs: number, windowMs: number): boolean {
  if (nonce.length < 16 || nonce.length > 64) return false;
  if (recentNonces.size >= MAX_NONCE_CACHE) {
    for (const [k, exp] of recentNonces) {
      if (exp <= nowMs) recentNonces.delete(k);
    }
    if (recentNonces.size >= MAX_NONCE_CACHE) {
      const oldest = recentNonces.keys().next().value;
      if (oldest !== undefined) recentNonces.delete(oldest);
    }
  }
  const key = `${cid}:${nonce}`;
  const prev = recentNonces.get(key);
  if (prev !== undefined && prev > nowMs) return false;
  recentNonces.set(key, nowMs + windowMs);
  return true;
}
