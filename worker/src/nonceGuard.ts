import { DurableObject } from "cloudflare:workers";

/**
 * SQLite-backed Durable Object used strictly to prevent replay of one-time
 * device registration payloads (/v1/auth/register). Per-sticker requests stay
 * off Durable Objects so free-tier quota is never exhausted by normal traffic.
 */
export class NonceGuard extends DurableObject {
  private initialized = false;

  private ensureSchema(): void {
    if (this.initialized) return;
    this.ctx.storage.sql.exec(
      "CREATE TABLE IF NOT EXISTS nonces (nonce TEXT PRIMARY KEY, expires_at INTEGER NOT NULL)"
    );
    this.initialized = true;
  }

  async consumeNonce(nonce: string, ttlMs: number): Promise<boolean> {
    this.ensureSchema();
    const now = Date.now();
    this.ctx.storage.sql.exec("DELETE FROM nonces WHERE expires_at <= ?", now);

    const existing = this.ctx.storage.sql
      .exec("SELECT 1 FROM nonces WHERE nonce = ? LIMIT 1", nonce)
      .toArray();
    if (existing.length > 0) {
      return false;
    }

    this.ctx.storage.sql.exec(
      "INSERT INTO nonces (nonce, expires_at) VALUES (?, ?)",
      nonce,
      now + ttlMs
    );
    return true;
  }
}
