import http from "node:http";
import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { execFileSync } from "node:child_process";

const listenPort = Number(process.env.HERMES_PUBLIC_PROXY_PORT || 18764);
const listenHost = process.env.HERMES_PUBLIC_PROXY_BIND || "127.0.0.1";
const hermesOrigin = process.env.HERMES_ORIGIN || "http://127.0.0.1:8642";
const kanbanOrigin = process.env.HERMES_KANBAN_ORIGIN || "http://127.0.0.1:27124";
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
    "access-control-allow-methods": "GET, POST, PUT, DELETE, OPTIONS",
  });
  res.end(body);
}

function sendHtml(res, status, html) {
  res.writeHead(status, {
    "content-type": "text/html; charset=utf-8",
    "content-length": Buffer.byteLength(html),
    "cache-control": "no-store",
  });
  res.end(html);
}

function sendText(res, status, text, contentType = "text/plain; charset=utf-8") {
  res.writeHead(status, {
    "content-type": contentType,
    "content-length": Buffer.byteLength(text),
    "cache-control": "public, max-age=3600",
  });
  res.end(text);
}

function landingPage() {
  return `<!doctype html>
<html lang="ru">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="theme-color" content="#091411">
  <meta name="description" content="Great Hermes развивает идею ИИ-агентов: от командной строки на ПК до личного помощника, с которым можно общаться в мессенджере, на телефоне, на часах и в любом удобном интерфейсе.">
  <title>Great Hermes</title>
  <link rel="icon" href="/favicon.svg" type="image/svg+xml">
  <style>
    :root {
      --bg: #07110f;
      --bg-2: #10231e;
      --surface: rgba(236, 229, 201, 0.075);
      --surface-strong: rgba(236, 229, 201, 0.13);
      --text: #f6f1df;
      --muted: #aeb9aa;
      --line: rgba(246, 241, 223, 0.14);
      --gold: #e7b949;
      --mint: #7ed9b8;
      --blue: #78c5ff;
      --rust: #d9783f;
      --shadow: 0 24px 80px rgba(0, 0, 0, 0.42);
      --radius: 28px;
    }

    * { box-sizing: border-box; }
    html {
      scroll-behavior: smooth;
      background: var(--bg);
    }
    body {
      margin: 0;
      min-height: 100vh;
      color: var(--text);
      background-color: var(--bg);
      background:
        radial-gradient(circle at 18% 12%, rgba(231, 185, 73, 0.23), transparent 28rem),
        radial-gradient(circle at 82% 8%, rgba(126, 217, 184, 0.18), transparent 26rem),
        linear-gradient(135deg, var(--bg), #0a1518 48%, #10140c);
      font-family: Bahnschrift, "Segoe UI Variable", "Aptos", sans-serif;
      line-height: 1.5;
      overflow-x: hidden;
    }

    body::before {
      content: "";
      position: fixed;
      inset: 0;
      pointer-events: none;
      background-image:
        linear-gradient(rgba(246, 241, 223, 0.045) 1px, transparent 1px),
        linear-gradient(90deg, rgba(246, 241, 223, 0.035) 1px, transparent 1px);
      background-size: 56px 56px;
      mask-image: linear-gradient(to bottom, black, transparent 78%);
    }

    a { color: inherit; text-decoration: none; }
    .shell { width: min(1160px, calc(100% - 40px)); margin: 0 auto; }

    header {
      position: sticky;
      top: 0;
      z-index: 10;
      backdrop-filter: blur(18px);
      background: rgba(7, 17, 15, 0.72);
      border-bottom: 1px solid var(--line);
    }

    .nav {
      height: 76px;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 20px;
    }

    .brand {
      display: flex;
      align-items: center;
      gap: 13px;
      font-weight: 800;
      letter-spacing: 0.02em;
    }

    .mark {
      width: 42px;
      height: 42px;
      border-radius: 16px;
      display: grid;
      place-items: center;
      background: conic-gradient(from 210deg, var(--gold), var(--mint), #162a22, var(--gold));
      box-shadow: 0 0 0 1px rgba(246, 241, 223, 0.16), 0 12px 34px rgba(231, 185, 73, 0.23);
    }

    .mark svg { width: 25px; height: 25px; color: #06100d; }
    .nav-links { display: flex; gap: 22px; color: var(--muted); font-size: 14px; }
    .nav-links a:hover { color: var(--text); }

    .hero {
      min-height: calc(100vh - 76px);
      display: grid;
      grid-template-columns: 1.02fr 0.98fr;
      align-items: center;
      gap: 48px;
      padding: 70px 0 86px;
    }

    .hero > * { min-width: 0; }

    h1 {
      margin: 0;
      max-width: 760px;
      font-size: clamp(48px, 7.8vw, 104px);
      line-height: 0.91;
      letter-spacing: -0.075em;
      font-weight: 900;
    }

    .hero p {
      margin: 28px 0 0;
      max-width: 650px;
      color: var(--muted);
      font-size: clamp(18px, 2vw, 22px);
    }

    .actions { display: flex; flex-wrap: wrap; gap: 14px; margin-top: 36px; }
    .button {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      min-height: 48px;
      padding: 0 20px;
      border-radius: 999px;
      font-weight: 800;
      border: 1px solid var(--line);
    }

    .button.primary {
      color: #06100d;
      background: linear-gradient(135deg, var(--gold), #f1df91);
      box-shadow: 0 18px 38px rgba(231, 185, 73, 0.22);
    }

    .button.secondary { background: rgba(246, 241, 223, 0.07); color: var(--text); }

    .terminal {
      position: relative;
      min-width: 0;
      border: 1px solid var(--line);
      border-radius: var(--radius);
      background: linear-gradient(180deg, rgba(246, 241, 223, 0.1), rgba(246, 241, 223, 0.045));
      box-shadow: var(--shadow);
      overflow: hidden;
    }

    .terminal::after {
      content: "";
      position: absolute;
      inset: -1px;
      border-radius: inherit;
      pointer-events: none;
      background: linear-gradient(135deg, rgba(231, 185, 73, 0.28), transparent 32%, rgba(126, 217, 184, 0.22));
      mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0);
      mask-composite: exclude;
      padding: 1px;
    }

    .terminal-top {
      display: flex;
      align-items: center;
      gap: 8px;
      height: 52px;
      padding: 0 18px;
      border-bottom: 1px solid var(--line);
      background: rgba(0, 0, 0, 0.22);
    }

    .dot { width: 10px; height: 10px; border-radius: 50%; background: var(--rust); }
    .dot:nth-child(2) { background: var(--gold); }
    .dot:nth-child(3) { background: var(--mint); }
    .terminal-title {
      min-width: 0;
      margin-left: 10px;
      color: var(--muted);
      font-family: "Cascadia Code", Consolas, monospace;
      font-size: 12px;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }

    .terminal-body {
      padding: 24px;
      font-family: "Cascadia Code", Consolas, monospace;
      font-size: 13px;
      color: #dbe6d3;
    }

    .line { display: flex; gap: 12px; padding: 10px 0; border-bottom: 1px solid rgba(246, 241, 223, 0.08); }
    .line:last-child { border-bottom: 0; }
    .key { width: 126px; color: var(--gold); flex: 0 0 auto; }
    .value { min-width: 0; color: var(--text); overflow-wrap: anywhere; }
    .ok { color: var(--mint); }

    section { padding: 88px 0; }
    .section-head {
      display: flex;
      align-items: end;
      justify-content: space-between;
      gap: 28px;
      margin-bottom: 30px;
    }

    h2 {
      margin: 0;
      font-size: clamp(34px, 4vw, 58px);
      line-height: 1;
      letter-spacing: -0.055em;
    }

    .section-head p { max-width: 520px; margin: 0; color: var(--muted); font-size: 17px; }

    .grid {
      display: grid;
      grid-template-columns: repeat(3, 1fr);
      gap: 18px;
    }

    .panel {
      min-height: 230px;
      padding: 24px;
      border: 1px solid var(--line);
      border-radius: 24px;
      background: var(--surface);
      box-shadow: 0 18px 44px rgba(0, 0, 0, 0.16);
    }

    .panel strong {
      display: block;
      margin-bottom: 12px;
      font-size: 22px;
      letter-spacing: -0.025em;
    }

    .panel p { margin: 0; color: var(--muted); }
    .panel.wide { grid-column: span 2; }
    .panel.hot { background: linear-gradient(160deg, rgba(231, 185, 73, 0.16), rgba(126, 217, 184, 0.07)); }

    .map {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 18px;
      align-items: stretch;
    }

    .flow {
      padding: 28px;
      border-radius: var(--radius);
      border: 1px solid var(--line);
      background: rgba(0, 0, 0, 0.18);
    }

    .node {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 18px;
      padding: 18px;
      margin-bottom: 12px;
      border-radius: 18px;
      background: var(--surface-strong);
      border: 1px solid rgba(246, 241, 223, 0.1);
    }

    .node span { color: var(--muted); font-size: 14px; }
    .node:last-child { margin-bottom: 0; }

    .status-list {
      display: grid;
      gap: 12px;
    }

    .status {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 16px 18px;
      border-radius: 18px;
      border: 1px solid var(--line);
      background: rgba(246, 241, 223, 0.055);
    }

    .pulse {
      width: 11px;
      height: 11px;
      border-radius: 50%;
      background: var(--mint);
      box-shadow: 0 0 0 6px rgba(126, 217, 184, 0.12);
      flex: 0 0 auto;
    }

    footer {
      padding: 40px 0 56px;
      color: var(--muted);
      border-top: 1px solid var(--line);
    }

    @media (max-width: 900px) {
      .nav { height: auto; padding: 18px 0; align-items: flex-start; }
      .nav-links { display: none; }
      .hero, .map { grid-template-columns: 1fr; }
      .hero { min-height: 0; padding-top: 48px; }
      .grid { grid-template-columns: 1fr; }
      .panel.wide { grid-column: auto; }
      .section-head { display: block; }
      .section-head p { margin-top: 16px; }
      section { padding: 62px 0; }
    }

    @media (max-width: 560px) {
      .shell { width: 100%; padding-inline: 16px; }
      .hero { display: block; padding-top: 42px; }
      h1 {
        max-width: 100%;
        font-size: clamp(31px, 8.7vw, 36px);
        line-height: 1.02;
        letter-spacing: -0.045em;
        overflow-wrap: anywhere;
      }
      .hero p { max-width: 100%; font-size: 17px; overflow-wrap: anywhere; }
      .actions { display: grid; grid-template-columns: 1fr; gap: 12px; }
      .terminal { width: 100%; max-width: 100%; margin-top: 36px; }
      .terminal-body { padding: 18px; font-size: 12px; }
      .line { display: grid; grid-template-columns: 88px minmax(0, 1fr); gap: 10px; }
      .key { width: auto; }
      .button { width: 100%; padding: 0 16px; }
    }
  </style>
</head>
<body>
  <header>
    <div class="shell nav">
      <a class="brand" href="/">
        <span class="mark" aria-hidden="true">
          <svg viewBox="0 0 32 32" fill="none">
            <path d="M6 17.4 16 5l10 12.4-10 9.6-10-9.6Z" fill="currentColor" opacity=".28"/>
            <path d="M9 17.2 16 8l7 9.2-7 6.8-7-6.8Z" fill="currentColor"/>
            <path d="M16 8v16M9 17.2h14" stroke="#e7b949" stroke-width="2" stroke-linecap="round"/>
          </svg>
        </span>
        <span>Great Hermes</span>
      </a>
      <nav class="nav-links" aria-label="Навигация">
        <a href="#mission">Миссия</a>
        <a href="#product">Продукт</a>
        <a href="#principles">Принципы</a>
      </nav>
    </div>
  </header>

  <main>
    <div class="shell hero">
      <div>
        <h1>ИИ-помощник, который всегда рядом.</h1>
        <p>Great Hermes переносит идею ИИ-агентов за пределы командной строки. С ним можно работать на ПК, писать ему в мессенджере, управлять задачами с телефона или быстро обратиться с часов.</p>
        <div class="actions">
          <a class="button primary" href="#mission">Зачем мы это делаем</a>
          <a class="button secondary" href="#product">Как это работает</a>
        </div>
      </div>

      <div class="terminal" aria-label="Идея проекта">
        <div class="terminal-top">
          <span class="dot"></span><span class="dot"></span><span class="dot"></span>
          <span class="terminal-title">hermes.thegreathermes.us</span>
        </div>
        <div class="terminal-body">
          <div class="line"><span class="key">идея</span><span class="value ok">один помощник во всех рабочих каналах</span></div>
          <div class="line"><span class="key">ПК</span><span class="value">центр силы, файлов и рабочих инструментов</span></div>
          <div class="line"><span class="key">чат</span><span class="value">мессенджер становится быстрым входом</span></div>
          <div class="line"><span class="key">на ходу</span><span class="value">телефон и часы помогают не выпадать из процесса</span></div>
          <div class="line"><span class="key">итог</span><span class="value ok">меньше переключений, больше сделанной работы</span></div>
        </div>
      </div>
    </div>

    <section id="mission">
      <div class="shell">
        <div class="section-head">
          <h2>Миссия</h2>
          <p>Мы хотим сделать ИИ-агента ближе к личному рабочему помощнику: он знает контекст, доступен там, где удобно человеку, и помогает не только говорить о задачах, но и выполнять их.</p>
        </div>
        <div class="grid">
          <article class="panel hot wide">
            <strong>Выйти за пределы CLI</strong>
            <p>ИИ-агенты уже умеют помогать в терминале и редакторе кода. Great Hermes расширяет эту идею до привычной среды человека: мессенджеров, мобильного приложения, часов и рабочих интерфейсов.</p>
          </article>
          <article class="panel">
            <strong>Быть рядом</strong>
            <p>Не всегда удобно открывать ПК или запускать консоль. Иногда достаточно написать короткое сообщение, надиктовать запрос с часов или посмотреть статус задачи с телефона.</p>
          </article>
          <article class="panel">
            <strong>Понимать задачу</strong>
            <p>Помощник должен помнить контекст, понимать цель и не теряться между каналами общения. Начать можно в чате, продолжить на телефоне, а результат увидеть на ПК.</p>
          </article>
          <article class="panel">
            <strong>Помогать действием</strong>
            <p>Ценность не в красивом ответе, а в движении задачи вперёд: найти информацию, подготовить план, проверить состояние, собрать результат и подсказать следующий шаг.</p>
          </article>
          <article class="panel">
            <strong>Оставлять контроль</strong>
            <p>Человек задаёт направление и принимает важные решения. Hermes помогает с рутиной, следит за процессом и объясняет, что происходит.</p>
          </article>
          <article class="panel">
            <strong>Работать в жизни</strong>
            <p>Проект ориентирован на повседневные задачи: разработку, документы, планирование, сообщения, проверки, напоминания и управление рабочей средой.</p>
          </article>
        </div>
      </div>
    </section>

    <section id="product">
      <div class="shell">
        <div class="section-head">
          <h2>Что создаём</h2>
          <p>Мы собираем универсальный слой общения с ИИ-помощником. Он может жить на ПК, в телефоне, в часах и в мессенджерах, сохраняя единый контекст и общий ход работы.</p>
        </div>
        <div class="map">
          <div class="flow">
            <div class="node"><strong>ПК</strong><span>место, где доступны файлы, проекты и рабочие инструменты</span></div>
            <div class="node"><strong>Мессенджеры</strong><span>быстрый способ написать помощнику как человеку</span></div>
            <div class="node"><strong>Телефон</strong><span>карманный пульт для задач, статусов и диалогов</span></div>
            <div class="node"><strong>Часы</strong><span>короткие голосовые команды без лишних действий</span></div>
          </div>
          <div class="flow">
            <div class="node"><strong>Единый контекст</strong><span>помощник помнит, что уже обсуждалось и делалось</span></div>
            <div class="node"><strong>Единый процесс</strong><span>задача не теряется при переходе между устройствами</span></div>
            <div class="node"><strong>Единый помощник</strong><span>разные интерфейсы ведут к одной рабочей системе</span></div>
            <div class="node"><strong>Единый результат</strong><span>меньше ручной рутины и больше завершённых дел</span></div>
          </div>
        </div>
      </div>
    </section>

    <section id="principles">
      <div class="shell">
        <div class="section-head">
          <h2>Принципы</h2>
          <p>Мы не хотим делать ещё один чат с ИИ. Мы хотим сделать помощника, который органично встраивается в работу и остаётся понятным человеку.</p>
        </div>
        <div class="status-list">
          <div class="status"><span class="pulse"></span><span>Общение должно быть естественным: написать, сказать голосом или нажать одну понятную кнопку.</span></div>
          <div class="status"><span class="pulse"></span><span>Интерфейс не должен мешать. На каждом устройстве показываем только то, что действительно нужно в этот момент.</span></div>
          <div class="status"><span class="pulse"></span><span>Помощник должен быть полезен в реальной работе, а не только демонстрировать возможности модели.</span></div>
          <div class="status"><span class="pulse"></span><span>Человек остаётся главным: Hermes предлагает, выполняет и объясняет, но не забирает контроль.</span></div>
        </div>
      </div>
    </section>
  </main>

  <footer>
    <div class="shell">Great Hermes · один ИИ-помощник для ПК, телефона, часов и мессенджеров</div>
  </footer>
</body>
</html>`;
}

