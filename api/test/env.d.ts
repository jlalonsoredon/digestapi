declare namespace Cloudflare {
  interface Env extends ServerEnv {
    TEST_MIGRATIONS: import("cloudflare:test").D1Migration[];
    TEST_CATALOG: string;
  }
  interface GlobalProps {
    mainModule: typeof import("../src/index");
  }
}

type ServerEnv = import("../src/env").Env;

declare module "*?raw" {
  const text: string;
  export default text;
}
