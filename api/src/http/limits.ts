import { DurableObject } from "cloudflare:workers";

/** Peticiones recientes de una IP. */
export class RequestCounter extends DurableObject {
  override async alarm(): Promise<void> {
    await this.ctx.storage.deleteAll();
  }
}
