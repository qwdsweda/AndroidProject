import { makeGateway } from "./gateway.mjs";
Deno.serve(makeGateway({
  endpoint: Deno.env.get("MOA_RUNPOD_ENDPOINT_ID"),
  providerKey: Deno.env.get("MOA_RUNPOD_KEY"),
  originKey: Deno.env.get("MOA_ORIGIN_SECRET"),
  teamKey: Deno.env.get("MOA_TEAM_KEY"),
}));
