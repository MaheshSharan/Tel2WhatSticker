import {
  base64UrlEncode,
  checkAndRecordIsolateNonce,
  getAppRegistrationKey,
  importEcdsaPublicKey,
  issueDeviceCert,
  sha256Hex,
  verifyDeviceCert,
  verifyEcdsaSignature
} from "./auth";
import type { NonceGuard } from "./nonceGuard";

export { NonceGuard } from "./nonceGuard";

export interface Env {
  TELEGRAM_BOT_TOKEN: string;
  SERVER_CERT_SECRET: string;
  APP_REG_PUB_SPKI: string;
  RL_REGISTER: RateLimit;
  RL_CLIENT: RateLimit;
  RL_IP: RateLimit;
  NONCE_GUARD: DurableObjectNamespace<NonceGuard>;
}

const PACK_NAME_RE = /^[A-Za-z0-9_]{1,64}$/;
const FILE_ID_RE = /^[A-Za-z0-9_=-]{8,256}$/;
const SAFE_TG_PATH_RE = /^[A-Za-z0-9_./-]{1,256}$/;

const REGISTER_WINDOW_MS = 120_000;
const REQUEST_WINDOW_MS = 90_000;
const CERT_TTL_MS = 7 * 24 * 60 * 60 * 1000;

const SECURITY_HEADERS: Record<string, string> = {
  "Strict-Transport-Security": "max-age=31536000; includeSubDomains",
  "X-Content-Type-Options": "nosniff",
  "Cache-Control": "no-store"
};

function jsonError(status: number, error: string): Response {
  return new Response(JSON.stringify({ ok: false, error }), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      ...SECURITY_HEADERS
    }
  });
}

function clientIp(request: Request): string {
  return request.headers.get("CF-Connecting-IP") || "0.0.0.0";
}

function parseTimestamp(header: string | null): number | null {
  if (!header || !/^\d{10,15}$/.test(header)) return null;
  const parsed = Number(header);
  return Number.isSafeInteger(parsed) ? parsed : null;
}

async function handleRegister(request: Request, env: Env): Promise<Response> {
  const ip = clientIp(request);
  const { success: withinIpLimit } = await env.RL_REGISTER.limit({ key: `reg:${ip}` });
  if (!withinIpLimit) return jsonError(429, "rate_limited");

  const rawBody = await request.text();
  if (rawBody.length > 2048) return jsonError(413, "payload_too_large");

  let body: { pubSpki?: unknown; ts?: unknown; nonce?: unknown };
  try {
    body = JSON.parse(rawBody);
  } catch {
    return jsonError(400, "invalid_json");
  }

  const pubSpki = typeof body.pubSpki === "string" ? body.pubSpki : "";
  const ts = typeof body.ts === "number" ? body.ts : NaN;
  const nonce = typeof body.nonce === "string" ? body.nonce : "";
  const sig = request.headers.get("X-App-Sig") || "";

  const now = Date.now();
  if (!Number.isSafeInteger(ts) || Math.abs(now - ts) > REGISTER_WINDOW_MS) {
    return jsonError(401, "timestamp_expired");
  }
  if (nonce.length < 16 || nonce.length > 64) {
    return jsonError(400, "invalid_nonce");
  }

  const deviceKey = await importEcdsaPublicKey(pubSpki);
  if (!deviceKey) return jsonError(400, "invalid_device_key");

  const appPubKey = await getAppRegistrationKey(env.APP_REG_PUB_SPKI);
  if (!appPubKey) return jsonError(500, "server_misconfigured");

  const pubHash = await sha256Hex(pubSpki);
  const canonical = `POST\n/v1/auth/register\n${ts}\n${nonce}\n${pubHash}`;
  const validSig = await verifyEcdsaSignature(appPubKey, sig, canonical);
  if (!validSig) return jsonError(401, "invalid_signature");

  const guardId = env.NONCE_GUARD.idFromName("global");
  const guard = env.NONCE_GUARD.get(guardId);
  const freshNonce = await guard.consumeNonce(nonce, REGISTER_WINDOW_MS * 2);
  if (!freshNonce) return jsonError(401, "nonce_reused");

  const cidBytes = crypto.getRandomValues(new Uint8Array(16));
  const cid = base64UrlEncode(cidBytes);
  const expiresAt = now + CERT_TTL_MS;
  const cert = await issueDeviceCert(
    { cid, pub: pubSpki, iat: now, exp: expiresAt },
    env.SERVER_CERT_SECRET
  );

  return new Response(JSON.stringify({ ok: true, cid, cert, expiresAt }), {
    status: 200,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      ...SECURITY_HEADERS
    }
  });
}