function faviconSvg() {
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64">
  <defs>
    <linearGradient id="g" x1="10" y1="8" x2="56" y2="58" gradientUnits="userSpaceOnUse">
      <stop stop-color="#e7b949"/><stop offset=".52" stop-color="#7ed9b8"/><stop offset="1" stop-color="#10231e"/>
    </linearGradient>
  </defs>
  <rect width="64" height="64" rx="18" fill="#07110f"/>
  <path d="M14 34 32 10l18 24-18 20-18-20Z" fill="url(#g)"/>
  <path d="M22 34 32 20l10 14-10 11-10-11Z" fill="#07110f" opacity=".92"/>
  <path d="M32 18v28M21 34h22" stroke="#e7b949" stroke-width="4" stroke-linecap="round"/>
</svg>`;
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
  for await (const chunk of req) {
    chunks.push(chunk);
  }
  return chunks.length ? Buffer.concat(chunks).toString("utf8") : "";
}

async function readRequestJson(req) {
  const text = await readRequestText(req);
  if (!text.trim()) return {};
  return JSON.parse(text);
}

function readWslTextSafe(wslPath) {
  try {
    return execFileSync("wsl.exe", ["-d", wslDistro, "bash", "-lc", `cat ${JSON.stringify(wslPath)}`], {
      encoding: "utf8",
      timeout: 5000,
      windowsHide: true,
    });
  } catch {
    return null;
  }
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

function readWslJsonSafe(wslPath) {
  const text = readWslTextSafe(wslPath);
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch (error) {
    return { error: "invalid_json", message: error.message, file: wslPath };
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
    return {
      ...message,
      ...compactToolContent(message.content),
    };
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

function cachedSessionSummaries() {
  const cached = readHermesJsonSafe("desktop/sessions.json");
  return Array.isArray(cached?.sessions) ? cached.sessions : [];
}

function titleFromMessages(messages) {
  const firstUser = messages.find((message) => message.role === "user" && String(message.content || "").trim());
  const text = String(firstUser?.content || "").replace(/[#*_`~[\]()]/g, "").replace(/https?:\/\/\S+/g, "").replace(/\s+/g, " ").trim();
  if (!text) return "Новая сессия";
  if (text.length <= 50) return text;
  return `${text.slice(0, 47).trim()}...`;
}

