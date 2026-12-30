/**
 * 米云相册下载站：APK 分片存储，按 manifest 顺序拼接后以单个响应下发。
 * Pages 单文件上限 25 MiB，故 APK 切成 24 MiB 分片放在 /download/parts/。
 */

const APK_PATH = /^\/download\/([A-Za-z0-9._-]+\.apk)$/;
const UPDATE_PATH = /^\/update\/(latest|beta|changelog)\.json$/;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (UPDATE_PATH.test(url.pathname)) {
      const res = await env.ASSETS.fetch(new URL(url.pathname, url).toString());
      const headers = new Headers(res.headers);
      headers.set("cache-control", "no-cache");
      headers.set("access-control-allow-origin", "*");
      return new Response(res.body, { status: res.status, headers });
    }

    const apk = url.pathname.match(APK_PATH);
    if (apk) return serveApk(request, env, url, apk[1]);

    return env.ASSETS.fetch(request);
  },
};

async function serveApk(request, env, url, name) {
  const manifestRes = await env.ASSETS.fetch(
    new URL(`/download/parts/${name}.manifest.json`, url).toString(),
  );
  if (!manifestRes.ok) {
    const match = name.match(/^MiCloudGallery-(.+)\.apk$/);
    if (match) {
      const target = `https://github.com/CN0721/MiCloudGallery/releases/download/v${match[1]}/${name}`;
      try {
        const upstream = await fetch(target, {
          method: request.method === "HEAD" ? "HEAD" : "GET",
          redirect: "follow",
          headers: { "User-Agent": "MiCloudGallery-Site" },
        });
        if (!upstream.ok) throw new Error(`upstream ${upstream.status}`);
        const headers = new Headers({
          "content-type": "application/vnd.android.package-archive",
          "cache-control": "no-store",
          "access-control-allow-origin": "*",
        });
        const len = upstream.headers.get("content-length");
        if (len) headers.set("content-length", len);
        return new Response(request.method === "HEAD" ? null : upstream.body, { status: 200, headers });
      } catch (e) {
        return new Response("安装包暂时不可用\n", {
          status: 502,
          headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "no-store" },
        });
      }
    }
    return new Response("安装包不存在\n", {
      status: 404,
      headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "no-store" },
    });
  }

  let manifest;
  try {
    manifest = await manifestRes.json();
  } catch {
    return new Response("安装包清单损坏\n", {
      status: 500,
      headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "no-store" },
    });
  }

  const parts = Array.isArray(manifest.parts) ? manifest.parts : [];
  if (!parts.length) {
    return new Response("安装包分片缺失\n", {
      status: 500,
      headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "no-store" },
    });
  }

  const headers = new Headers({
    "content-type": manifest.type || "application/vnd.android.package-archive",
    "cache-control": "no-store",
    "access-control-allow-origin": "*",
  });
  if (manifest.size) headers.set("content-length", String(manifest.size));

  if (request.method === "HEAD") return new Response(null, { headers });

  const cursor = { index: 0, reader: null };
  const stream = new ReadableStream({
    async pull(controller) {
      while (cursor.index < parts.length) {
        if (!cursor.reader) {
          const res = await env.ASSETS.fetch(new URL(parts[cursor.index], url).toString());
          if (!res.ok || !res.body) {
            controller.error(new Error(`part ${cursor.index + 1} unavailable`));
            return;
          }
          cursor.reader = res.body.getReader();
        }
        const { done, value } = await cursor.reader.read();
        if (done) {
          cursor.reader = null;
          cursor.index += 1;
          continue;
        }
        controller.enqueue(value);
        return;
      }
      controller.close();
    },
    cancel() {
      cursor.reader?.cancel();
    },
  });

  return new Response(stream, { headers });
}