async function authenticateRequest(request: Request, url: URL, env: Env): Promise<{ cid: string } | Response> {
  const now = Date.now();
  const ts = parseTimestamp(request.headers.get("X-Timestamp"));
  if (ts === null || Math.abs(now - ts) > REQUEST_WINDOW_MS) {
    return jsonError(401, "timestamp_expired");
  }

  const certToken = request.headers.get("X-Device-Cert");
  const nonce = request.headers.get("X-Nonce") || "";
  const sig = request.headers.get("X-Signature") || "";
  if (!certToken || !nonce || !sig) {
    return jsonError(401, "missing_auth");
  }

  const cert = await verifyDeviceCert(certToken, env.SERVER_CERT_SECRET, now);
  if (!cert) return jsonError(401, "invalid_cert");

  const ip = clientIp(request);
  const [ipLimit, clientLimit] = await Promise.all([
    env.RL_IP.limit({ key: `ip:${ip}` }),
    env.RL_CLIENT.limit({ key: `cid:${cert.cid}` })
  ]);
  if (!ipLimit.success || !clientLimit.success) {
    return jsonError(429, "rate_limited");
  }

  if (!checkAndRecordIsolateNonce(cert.cid, nonce, now, REQUEST_WINDOW_MS)) {
    return jsonError(401, "nonce_reused");
  }

  const deviceKey = await importEcdsaPublicKey(cert.pub, cert.cid);
  if (!deviceKey) return jsonError(401, "invalid_device_key");

  const canonical = `${request.method}\n${url.pathname}\n${ts}\n${nonce}`;
  const validSig = await verifyEcdsaSignature(deviceKey, sig, canonical);
  if (!validSig) return jsonError(401, "invalid_signature");

  return { cid: cert.cid };
}

async function handlePackMetadata(packName: string, env: Env): Promise<Response> {
  if (!PACK_NAME_RE.test(packName)) return jsonError(400, "invalid_pack_name");

  const tgRes = await fetch(
    `https://api.telegram.org/bot${env.TELEGRAM_BOT_TOKEN}/getStickerSet?name=${encodeURIComponent(packName)}`
  );

  // Stream Telegram JSON directly without buffering/re-serializing on the Worker CPU.
  return new Response(tgRes.body, {
    status: tgRes.status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Strict-Transport-Security": SECURITY_HEADERS["Strict-Transport-Security"],
      "X-Content-Type-Options": "nosniff",
      "Cache-Control": tgRes.ok ? "public, max-age=120" : "no-store"
    }
  });
}

async function handleStickerFile(fileId: string, env: Env): Promise<Response> {
  if (!FILE_ID_RE.test(fileId)) return jsonError(400, "invalid_file_id");

  const metaRes = await fetch(
    `https://api.telegram.org/bot${env.TELEGRAM_BOT_TOKEN}/getFile?file_id=${encodeURIComponent(fileId)}`
  );
  if (!metaRes.ok) {
    if (metaRes.status === 429) return jsonError(429, "rate_limited");
    return jsonError(metaRes.status === 400 ? 404 : 502, "telegram_getfile_failed");
  }

  const metaJson = (await metaRes.json()) as { ok?: boolean; result?: { file_path?: string } };
  const filePath = metaJson.result?.file_path;
  if (!metaJson.ok || !filePath || !SAFE_TG_PATH_RE.test(filePath) || filePath.includes("..")) {
    return jsonError(404, "file_path_unavailable");
  }

  const dot = filePath.lastIndexOf(".");
  const ext = dot >= 0 ? filePath.slice(dot).toLowerCase() : "";
  const fileRes = await fetch(
    `https://api.telegram.org/file/bot${env.TELEGRAM_BOT_TOKEN}/${filePath}`
  );
  if (fileRes.status === 429) return jsonError(429, "rate_limited");
  if (!fileRes.ok || !fileRes.body) {
    return jsonError(502, "telegram_download_failed");
  }

  const headers = new Headers({
    "Content-Type": fileRes.headers.get("Content-Type") || "application/octet-stream",
    "Cache-Control": "public, max-age=86400, immutable",
    "Strict-Transport-Security": SECURITY_HEADERS["Strict-Transport-Security"],
    "X-Content-Type-Options": "nosniff"
  });
  if (ext) headers.set("X-Telegram-Ext", ext);
  const length = fileRes.headers.get("Content-Length");
  if (length) headers.set("Content-Length", length);

  return new Response(fileRes.body, { status: 200, headers });
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    const isLocalDev = url.hostname === "localhost" || url.hostname === "127.0.0.1";
    if (url.protocol !== "https:" && !isLocalDev) {
      return jsonError(426, "tls_required");
    }

    if (request.method === "POST" && url.pathname === "/v1/auth/register") {
      return handleRegister(request, env);
    }

    if (request.method !== "GET") {
      return jsonError(405, "method_not_allowed");
    }

    if (url.pathname.startsWith("/v1/pack/") || url.pathname.startsWith("/v1/file/")) {
      const auth = await authenticateRequest(request, url, env);
      if (auth instanceof Response) return auth;

      if (url.pathname.startsWith("/v1/pack/")) {
        const packName = decodeURIComponent(url.pathname.slice("/v1/pack/".length));
        return handlePackMetadata(packName, env);
      }

      const fileId = decodeURIComponent(url.pathname.slice("/v1/file/".length));
      return handleStickerFile(fileId, env);
    }

    return jsonError(404, "not_found");
  }
};