function parseJsonLoose(value) {
  if (typeof value !== "string") return null;
  const text = value.trim();
  if (!text || (!text.startsWith("{") && !text.startsWith("["))) return null;
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

function shorten(text, max = 180) {
  const normalized = String(text || "").replace(/\s+/g, " ").trim();
  if (normalized.length <= max) return normalized;
  return `${normalized.slice(0, max - 3).trim()}...`;
}

function compactToolContent(content) {
  const raw = String(content || "");
  const parsed = parseJsonLoose(raw);
  const nested = parsed && typeof parsed.result === "string" ? parseJsonLoose(parsed.result) : null;
  const target = nested || parsed;
  let summary = "";

  if (target && typeof target === "object" && !Array.isArray(target)) {
    if (target.success === false || target.error) {
      summary = `Ошибка инструмента: ${shorten(target.error || target.analysis || raw)}`;
    } else if (target.windowTitle || target.windowClassName || target.elementCount || target.elements) {
      const title = target.windowTitle || target.name || "окно";
      const count = target.elementCount || (Array.isArray(target.elements) ? target.elements.length : 0);
      const rect = target.windowRect ? `${target.windowRect.width || "?"}x${target.windowRect.height || "?"}` : "";
      summary = `Снимок интерфейса: ${title}${count ? `, элементов: ${count}` : ""}${rect ? `, ${rect}` : ""}`;
    } else if (target.windowTitle || target.words) {
      const title = target.windowTitle || "экран";
      const count = Array.isArray(target.words) ? target.words.length : 0;
      summary = `OCR экрана: ${title}${count ? `, слов: ${count}` : ""}`;
    } else if (target.name || target.description) {
      summary = `${target.name || "Результат инструмента"}${target.description ? `: ${shorten(target.description, 140)}` : ""}`;
    } else {
      const keys = Object.keys(target).slice(0, 5);
      summary = `Результат инструмента: ${keys.join(", ") || "JSON"}`;
    }
  } else if (parsed && typeof parsed.result === "string") {
    summary = shorten(parsed.result);
  } else {
    summary = shorten(raw);
  }

  return {
    content: summary || "Инструмент выполнил действие.",
    compacted: raw.length > summary.length,
    rawContentLength: raw.length,
  };
}

function mobileSessions(options = {}) {
  const includeMessages = Boolean(options.includeMessages);
  const limit = Math.min(Math.max(Number(options.limit || 30), 1), 100);
  const summaries = dbSessionSummaries(limit, 0);
  const fallback = summaries.length ? summaries : cachedSessionSummaries();
  const sessions = fallback.map((session) => {
    const messages = includeMessages ? sessionMessages(session.id) : [];
    const title = session.title || (includeMessages ? titleFromMessages(messages) : "Новая сессия");
    const result = {
      ...session,
      title,
      messageCount: includeMessages ? (messages.length || session.messageCount || 0) : (session.messageCount || 0),
      preview: includeMessages ? (messages.find((message) => message.role === "user")?.content || messages[0]?.content || "") : "",
    };
    if (includeMessages) result.messages = messages;
    return result;
  });
  return {
    sessions,
    lastSync: Math.floor(Date.now() / 1000),
    includesMessages: includeMessages,
  };
}

function mobileSessionDetail(sessionId) {
  const summaries = dbSessionSummaries(100, 0);
  const summary = summaries.find((item) => item.id === sessionId);
  const messages = sessionMessages(sessionId);
  if (!messages.length && !summary) return null;
  return {
    ...(summary || {}),
    id: sessionId,
    title: summary?.title || titleFromMessages(messages),
    source: summary?.source || "unknown",
    startedAt: summary?.startedAt || messages[0]?.timestamp || null,
    endedAt: summary?.endedAt || null,
    messageCount: messages.length,
    model: summary?.model || "",
    preview: messages.find((message) => message.role === "user")?.content || messages[0]?.content || "",
    messages,
  };
}

function parseCodexMcpServers() {
  const configPath = path.join(os.homedir(), ".codex", "config.toml");
  const text = readTextSafe(configPath) || "";
  const servers = [];
  const regex = /^\[mcp_servers\.([^\].]+)\]([\s\S]*?)(?=^\[|(?![\s\S]))/gm;
  let match;
  while ((match = regex.exec(text)) !== null) {
    const block = match[2] || "";
    const command = (block.match(/^\s*command\s*=\s*["']([^"']+)["']/m) || [])[1] || "";
    const argsLine = (block.match(/^\s*args\s*=\s*\[([^\]]*)\]/m) || [])[1] || "";
    const args = [...argsLine.matchAll(/["']([^"']+)["']/g)].map((m) => m[1]);
    servers.push({
      name: match[1],
      source: "codex",
      command,
      args,
      configured: true,
    });
  }
  return servers;
}

