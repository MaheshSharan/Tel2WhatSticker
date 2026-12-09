import assert from "node:assert/strict";
import test from "node:test";
import {
  base64UrlEncode,
  checkAndRecordIsolateNonce,
  importEcdsaPublicKey,
  issueDeviceCert,
  sha256Hex,
  verifyDeviceCert,
  verifyEcdsaSignature
} from "../src/auth.ts";

test("device cert round-trip verifies HMAC and rejects tampering or expiry", async () => {
  const secret = "test-server-secret-32-bytes-minimum";
  const now = Date.now();
  const cert = await issueDeviceCert(
    { cid: "dev-123", pub: "dummy-pub", iat: now, exp: now + 60_000 },
    secret
  );

  const verified = await verifyDeviceCert(cert, secret, now + 1000);
  assert.ok(verified);
  assert.equal(verified.cid, "dev-123");

  // Tampered payload
  const parts = cert.split(".");
  const tampered = `${parts[0]}a.${parts[1]}`;
  assert.equal(await verifyDeviceCert(tampered, secret, now + 1000), null);

  // Expired cert
  assert.equal(await verifyDeviceCert(cert, secret, now + 65_000), null);
});

test("ECDSA P-256 verification accepts IEEE P1363 signature and rejects mutated path", async () => {
  const kp = await crypto.subtle.generateKey(
    { name: "ECDSA", namedCurve: "P-256" },
    true,
    ["sign", "verify"]
  );
  const spki = new Uint8Array(await crypto.subtle.exportKey("spki", kp.publicKey));
  const spkiB64 = base64UrlEncode(spki);

  const imported = await importEcdsaPublicKey(spkiB64, "cid-test");
  assert.ok(imported);

  const ts = Date.now();
  const nonce = "nonce-1234567890abcdef";
  const canonical = `GET\n/v1/pack/Animals\n${ts}\n${nonce}`;
  const sig = new Uint8Array(
    await crypto.subtle.sign(
      { name: "ECDSA", hash: "SHA-256" },
      kp.privateKey,
      new TextEncoder().encode(canonical)
    )
  );
  assert.equal(sig.length, 64);

  const sigB64 = base64UrlEncode(sig);
  assert.equal(await verifyEcdsaSignature(imported, sigB64, canonical), true);
  assert.equal(
    await verifyEcdsaSignature(imported, sigB64, `GET\n/v1/pack/Other\n${ts}\n${nonce}`),
    false
  );
});

test("isolate nonce cache blocks replay within window and sha256Hex returns 64 hex chars", async () => {
  const now = 1_700_000_000_000;
  assert.equal(checkAndRecordIsolateNonce("c1", "unique-nonce-00001", now, 90_000), true);
  assert.equal(checkAndRecordIsolateNonce("c1", "unique-nonce-00001", now + 1000, 90_000), false);
  assert.equal(checkAndRecordIsolateNonce("c1", "unique-nonce-00001", now + 95_000, 90_000), true);

  const hash = await sha256Hex("hello");
  assert.match(hash, /^[0-9a-f]{64}$/);
});
