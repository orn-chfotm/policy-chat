#!/usr/bin/env node
// PreToolUse hook (Agent): 사용자가 채택하지 않은 디자인 시안이 있으면 PL·PA 호출을 막는다.
// prompt에 `design: <topic>[, <topic>]` 또는 `design: none` 줄이 있으면 표기한 시안만 검사하고, 없으면 전체를 검사한다.
const fs = require("fs");
const path = require("path");

const GATED = ["pl", "pa"];

const SELECTED = "selected";
const DISCARDED = "discarded";

// SELECTED, DISCARDED 또는 문제 설명
function topicState(dir) {
  const selectionFile = path.join(dir, "selection.json");
  if (!fs.existsSync(selectionFile)) return "채택 대기";
  try {
    const selection = JSON.parse(fs.readFileSync(selectionFile, "utf8"));
    // selected: null 은 사용자가 폐기한 라운드
    if (selection.selected === null) return DISCARDED;
    const manifest = JSON.parse(fs.readFileSync(path.join(dir, "variants.json"), "utf8"));
    if (!manifest.variants.some((v) => v.id === selection.selected)) {
      return "selection.json의 selected가 시안에 없는 값이다";
    }
    return SELECTED;
  } catch (e) {
    return `채택 정보를 읽을 수 없다 (${e.message})`;
  }
}

function findProblems(designRoot) {
  if (!fs.existsSync(designRoot)) return [];
  const problems = [];
  for (const entry of fs.readdirSync(designRoot, { withFileTypes: true })) {
    if (!entry.isDirectory()) continue;
    const dir = path.join(designRoot, entry.name);
    if (!fs.existsSync(path.join(dir, "variants.json"))) continue;
    const state = topicState(dir);
    if (state !== SELECTED && state !== DISCARDED) problems.push(`${entry.name}: ${state}`);
  }
  return problems;
}

// 표기가 없으면 null
function declaredDesigns(prompt) {
  const lines = [...String(prompt || "").matchAll(/^[ \t]*design:(.*)$/gim)];
  if (!lines.length) return null;
  return lines.flatMap((m) => m[1].split(",").map((t) => t.trim()));
}

function findDeclaredProblems(designRoot, declared) {
  if (declared.every((t) => t === "none")) return [];
  return declared.flatMap((topic) => {
    if (topic === "none") return ["none과 topic을 함께 쓸 수 없다"];
    if (!/^[a-z0-9]+(-[a-z0-9]+)*$/.test(topic)) return [`'${topic}': design 줄에는 topic(kebab-case) 또는 none만 쓴다`];
    const dir = path.join(designRoot, topic);
    if (!fs.existsSync(path.join(dir, "variants.json"))) return [`${topic}: 시안이 없다`];
    const state = topicState(dir);
    if (state === SELECTED) return [];
    return [`${topic}: ${state === DISCARDED ? "폐기된 라운드다. 채택한 라운드를 적는다" : state}`];
  });
}

function deny(msg) {
  process.stderr.write(msg);
  process.exit(2);
}

let raw = "";
process.stdin.on("data", (c) => (raw += c));
process.stdin.on("end", () => {
  let input;
  try {
    input = JSON.parse(raw);
  } catch {
    process.exit(0);
  }
  if (!GATED.includes(input.tool_input?.subagent_type)) process.exit(0);
  const dir = process.env.CLAUDE_PROJECT_DIR || input.cwd || process.cwd();
  const root = dir.replace(/[\\/]\.claude[\\/]worktrees[\\/].*$/i, "");
  let problems;
  try {
    const designRoot = path.join(root, "docs/artifacts/design");
    const declared = declaredDesigns(input.tool_input.prompt);
    problems = declared ? findDeclaredProblems(designRoot, declared) : findProblems(designRoot);
  } catch (e) {
    deny(`디자인 채택 상태를 확인할 수 없어 차단했다: ${e.message}`);
  }
  if (problems.length) {
    deny(
      `디자인 시안이 채택되지 않아 ${input.tool_input.subagent_type} 호출을 차단했다.\n- ${problems.join("\n- ")}\n` +
        "시안(docs/artifacts/design/<topic>/compare.html)을 사용자에게 보여주고 채택을 받는다. " +
        "selection.json은 사용자의 답을 받은 메인 세션만 기록한다. 서브에이전트는 작업을 멈추고 상위에 보고한다.",
    );
  }
  process.exit(0);
});