function parseHermesMcpServers() {
  const text = readHermesTextSafe("config.yaml") || "";
  const match = text.match(/\nmcp_servers:\n([\s\S]*?)(?=\n[a-zA-Z_]+:|\s*$)/);
  const block = match?.[1] || "";
  const chunks = (`\n${block}`).split(/\n\s{2}([A-Za-z0-9_-]+):\n/).slice(1);
  const servers = [];
  for (let i = 0; i < chunks.length; i += 2) {
    const name = chunks[i];
    const body = chunks[i + 1] || "";
    const url = (body.match(/^\s{4}url:\s*(.+)$/m) || [])[1]?.trim() || "";
    const command = (body.match(/^\s{4}command:\s*(.+)$/m) || [])[1]?.trim() || "";
    const enabled = !/^\s{4}enabled:\s*false\s*$/m.test(body);
    servers.push({
      name,
      source: "hermes",
      transport: url || command,
      configured: true,
      enabled,
    });
  }
  return servers;
}

function getMcpInventory() {
  const codexServers = parseCodexMcpServers();
  const hermesServers = parseHermesMcpServers();
  const stitchDir = path.join(os.homedir(), ".stitch-mcp");
  const stitchConfigured = codexServers.some((server) => server.name === "stitch");
  return {
    runtimeVisibleInThisCodexSession: ["xcodebuildmcp"],
    configuredInCodex: codexServers,
    configuredInHermes: hermesServers,
    stitch: {
      configuredInCodex: stitchConfigured,
      localStateDir: stitchDir,
      localStateDirExists: fs.existsSync(stitchDir),
      note: stitchConfigured
        ? "Configured in ~/.codex/config.toml. Current Codex MCP runtime may need restart to expose it as callable."
        : "Not found in ~/.codex/config.toml.",
    },
  };
}

