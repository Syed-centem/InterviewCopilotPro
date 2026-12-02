import http from "node:http";
import fs from "node:fs";
import path from "node:path";

const port = Number(process.env.PORT || 8080);
const docsDir = path.resolve(process.cwd(), "docs");

const server = http.createServer((req, res) => {
  const urlPath = (req.url || "/").split("?")[0];
  if (urlPath === "/health") {
    res.writeHead(200, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ status: "ok", app: "InterviewCopilot Pro" }));
    return;
  }

  const target = path.join(docsDir, urlPath === "/" ? "index.html" : urlPath);
  if (target.startsWith(docsDir) && fs.existsSync(target) && fs.statSync(target).isFile()) {
    res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
    fs.createReadStream(target).pipe(res);
    return;
  }

  res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
  fs.createReadStream(path.join(docsDir, "index.html")).pipe(res);
});

server.listen(port, "0.0.0.0", () => {
  console.log(`InterviewCopilot Pro showcase listening on ${port}`);
});
