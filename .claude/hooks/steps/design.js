#!/usr/bin/env node
// Design 단계 콜백: 3안 이상의 시안을 확인하고 PNG와 비교 페이지를 만들어 사용자 채택을 요청한다.
const fs = require("fs");
const os = require("os");
const path = require("path");
const { pathToFileURL } = require("url");
const { execFileSync } = require("child_process");
const { runStep, hasText } = require("../lib/step-common");

const MIN_VARIANTS = 3;
const BROWSERS = [
  "C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe",
  "C:/Program Files/Microsoft/Edge/Application/msedge.exe",
  "C:/Program Files/Google/Chrome/Application/chrome.exe",
  "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge",
  "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
];
// 시안은 외부 요청 없이 단독으로 렌더링돼야 한다
const EXTERNAL_REF = /(?:\bsrc\s*=\s*["']?|url\(\s*["']?|@import\s+["']|<link\b[^>]*\bhref\s*=\s*["']?)(?:https?:)?\/\//i;

const topicDir = (ctx, topic) => path.join(ctx.root, "docs/artifacts/design", topic);
const isList = (v) => Array.isArray(v) && v.length > 0 && v.every(hasText);

function readManifest(dir) {
  return JSON.parse(fs.readFileSync(path.join(dir, "variants.json"), "utf8"));
}

function validateVariants(dir, manifest) {
  const errors = [];
  const variants = Array.isArray(manifest.variants) ? manifest.variants : [];
  if (variants.length < MIN_VARIANTS) errors.push(`시안은 최소 ${MIN_VARIANTS}안이 필요하다 (현재 ${variants.length}안)`);
  const ids = new Set();
  const contents = new Map();
  for (const v of variants) {
    if (!v || !/^[A-Za-z0-9_-]+$/.test(v.id || "")) {
      errors.push("각 안의 id는 영문·숫자·-·_ 여야 한다");
      continue;
    }
    if (ids.has(v.id.toLowerCase())) errors.push(`안 id가 중복된다: ${v.id}`);
    ids.add(v.id.toLowerCase());
    if (!hasText(v.name) || !hasText(v.concept)) errors.push(`${v.id}안의 name, concept가 필요하다`);
    if (!isList(v.pros) || !isList(v.cons)) errors.push(`${v.id}안의 pros, cons 목록이 필요하다`);
    const file = path.join(dir, `${v.id}.html`);
    if (!fs.existsSync(file)) {
      errors.push(`${v.id}.html 파일이 없다`);
      continue;
    }
    const html = fs.readFileSync(file, "utf8");
    if (EXTERNAL_REF.test(html)) errors.push(`${v.id}.html이 외부 리소스를 참조한다. 인라인 CSS·SVG만 사용한다`);
    const normalized = html.replace(/\s+/g, "");
    if (contents.has(normalized)) errors.push(`${v.id}.html과 ${contents.get(normalized)}.html의 내용이 같다`);
    contents.set(normalized, v.id);
  }
  const rec = manifest.recommendation;
  if (!rec || !variants.some((v) => v?.id === rec.id) || !hasText(rec.reason)) {
    errors.push("recommendation에는 존재하는 안의 id와 reason이 필요하다");
  }
  const { width, height } = manifest.viewport || {};
  if (!Number.isInteger(width) || !Number.isInteger(height) || width <= 0 || height <= 0) {
    errors.push("viewport.width, viewport.height(양의 정수)가 필요하다");
  }
  return errors;
}

function capture(browser, dir, id, viewport) {
  const png = path.join(dir, `${id}.png`);
  const profile = fs.mkdtempSync(path.join(os.tmpdir(), "design-capture-"));
  fs.rmSync(png, { force: true });
  try {
    execFileSync(
      browser,
      [
        "--headless=new",
        "--disable-gpu",
        "--hide-scrollbars",
        "--no-first-run",
        `--user-data-dir=${profile}`,
        `--window-size=${viewport.width},${viewport.height}`,
        `--screenshot=${png}`,
        pathToFileURL(path.join(dir, `${id}.html`)).href,
      ],
      { stdio: "ignore", timeout: 30000 },
    );
  } finally {
    try {
      fs.rmSync(profile, { recursive: true, force: true, maxRetries: 3, retryDelay: 200 });
    } catch {
      // 브라우저가 프로필 파일을 늦게 놓아주면 임시 폴더만 남는다
    }
  }
  if (!fs.existsSync(png) || !fs.statSync(png).size) throw new Error("PNG 파일이 생성되지 않았다");
}

const escapeHtml = (v) =>
  String(v).replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);

function renderCompare(manifest) {
  const list = (items) => `<ul>${items.map((i) => `<li>${escapeHtml(i)}</li>`).join("")}</ul>`;
  const cards = manifest.variants
    .map((v) => {
      const badge = v.id === manifest.recommendation.id ? " <mark>추천</mark>" : "";
      return `<section><h2>${escapeHtml(v.id)}. ${escapeHtml(v.name)}${badge}</h2><p>${escapeHtml(v.concept)}</p>
<a href="${v.id}.html"><img src="${v.id}.png" alt="${escapeHtml(v.id)}안 시안"></a>
<h3>장점</h3>${list(v.pros)}<h3>단점</h3>${list(v.cons)}</section>`;
    })
    .join("\n");
  return `<!doctype html>
<html lang="ko"><head><meta charset="utf-8"><title>${escapeHtml(manifest.topic || "design")} 시안 비교</title>
<style>body{font-family:sans-serif;margin:24px;background:#f5f5f5;color:#222}main{display:grid;grid-template-columns:repeat(auto-fit,minmax(380px,1fr));gap:20px}section{background:#fff;border-radius:8px;padding:16px}img{width:100%;border:1px solid #ddd}</style></head>
<body><h1>${escapeHtml(manifest.topic || "design")} 시안 비교</h1>
<p><b>추천 ${escapeHtml(manifest.recommendation.id)}안:</b> ${escapeHtml(manifest.recommendation.reason)}</p>
<main>
${cards}
</main></body></html>
`;
}

runStep({
  step: "design",
  checks: ["artifacts", "requirement-fit", "feasibility"],
  successRequires: ["artifacts", "requirement-fit"],
  validate(block, ctx) {
    if (block.status !== "success") return [];
    if (!/^[a-z0-9]+(-[a-z0-9]+)*$/.test(block.topic || "")) return ["topic(kebab-case)이 필요하다"];
    const dir = topicDir(ctx, block.topic);
    if (fs.existsSync(path.join(dir, "selection.json"))) {
      return [`'${block.topic}'은 이미 채택/폐기가 끝난 라운드다. 새 폴더(예: ${block.topic}-r2)에 만든다`];
    }
    let manifest;
    try {
      manifest = readManifest(dir);
    } catch (e) {
      return [`docs/artifacts/design/${block.topic}/variants.json을 읽을 수 없다: ${e.message}`];
    }
    return validateVariants(dir, manifest);
  },
  feedback(block, ctx) {
    if (block.status !== "success") return {};
    const dir = topicDir(ctx, block.topic);
    const manifest = { ...readManifest(dir), topic: block.topic };
    const browser = BROWSERS.find((b) => fs.existsSync(b));
    if (!browser) return { errors: ["PNG 캡처 실패: Edge/Chrome을 찾을 수 없다"] };
    const errors = [];
    for (const v of manifest.variants) {
      try {
        capture(browser, dir, v.id, manifest.viewport);
      } catch (e) {
        errors.push(`${v.id}안 PNG 캡처 실패: ${e.message}`);
      }
    }
    if (errors.length) return { errors };
    const compare = path.join(dir, "compare.html");
    fs.writeFileSync(compare, renderCompare(manifest));

    const sections = manifest.variants.map((v) =>
      [
        `### ${v.id}안: ${v.name}`,
        v.concept,
        `- 장점: ${v.pros.join(" / ")}`,
        `- 단점: ${v.cons.join(" / ")}`,
        `- 이미지: ${path.join(dir, `${v.id}.png`)}`,
        `- HTML: ${path.join(dir, `${v.id}.html`)}`,
      ].join("\n"),
    );
    sections.push(
      `**추천:** ${manifest.recommendation.id}안. ${manifest.recommendation.reason}`,
      `**비교 페이지:** ${compare}`,
      "**사용자 행동:** 채택할 안을 알려주거나 수정을 요청한다. 채택 전에는 PL·PA 호출이 차단된다.",
    );
    return { sections, label: "🕓 채택 대기", notice: `시안 비교: ${compare}\n채택할 안을 알려주세요.` };
  },
});