function processSummary() {
  try {
    const text = runPowerShell(`Get-CimInstance Win32_Process | Where-Object { $_.Name -match 'hermes-agent|cloudflared|node|wsl' } | Select-Object ProcessId,Name,CommandLine | ConvertTo-Json -Depth 3`);
    return JSON.parse(text || "[]");
  } catch (error) {
    return { error: "process_summary_failed", message: error.message };
  }
}

function fileStatSafe(file) {
  try {
    const stat = fs.statSync(file);
    return {
      file,
      exists: true,
      size: stat.size,
      modifiedAt: stat.mtime.toISOString(),
    };
  } catch {
    return { file, exists: false };
  }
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
    let entries = [];
    try {
      entries = fs.readdirSync(dir, { withFileTypes: true });
    } catch {
      return;
    }
    for (const entry of entries) {
      if (entry.name.startsWith(".")) continue;
      const full = path.join(dir, entry.name);
      const rel = path.relative(root, full);
      let stat;
      try {
        stat = fs.statSync(full);
      } catch {
        continue;
      }
      items.push({
        name: entry.name,
        path: rel,
        type: entry.isDirectory() ? "directory" : "file",
        size: stat.size,
        modifiedAt: stat.mtime.toISOString(),
      });
      if (entry.isDirectory()) walk(full, depth + 1);
      if (items.length >= 80) break;
    }
  }
  walk(root, 0);
  return { root, items };
}

