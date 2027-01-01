declare namespace Cloudflare {
  // eslint-disable-next-line @typescript-eslint/no-empty-object-type -- es la forma de dar su tipo a `env`
  interface Env extends ServerEnv {}
  interface GlobalProps {
    mainModule: typeof import("../src/index");
  }
}

type ServerEnv = import("../src/env").Env;

declare module "*?raw" {
  const text: string;
  export default text;
}
