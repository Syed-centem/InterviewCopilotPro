import http from "node:http";
import fs from "node:fs";
import path from "node:path";

const port = Number(process.env.PORT || 8080);
const docsDir = path.resolve(process.cwd(), "docs");
const localApk = path.resolve(process.cwd(), "app/build/outputs/apk/debug/app-debug.apk");

const mimeTypes = {
  ".html": "text/html; charset=utf-8",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".svg": "image/svg+xml",
  ".css": "text/css; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".apk": "application/vnd.android.package-archive"
};

const server = http.createServer((req, res) => {
  const urlPath = (req.url || "/").split("?")[0];
  if (urlPath === "/health") {
    res.writeHead(200, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ status: "ok", app: "InterviewCopilot Pro" }));
    return;
  }

  if (urlPath === "/download/app-debug.apk" && fs.existsSync(localApk)) {
    res.writeHead(200, {
      "Content-Type": mimeTypes[".apk"],
      "Content-Disposition": 'attachment; filename="InterviewCopilotPro-debug.apk"'
    });
    fs.createReadStream(localApk).pipe(res);
    return;
  }

  const relativePath = urlPath === "/" ? "index.html" : urlPath.replace(/^\/+/, "");
  const target = path.resolve(docsDir, relativePath);
  if (target.startsWith(docsDir) && fs.existsSync(target) && fs.statSync(target).isFile()) {
    const ext = path.extname(target).toLowerCase();
    res.writeHead(200, { "Content-Type": mimeTypes[ext] || "application/octet-stream" });
    fs.createReadStream(target).pipe(res);
    return;
  }

  res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
  fs.createReadStream(path.join(docsDir, "index.html")).pipe(res);
});

server.listen(port, "0.0.0.0", () => {
  console.log(`InterviewCopilot Pro showcase listening on http://localhost:${port}`);
});