function readWorkspaceFile(relativePath) {
  const target = safeWorkspacePath(relativePath);
  if (!target || !fs.existsSync(target)) return { error: "file_not_found" };
  const stat = fs.statSync(target);
  if (!stat.isFile()) return { error: "not_a_file" };
  if (stat.size > 512 * 1024) return { error: "file_too_large", size: stat.size };
  return {
    path: path.relative(workspaceRoot(), target),
    size: stat.size,
    modifiedAt: stat.mtime.toISOString(),
    content: fs.readFileSync(target, "utf8"),
  };
}

function listWslDir(command) {
  let text = "";
  try {
    text = runWsl(command);
  } catch {
    text = "";
  }
  if (!text) return [];
  return text.split(/\r?\n/).map((line) => line.trim()).filter(Boolean);
}

function userCatalog() {
  const models = readHermesJsonSafe("models.json") || [];
  const configText = readHermesTextSafe("config.yaml") || "";
  const soul = readHermesTextSafe("SOUL.md") || "";
  return {
    generatedAt: new Date().toISOString(),
    models,
    profiles: listWslDir("find ~/.hermes/profiles -mindepth 1 -maxdepth 1 -printf '%f\\n' | sort"),
    skills: listWslDir("find ~/.hermes/skills -mindepth 1 -maxdepth 1 -type d -printf '%f\\n' | sort"),
    schedules: listWslDir("find ~/.hermes/cron -mindepth 1 -maxdepth 2 -type f -printf '%P\\n' | sort"),
    tools: {
      toolsets: (configText.match(/toolsets:\n((?:- .+\n?)*)/) || [])[1]?.split(/\r?\n/).map((line) => line.replace(/^-\s*/, "").trim()).filter(Boolean) || [],
      mcp: getMcpInventory().configuredInHermes,
    },
    settings: {
      modelProvider: (configText.match(/provider:\s*(.+)/) || [])[1]?.trim() || "",
      defaultModel: (configText.match(/default:\s*(.+)/) || [])[1]?.trim() || "",
      workspace: workspaceRoot(),
      windowsFirst: soul.includes("Windows-first"),
      soulPreview: soul.slice(0, 900),
    },
  };
}

function configuredAgents() {
  const configText = readHermesTextSafe("config.yaml") || "";
  const listMatch = configText.match(/\nagents:\n[\s\S]*?\n  list:\n([\s\S]*?)(?=\nmcp_servers:|\n[a-zA-Z_]+:|\s*$)/);
  const block = listMatch?.[1] || "";
  const chunks = (`\n${block}`).split(/\n\s{2}- id:\s*/).slice(1);
  return {
    agents: chunks.map((chunk) => {
      const text = `id: ${chunk}`;
      const get = (key) => (text.match(new RegExp(`\\n?\\s*${key}:\\s*(.+)`)) || [])[1]?.trim() || "";
      const list = (key) => {
        const match = text.match(new RegExp(`\\n\\s*${key}:\\n((?:\\s{4}- .+\\n?)*)`));
        return (match?.[1] || "").split(/\r?\n/).map((line) => line.replace(/^\s*-\s*/, "").trim()).filter(Boolean);
      };
      return {
        id: get("id"),
        name: get("name"),
        role: get("role"),
        provider: get("provider"),
        model: get("model"),
        workspace: get("workspace"),
        skills: list("skills"),
        mcpServers: list("mcpServers"),
      };
    }).filter((agent) => agent.id),
  };
}

function publicState() {
  const statePath = path.join(os.homedir(), "AppData", "Local", "HermesStack", "mobile-public-web", "state.json");
  return readJsonSafe(statePath) || {};
}

function diagnosticsSnapshot() {
  const runtime = path.join(os.homedir(), "AppData", "Local", "HermesStack", "mobile-public-web");
  return {
    generatedAt: new Date().toISOString(),
    publicProxy: {
      status: "ok",
      listenPort,
      hermesOrigin,
      auth: "bearer-token",
      runtime,
    },
    windowsProcesses: processSummary(),
    stateFiles: [
      fileStatSafe(path.join(runtime, "state.json")),
      fileStatSafe(path.join(runtime, "proxy.log")),
      fileStatSafe(path.join(runtime, "cloudflared.err.log")),
    ],
    wsl: {
      gatewayState: readHermesJsonSafe("gateway_state.json"),
      sessions: readHermesJsonSafe("desktop/sessions.json"),
      channels: readHermesJsonSafe("channel_directory.json"),
    },
  };
}

async function fetchHermesJson(pathname) {
  const upstream = await fetch(new URL(pathname, hermesOrigin));
  const text = await upstream.text();
  try {
    return JSON.parse(text);
  } catch {
    return { status: upstream.status, text };
  }
}

async function fetchKanbanJson(pathname, options = {}) {
  const upstream = await fetch(new URL(pathname, kanbanOrigin), {
    method: options.method || "GET",
    headers: {
      "content-type": "application/json",
      ...(options.headers || {}),
    },
    body: options.body,
  });
  const text = await upstream.text();
  try {
    return { status: upstream.status, data: JSON.parse(text || "{}") };
  } catch {
    return { status: upstream.status, data: { ok: false, text } };
  }
}

