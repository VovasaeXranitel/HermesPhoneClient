import http from "node:http";
import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { execFileSync } from "node:child_process";

const listenPort = Number(process.env.HERMES_PUBLIC_PROXY_PORT || 18764);
const hermesOrigin = process.env.HERMES_ORIGIN || "http://127.0.0.1:8642";
const token = process.env.HERMES_PUBLIC_TOKEN || crypto.randomBytes(24).toString("base64url");
const wslDistro = process.env.HERMES_WSL_DISTRO || "Ubuntu-22.04";
const configuredWorkspaceRoot = process.env.HERMES_WORKSPACE || path.join(os.homedir(), "Documents", "HermesWorkspace");
const desktopExePath = process.env.HERMES_DESKTOP_EXE || path.join(os.homedir(), "AppData", "Local", "HermesStack", "hermes-desktop", "dist", "win-unpacked", "hermes-agent.exe");

function sendJson(res, status, data) {
  const body = JSON.stringify(data);
  res.writeHead(status, {
    "content-type": "application/json; charset=utf-8",
    "content-length": Buffer.byteLength(body),
    "access-control-allow-origin": "*",
    "access-control-allow-headers": "authorization, content-type",
    "access-control-allow-methods": "GET, POST, OPTIONS",
  });
  res.end(body);
}

function isAuthorized(req) {
  const header = req.headers.authorization || "";
  return header === `Bearer ${token}`;
}

function readTextSafe(file) {
  try {
    return fs.readFileSync(file, "utf8");
  } catch {
    return null;
  }
}

function readJsonSafe(file) {
  const text = readTextSafe(file);
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch (error) {
    return { error: "invalid_json", message: error.message, file };
  }
}

async function readRequestText(req) {
  const chunks = [];
  for await (const chunk of req) chunks.push(chunk);
  return chunks.length ? Buffer.concat(chunks).toString("utf8") : "";
}

async function readRequestJson(req) {
  const text = await readRequestText(req);
  if (!text.trim()) return {};
  return JSON.parse(text);
}

function readHermesTextSafe(relativePath) {
  const safeRelative = String(relativePath || "").replace(/\\/g, "/").replace(/^\/+/, "").replace(/"/g, "\\\"");
  try {
    return execFileSync("wsl.exe", ["-d", wslDistro, "bash", "-lc", `cat "$HOME/.hermes/${safeRelative}"`], {
      encoding: "utf8",
      timeout: 5000,
      windowsHide: true,
    });
  } catch {
    return null;
  }
}

function readHermesJsonSafe(relativePath) {
  const text = readHermesTextSafe(relativePath);
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch (error) {
    return { error: "invalid_json", message: error.message, file: `~/.hermes/${relativePath}` };
  }
}

function queryWslSqlite(script) {
  try {
    const output = execFileSync("wsl.exe", ["-d", wslDistro, "python3", "-c", script], {
      encoding: "utf8",
      timeout: 15000,
      windowsHide: true,
    });
    return JSON.parse(output || "null");
  } catch {
    return null;
  }
}

function runPowerShell(script) {
  return execFileSync("powershell.exe", ["-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", script], {
    encoding: "utf8",
    timeout: 30000,
    windowsHide: true,
  }).trim();
}

function runPowerShellInput(script, input) {
  return execFileSync("powershell.exe", ["-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", script], {
    input,
    encoding: "utf8",
    timeout: 30000,
    windowsHide: true,
  }).trim();
}

function runWsl(script) {
  return execFileSync("wsl.exe", ["-d", wslDistro, "bash", "-lc", script], {
    encoding: "utf8",
    timeout: 15000,
    windowsHide: true,
  }).trim();
}

function compactToolContent(content) {
  const text = String(content || "");
  if (text.length < 1200) return { content: text, compacted: false, rawContentLength: text.length };
  const firstLine = text.split(/\r?\n/).find(Boolean) || "";
  return {
    content: `Служебные данные инструмента сжаты.\n${firstLine}\n\n${text.slice(0, 900)}...`,
    compacted: true,
    rawContentLength: text.length,
  };
}

function sessionMessages(sessionId) {
  const sessionJson = JSON.stringify(String(sessionId || ""));
  const rows = queryWslSqlite(`
import json, sqlite3
from pathlib import Path
session_id = ${sessionJson}
db = Path.home() / ".hermes" / "state.db"
if not db.exists() or not session_id:
    print("[]")
    raise SystemExit
con = sqlite3.connect(str(db))
con.row_factory = sqlite3.Row
rows = con.execute("""
SELECT id, role, content, timestamp
FROM messages
WHERE session_id = ? AND role IN ('user', 'assistant', 'tool') AND content IS NOT NULL
ORDER BY timestamp, id
""", (session_id,)).fetchall()
print(json.dumps([{
    "id": r["id"],
    "role": r["role"],
    "content": r["content"],
    "timestamp": r["timestamp"],
} for r in rows], ensure_ascii=False))
con.close()
`) || [];
  return rows.map((message) => {
    if (message.role !== "tool") return message;
    return { ...message, ...compactToolContent(message.content) };
  });
}

