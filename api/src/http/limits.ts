import { DurableObject } from "cloudflare:workers";
import { keyedHash } from "../domain/hash";
import type { Env } from "../env";

export type Operation = "products" | "ingredientSearch" | "ingredientDownload" | "wrongKey";
export type Limits = Record<Operation, { requests: number; seconds: number }>;
export type Allowance = { allowed: true } | { allowed: false; retryAfter: number };

interface Window {
  count: number;
  endsAt: number;
}

/** Peticiones recientes de una IP, de la que solo conoce la huella. Se borra solo al acabar la última ventana. */
export class RequestCounter extends DurableObject {
  async hit(operation: Operation, requests: number, seconds: number): Promise<Allowance> {
    const now = Date.now();
    const saved = await this.ctx.storage.get<Window>(operation);
    const current = saved && saved.endsAt > now ? saved : { count: 0, endsAt: now + seconds * 1000 };
    if (current.count >= requests) return { allowed: false, retryAfter: Math.ceil((current.endsAt - now) / 1000) };
    await this.ctx.storage.put<Window>(operation, { ...current, count: current.count + 1 });
    if (current.endsAt > ((await this.ctx.storage.getAlarm()) ?? 0)) await this.ctx.storage.setAlarm(current.endsAt);
    return { allowed: true };
  }

  override async alarm(): Promise<void> {
    await this.ctx.storage.deleteAll();
  }
}

export async function countRequest(env: Env, ip: string, operation: Operation): Promise<Allowance> {
  if (!env.IP_SALT) throw new Error("Falta IP_SALT");
  const { requests, seconds } = env.LIMITS[operation];
  return env.COUNTERS.getByName(await keyedHash(env.IP_SALT, clientNetwork(ip))).hit(operation, requests, seconds);
}

/** La IP, o su bloque /64 si es IPv6: una sola conexión puede usar cualquiera de las de dentro. */
export function clientNetwork(ip: string): string {
  if (!ip.includes(":")) return ip;
  const [before = "", after] = ip.split("::");
  const head = before.split(":").filter(Boolean);
  const tail = (after ?? "").split(":").filter(Boolean);
  const zeros = Array<string>(Math.max(0, 8 - head.length - tail.length)).fill("0");
  return [...head, ...zeros, ...tail]
    .slice(0, 4)
    .map((part) => parseInt(part, 16).toString(16))
    .join(":");
}