async function kanbanSnapshot() {
  const [health, boards, blocked, overdue] = await Promise.allSettled([
    fetchKanbanJson("/health"),
    fetchKanbanJson("/boards"),
    fetchKanbanJson("/query?blocked=true"),
    fetchKanbanJson("/query?overdue=true"),
  ]);

  const unwrap = (result) => result.status === "fulfilled"
    ? result.value.data
    : { ok: false, error: result.reason?.message || String(result.reason) };

  return {
    generatedAt: new Date().toISOString(),
    origin: kanbanOrigin,
    bridge: unwrap(health),
    boards: unwrap(boards),
    blocked: unwrap(blocked),
    overdue: unwrap(overdue),
    installed: {
      repo: path.join(os.homedir(), "AppData", "Local", "HermesStack", "hermes-kanban"),
      obsidianPlugin: "hermes-kanban-bridge",
      hermesSkills: [
        "kanban-orchestrator.md",
        "project-breakdown-to-kanban.md",
        "kanban-rituals.md",
      ],
    },
  };
}

async function mobileSnapshot() {
  const [health, models] = await Promise.allSettled([
    fetchHermesJson("/health"),
    fetchHermesJson("/v1/models"),
  ]);

  const gatewayState = readHermesJsonSafe("gateway_state.json");
  const desktopSessions = readHermesJsonSafe("desktop/sessions.json");
  const channelDirectory = readHermesJsonSafe("channel_directory.json");

  return {
    generatedAt: new Date().toISOString(),
    publicProxy: {
      status: "ok",
      listenPort,
      hermesOrigin,
      auth: "bearer-token",
    },
    hermes: {
      health: health.status === "fulfilled" ? health.value : { error: health.reason?.message || String(health.reason) },
      models: models.status === "fulfilled" ? models.value : { error: models.reason?.message || String(models.reason) },
    },
    desktopLikeSections: [
      "Chat",
      "Sessions",
      "Profiles",
      "Office",
      "Kanban",
      "Models",
      "Skills",
      "Persona",
      "Memory",
      "Tools",
      "Schedules",
      "Gateway",
      "Control",
      "Settings",
    ],
    state: {
      gateway: gatewayState,
      desktopSessions,
      channelDirectory,
    },
    mcp: getMcpInventory(),
  };
}

function runPowerShell(script) {
  return execFileSync("powershell.exe", ["-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", script], {
    encoding: "utf8",
    timeout: 15000,
    windowsHide: true,
  }).trim();
}