function dbSessionSummaries(limit = 50, offset = 0) {
  return queryWslSqlite(`
import json, sqlite3
from pathlib import Path
limit = ${Number(limit)}
offset = ${Number(offset)}
db = Path.home() / ".hermes" / "state.db"
if not db.exists():
    print("[]")
    raise SystemExit
con = sqlite3.connect(str(db))
con.row_factory = sqlite3.Row
rows = con.execute("""
SELECT id, source, started_at, ended_at, message_count, model, title
FROM sessions
ORDER BY started_at DESC
LIMIT ? OFFSET ?
""", (limit, offset)).fetchall()
print(json.dumps([{
    "id": r["id"],
    "source": r["source"],
    "startedAt": r["started_at"],
    "endedAt": r["ended_at"],
    "messageCount": r["message_count"],
    "model": r["model"] or "",
    "title": r["title"] or "",
} for r in rows], ensure_ascii=False))
con.close()
`) || [];
}

function titleFromMessages(messages) {
  const firstUser = messages.find((message) => message.role === "user" && String(message.content || "").trim());
  const text = String(firstUser?.content || "").replace(/[#*_`~[\]()]/g, "").replace(/https?:\/\/\S+/g, "").replace(/\s+/g, " ").trim();
  if (!text) return "Новая сессия";
  if (text.length <= 50) return text;
  return `${text.slice(0, 47).trim()}...`;
}

function mobileSessions(options = {}) {
  const limit = Math.max(1, Math.min(100, Number(options.limit || 30)));
  const summaries = dbSessionSummaries(limit);
  return {
    sessions: summaries.map((session) => {
      const messages = options.includeMessages ? sessionMessages(session.id) : [];
      return {
        ...session,
        title: session.title || titleFromMessages(messages),
        preview: messages.findLast?.((m) => m.role === "assistant")?.content?.slice(0, 180) || "",
        messages: options.includeMessages ? messages : undefined,
      };
    }),
  };
}

function mobileSessionDetail(sessionId) {
  const [summary] = dbSessionSummaries(200).filter((item) => item.id === sessionId);
  if (!summary) return null;
  const messages = sessionMessages(sessionId);
  return {
    ...summary,
    title: summary.title || titleFromMessages(messages),
    messages,
  };
}

async function fetchHermesJson(pathname) {
  const response = await fetch(new URL(pathname, hermesOrigin), { headers: { accept: "application/json" } });
  const text = await response.text();
  if (!response.ok) throw new Error(`Hermes ${response.status}: ${text}`);
  return text ? JSON.parse(text) : {};
}

async function mobileSnapshot() {
  const [health, models] = await Promise.allSettled([
    fetchHermesJson("/health"),
    fetchHermesJson("/v1/models"),
  ]);
  return {
    generatedAt: new Date().toISOString(),
    publicProxy: { status: "ok", listenPort, hermesOrigin, auth: "bearer-token" },
    hermes: {
      health: health.status === "fulfilled" ? health.value : { error: health.reason?.message || String(health.reason) },
      models: models.status === "fulfilled" ? models.value : { error: models.reason?.message || String(models.reason) },
    },
    gateway: readHermesJsonSafe("gateway_state.json") || {},
    channels: readHermesJsonSafe("channel_directory.json") || { platforms: {} },
  };
}

function workspaceRoot() {
  return configuredWorkspaceRoot;
}

function safeWorkspacePath(relativePath = "") {
  const root = workspaceRoot();
  const target = path.resolve(root, relativePath || ".");
  if (target !== root && !target.startsWith(root + path.sep)) return null;
  return target;
}

function listWorkspaceFiles() {
  const root = workspaceRoot();
  const items = [];
  function walk(dir, depth) {
    if (depth > 2 || items.length >= 80) return;
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const target = path.join(dir, entry.name);
      const stat = fs.statSync(target);
      items.push({
        name: entry.name,
        path: path.relative(root, target),
        type: entry.isDirectory() ? "directory" : "file",
        size: stat.size,
        modifiedAt: stat.mtime.toISOString(),
      });
      if (entry.isDirectory()) walk(target, depth + 1);
    }
  }
  try {
    if (fs.existsSync(root)) walk(root, 0);
  } catch {}
  return { root, items };
}

function readWorkspaceFile(relativePath) {
  const target = safeWorkspacePath(relativePath);
  if (!target || !fs.existsSync(target) || fs.statSync(target).isDirectory()) return { error: "file_not_found" };
  const stat = fs.statSync(target);
  if (stat.size > 512 * 1024) return { error: "file_too_large", size: stat.size };
  return { path: path.relative(workspaceRoot(), target), size: stat.size, modifiedAt: stat.mtime.toISOString(), content: fs.readFileSync(target, "utf8") };
}

function controlActions() {
  return {
    actions: [
      { id: "refresh_status", title: "Refresh status", destructive: false },
      { id: "restart_gateway", title: "Restart Gateway", destructive: true },
      { id: "open_desktop", title: "Open Desktop", destructive: false },
      { id: "restart_desktop", title: "Restart Desktop", destructive: true },
    ],
  };
}

async function runControlAction(action) {
  if (action === "refresh_status") return { action, result: await mobileSnapshot() };
  if (action === "restart_gateway") {
    runWsl("mkdir -p \"$HOME/.hermes/logs\"; nohup \"$HOME/.hermes/hermes-agent/hermes\" gateway run --replace --accept-hooks > \"$HOME/.hermes/logs/mobile-gateway-restart.log\" 2>&1 &");
    return { action, status: "requested" };
  }
  if (action === "open_desktop") {
    runPowerShell(`Start-Process -FilePath '${desktopExePath}' -WorkingDirectory '${path.dirname(desktopExePath)}'`);
    return { action, status: "started" };
  }
  if (action === "restart_desktop") {
    runPowerShell("Get-Process hermes-agent -ErrorAction SilentlyContinue | Stop-Process -Force");
    runPowerShell(`Start-Process -FilePath '${desktopExePath}' -WorkingDirectory '${path.dirname(desktopExePath)}'`);
    return { action, status: "restarted" };
  }
  return { action, status: "unknown_action" };
}

const server = http.createServer(async (req, res) => {
  if (req.method === "OPTIONS") return sendJson(res, 204, {});
  if (req.url === "/proxy-health") return sendJson(res, 200, { status: "ok", proxy: "hermes-public-proxy" });
  if (!isAuthorized(req)) return sendJson(res, 401, { error: "missing_or_invalid_bearer_token" });

  try {
    const requestUrl = new URL(req.url || "/", "http://127.0.0.1");
    if (requestUrl.pathname === "/mobile/status" || requestUrl.pathname === "/mobile/desktop") return sendJson(res, 200, await mobileSnapshot());
    if (requestUrl.pathname === "/mobile/channels") return sendJson(res, 200, readHermesJsonSafe("channel_directory.json") || { platforms: {} });
    if (requestUrl.pathname === "/mobile/gateway") return sendJson(res, 200, readHermesJsonSafe("gateway_state.json") || { error: "gateway_state_not_found" });
    if (requestUrl.pathname === "/mobile/files") return sendJson(res, 200, listWorkspaceFiles());
    if (requestUrl.pathname === "/mobile/files/read") return sendJson(res, 200, readWorkspaceFile(requestUrl.searchParams.get("path") || ""));
    if (requestUrl.pathname === "/mobile/clipboard") {
      if (req.method === "GET") return sendJson(res, 200, { text: runPowerShell("Get-Clipboard -Raw") });
      if (req.method === "POST") {
        const body = await readRequestJson(req);
        runPowerShellInput("[Console]::InputEncoding=[System.Text.Encoding]::UTF8; Set-Clipboard -Value ([Console]::In.ReadToEnd())", String(body.text || ""));
        return sendJson(res, 200, { status: "ok" });
      }
      return sendJson(res, 405, { error: "method_not_allowed" });
    }
    if (requestUrl.pathname === "/mobile/control/actions") return sendJson(res, 200, controlActions());
    if (requestUrl.pathname === "/mobile/control") {
      if (req.method !== "POST") return sendJson(res, 405, { error: "method_not_allowed", expected: "POST" });
      const body = await readRequestJson(req);
      return sendJson(res, 200, await runControlAction(String(body.action || "")));
    }
    if (requestUrl.pathname.startsWith("/mobile/sessions/")) {
      const sessionId = decodeURIComponent(requestUrl.pathname.slice("/mobile/sessions/".length));
      const session = mobileSessionDetail(sessionId);
      if (!session) return sendJson(res, 404, { error: "session_not_found", id: sessionId });
      return sendJson(res, 200, session);
    }
    if (requestUrl.pathname === "/mobile/sessions") return sendJson(res, 200, mobileSessions({ includeMessages: requestUrl.searchParams.get("messages") === "1", limit: requestUrl.searchParams.get("limit") || 30 }));

    const target = new URL(req.url || "/", hermesOrigin);
    const requestText = await readRequestText(req);
    const body = requestText ? Buffer.from(requestText, "utf8") : undefined;
    const headers = { ...req.headers };
    delete headers.host;
    const response = await fetch(target, { method: req.method, headers, body });
    const text = await response.text();
    res.writeHead(response.status, { "content-type": response.headers.get("content-type") || "application/json; charset=utf-8" });
    res.end(text);
  } catch (error) {
    sendJson(res, 502, { error: "proxy_failed", message: error.message });
  }
});

server.listen(listenPort, "127.0.0.1", () => {
  console.log(`HERMES_PUBLIC_PROXY_URL=http://127.0.0.1:${listenPort}`);
  console.log(`HERMES_PUBLIC_TOKEN=${token}`);
});
