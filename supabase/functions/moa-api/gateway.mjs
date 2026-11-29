// Mobile clients never receive the provider credential. Only explicitly allowed headers are forwarded.
export function makeGateway({endpoint, providerKey, originKey, teamKey}, send = fetch) {
  if (!/^[a-zA-Z0-9-]+$/.test(endpoint || "") || !providerKey || originKey?.length < 32 ||
      !originKey || !teamKey || teamKey.length < 32) throw Error("Missing gateway configuration");
  const fail = (status, code) => Response.json({error:{code,message:code}}, {status});
  return async req => {
    if (req.headers.get("X-Moa-Team-Key") !== teamKey) return fail(403,"TEAM_ONLY");
    const input = new URL(req.url);
    // Hosted functions expose /moa-api/...; the local router can retain /functions/v1.
    const path = input.pathname.replace(/^(?:\/functions\/v1)?\/moa-api(?=\/)/,"");
    if (!(path === "/health" || /^\/v1\/(?:places\/(?:search|identify)|visits(?:\/[a-f0-9-]{36})?|me|sessions?|rooms(?:\/[a-zA-Z0-9-]+)*)$/.test(path)))
      return fail(404,"NOT_FOUND");
    if (!["GET","POST","PATCH","PUT","DELETE"].includes(req.method)) return fail(405,"METHOD_NOT_ALLOWED");
    const headers = new Headers({"Authorization":"Bearer "+providerKey,"X-Moa-Origin":originKey,"Accept":"application/json"});
    const session = req.headers.get("Authorization") || "";
    if (session.startsWith("Bearer ")) headers.set("X-Moa-Session",session.slice(7));
    const key = req.headers.get("Idempotency-Key");
    if (key) headers.set("Idempotency-Key",key);
    let body;
    if (req.body) {
      if (Number(req.headers.get("Content-Length")) > 65536) return fail(413,"BODY_TOO_LARGE");
      const reader = req.body.getReader(), chunks = [];
      let size = 0;
      for (;;) {
        const {done,value} = await reader.read(); if (done) break;
        if ((size += value.length) > 65536) { await reader.cancel(); return fail(413,"BODY_TOO_LARGE"); }
        chunks.push(value);
      }
      body = new Uint8Array(size); let offset=0;
      for (const chunk of chunks) { body.set(chunk,offset); offset+=chunk.length; }
      headers.set("Content-Type",req.headers.get("Content-Type") || "application/json");
    }
    try {
      const upstream = await send("https://"+endpoint+".api.runpod.ai"+path+input.search,
        {method:req.method,headers,body,redirect:"error",signal:AbortSignal.timeout(55000)});
      if (!upstream.headers.get("Content-Type")?.includes("application/json")) return fail(503,"WORKER_UNAVAILABLE");
      return new Response(upstream.body,{status:upstream.status, headers:{"Content-Type":"application/json; charset=utf-8","Cache-Control":"no-store"}});
    } catch { return fail(503,"WORKER_UNAVAILABLE"); }
  };
}
