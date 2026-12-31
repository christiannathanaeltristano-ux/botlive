const http = require("http");

function startOverlay(mabar, port = 3000, getNowPlaying = () => null, music = null) {
  const buildStatus = () => ({
    totalCoins: mabar.data.totalCoins || 0,
    vip: mabar.data.vip || [],
    regular: mabar.data.regular || [],
    now: getNowPlaying(),
    music: music ? {
      current: music.current ? {
        title: music.current.title || music.current.query,
        query: music.current.query,
        requester: music.current.requester
      } : null,
      queue: (music.queue || []).map((q) => ({
        query: q.query,
        requester: q.requester
      }))
    } : { current: null, queue: [] }
  });

  const server = http.createServer((req, res) => {
    const urlPath = (req.url || "/").split("?")[0];
    if (urlPath === "/api/status" || urlPath === "/api/mabar") {
      res.writeHead(200, { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" });
      return res.end(JSON.stringify(buildStatus()));
    }
    res.writeHead(200, { "Content-Type": "application/json; charset=utf-8" });
    res.end(JSON.stringify({ ok: true, endpoint: "/api/status" }));
  });

  server.listen(port, "0.0.0.0", () => {
    console.log(`[OVERLAY API] aktif di http://127.0.0.1:${port}/api/status`);
  });

  return server;
}

module.exports = startOverlay;