function runPowerShellInput(script, input) {
  return execFileSync("powershell.exe", ["-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", script], {
    input,
    encoding: "utf8",
    timeout: 15000,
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

function controlActions() {
  return [
    {
      id: "refresh_status",
      title: "Refresh status",
      description: "Reload live Hermes, Gateway, Telegram and sessions state.",
      destructive: false,
    },
    {
      id: "restart_gateway",
      title: "Restart gateway",
      description: "Restart Hermes gateway in WSL. This also reconnects Telegram/API integrations.",
      destructive: false,
    },
    {
      id: "reconnect_telegram",
      title: "Reconnect Telegram",
      description: "Use the gateway restart path to refresh Telegram Bot API connection.",
      destructive: false,
    },
    {
      id: "open_desktop",
      title: "Open Desktop",
      description: "Start Hermes Desktop on Windows if it is not already visible.",
      destructive: false,
    },
    {
      id: "restart_desktop",
      title: "Restart Desktop",
      description: "Force-restart Hermes Desktop Windows process.",
      destructive: true,
    },
  ];
}

async function runControlAction(action) {
  const desktopExe = desktopExePath;
  const desktopDir = path.dirname(desktopExe);
  const gatewayRestart = "mkdir -p \"$HOME/.hermes/logs\"; nohup \"$HOME/.hermes/hermes-agent/hermes\" gateway run --replace --accept-hooks > \"$HOME/.hermes/logs/mobile-gateway-restart.log\" 2>&1 &";

  if (action === "refresh_status") {
    return { action, result: await mobileSnapshot() };
  }

  if (action === "restart_gateway" || action === "reconnect_telegram") {
    runWsl(gatewayRestart);
    return { action, status: "requested", note: "Hermes gateway restart requested in WSL." };
  }

  if (action === "open_desktop") {
    runPowerShell(`Start-Process -FilePath '${desktopExe}' -WorkingDirectory '${desktopDir}'`);
    return { action, status: "started", note: "Hermes Desktop start requested." };
  }

  if (action === "restart_desktop") {
    runPowerShell(`Get-Process hermes-agent -ErrorAction SilentlyContinue | Stop-Process -Force; Start-Sleep -Milliseconds 700; Start-Process -FilePath '${desktopExe}' -WorkingDirectory '${desktopDir}'`);
    return { action, status: "restarted", note: "Hermes Desktop restart requested." };
  }

  const allowed = controlActions().map((item) => item.id);
  return { action, error: "unsupported_action", allowed };
}

const server = http.createServer(async (req, res) => {
  if (req.method === "OPTIONS") {
    sendJson(res, 204, {});
    return;
  }

  if (req.url === "/proxy-health") {
    sendJson(res, 200, { status: "ok", proxy: "hermes-public-proxy" });
    return;
  }

  const publicUrl = new URL(req.url || "/", "http://127.0.0.1");
  if (req.method === "GET" && ["/", "/index.html", "/infra"].includes(publicUrl.pathname)) {
    sendHtml(res, 200, landingPage());
    return;
  }
  if (req.method === "GET" && publicUrl.pathname === "/favicon.svg") {
    sendText(res, 200, faviconSvg(), "image/svg+xml; charset=utf-8");
    return;
  }
  if (req.method === "GET" && publicUrl.pathname === "/robots.txt") {
    sendText(res, 200, "User-agent: *\nAllow: /\n");
    return;
  }

  if (!isAuthorized(req)) {
    sendJson(res, 401, { error: "missing_or_invalid_bearer_token" });
    return;
  }

  try {
    const requestUrl = new URL(req.url || "/", "http://127.0.0.1");
    if (requestUrl.pathname === "/mobile/status" || requestUrl.pathname === "/mobile/desktop") {
      sendJson(res, 200, await mobileSnapshot());
      return;
    }
    if (requestUrl.pathname === "/mobile/mcp") {
      sendJson(res, 200, getMcpInventory());
      return;
    }
    if (requestUrl.pathname === "/mobile/kanban") {
      sendJson(res, 200, await kanbanSnapshot());
      return;
    }
    if (requestUrl.pathname.startsWith("/mobile/kanban/api/")) {
      const kanbanPath = requestUrl.pathname.slice("/mobile/kanban/api".length) + requestUrl.search;
      const requestText = await readRequestText(req);
      const upstream = await fetchKanbanJson(kanbanPath, {
        method: req.method,
        body: requestText ? Buffer.from(requestText, "utf8") : undefined,
      });
      sendJson(res, upstream.status, upstream.data);
      return;
    }
    if (requestUrl.pathname === "/mobile/channels") {
      sendJson(res, 200, readHermesJsonSafe("channel_directory.json") || { platforms: {} });
      return;
    }
    if (requestUrl.pathname === "/mobile/catalog") {
      sendJson(res, 200, userCatalog());
      return;
    }
    if (requestUrl.pathname === "/mobile/agents") {
      sendJson(res, 200, configuredAgents());
      return;
    }
    if (requestUrl.pathname === "/mobile/public-state") {
      sendJson(res, 200, publicState());
      return;
    }
    if (requestUrl.pathname === "/mobile/diagnostics") {
      sendJson(res, 200, diagnosticsSnapshot());
      return;
    }
    if (requestUrl.pathname === "/mobile/files") {
      sendJson(res, 200, listWorkspaceFiles());
      return;
    }
    if (requestUrl.pathname === "/mobile/files/read") {
      sendJson(res, 200, readWorkspaceFile(requestUrl.searchParams.get("path") || ""));
      return;
    }
    if (requestUrl.pathname === "/mobile/clipboard") {
      if (req.method === "GET") {
        sendJson(res, 200, { text: runPowerShell("Get-Clipboard -Raw") });
        return;
      }
      if (req.method === "POST") {
        const body = await readRequestJson(req);
        runPowerShellInput("[Console]::InputEncoding=[System.Text.Encoding]::UTF8; Set-Clipboard -Value ([Console]::In.ReadToEnd())", String(body.text || ""));
        sendJson(res, 200, { status: "ok" });
        return;
      }
      sendJson(res, 405, { error: "method_not_allowed", expected: "GET or POST" });
      return;
    }
    if (requestUrl.pathname === "/mobile/control/actions") {
      sendJson(res, 200, { actions: controlActions() });
      return;
    }
    if (requestUrl.pathname === "/mobile/control") {
      if (req.method !== "POST") {
        sendJson(res, 405, { error: "method_not_allowed", expected: "POST" });
        return;
      }
      const body = await readRequestJson(req);
      const action = String(body.action || "");
      sendJson(res, 200, await runControlAction(action));
      return;
    }
    if (requestUrl.pathname === "/mobile/gateway") {
      sendJson(res, 200, readHermesJsonSafe("gateway_state.json") || { error: "gateway_state_not_found" });
      return;
    }
    if (requestUrl.pathname.startsWith("/mobile/sessions/")) {
      const sessionId = decodeURIComponent(requestUrl.pathname.slice("/mobile/sessions/".length));
      const session = mobileSessionDetail(sessionId);
      if (!session) {
        sendJson(res, 404, { error: "session_not_found", id: sessionId });
        return;
      }
      sendJson(res, 200, session);
      return;
    }
    if (requestUrl.pathname === "/mobile/sessions") {
      sendJson(res, 200, mobileSessions({
        includeMessages: requestUrl.searchParams.get("messages") === "1",
        limit: requestUrl.searchParams.get("limit") || 30,
      }));
      return;
    }

    const target = new URL(req.url || "/", hermesOrigin);
    const requestText = await readRequestText(req);
    const body = requestText ? Buffer.from(requestText, "utf8") : undefined;

    const headers = { ...req.headers };
    delete headers.host;
    delete headers.connection;
    delete headers["content-length"];

    const upstream = await fetch(target, {
      method: req.method,
      headers,
      body,
    });

    const text = await upstream.text();
    res.writeHead(upstream.status, {
      "content-type": upstream.headers.get("content-type") || "application/json; charset=utf-8",
      "access-control-allow-origin": "*",
      "access-control-allow-headers": "authorization, content-type",
      "access-control-allow-methods": "GET, POST, OPTIONS",
    });
    res.end(text);
  } catch (error) {
    sendJson(res, 502, { error: "proxy_failed", message: error.message });
  }
});

server.listen(listenPort, listenHost, () => {
  console.log(`HERMES_PUBLIC_PROXY_URL=http://${listenHost}:${listenPort}`);
  console.log(`HERMES_PUBLIC_TOKEN=${token}`);
});
