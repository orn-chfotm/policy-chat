// 단계별 hook(steps/*.js)이 공유하는 실행기: 입력 읽기, step-result 파싱, 공통 검증, 로그 기록.
// 단계별 필수 항목·검증·피드백 형식은 각 steps/<role>.js가 소유한다.
const fs = require("fs");
const path = require("path");
const { execFileSync } = require("child_process");

const STATUS_LABEL = { success: "✅ 성공", failure: "❌ 실패", blocked: "⏸ 보류" };
const UNKNOWN_LABEL = "❓ 판정 불가";
const RETRY_LABEL = "⚠ 보완 요구";
const HOOK_ERROR_LABEL = "❓ hook 오류";
const RESULTS = ["pass", "fail", "na"];
const TASK = /^[a-z0-9]+(-[a-z0-9]+)*$/;

const hasText = (v) => typeof v === "string" && v.trim() !== "";
const cell = (v) => String(v ?? "").replace(/\r?\n/g, " ").replace(/\|/g, "\\|");

// worktree 안에서 실행돼도 로그·산출물은 메인 저장소 기준으로 다룬다
function projectRoot(input) {
  const dir = process.env.CLAUDE_PROJECT_DIR || input.cwd || process.cwd();
  return path.resolve(dir.replace(/[\\/]\.claude[\\/]worktrees[\\/].*$/i, ""));
}

function git(ctx, args) {
  try {
    return execFileSync("git", args, { cwd: ctx.root, encoding: "utf8", stdio: ["ignore", "pipe", "ignore"] }).trim();
  } catch {
    return null;
  }
}

// 저장소 안의 파일인지 확인한다. 에이전트의 worktree(cwd)와 메인 저장소를 모두 본다
function fileExists(ctx, rel) {
  if (!hasText(rel)) return false;
  return [ctx.input.cwd, ctx.root].filter(Boolean).some((base) => {
    const p = path.resolve(base, rel);
    return fs.existsSync(p) && fs.statSync(p).isFile();
  });
}

function checkResult(block, id) {
  return (Array.isArray(block.checks) ? block.checks : []).find((c) => c && c.id === id)?.result;
}

function parseBlock(text) {
  const found = [...String(text || "").matchAll(/```step-result[^\n]*\n([\s\S]*?)```/g)].pop();
  if (!found) return { error: "step-result 블록이 없다" };
  try {
    const block = JSON.parse(found[1]);
    if (!block || typeof block !== "object" || Array.isArray(block)) return { error: "step-result는 JSON 객체여야 한다" };
    return { block };
  } catch (e) {
    return { error: `step-result JSON 파싱 실패: ${e.message}` };
  }
}

const REPORT_WAIT_MS = 3000;
const REPORT_POLL_MS = 100;
const sleep = (ms) => Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, ms);
const hasStepBlock = (t) => String(t || "").includes("```step-result");

// 이번 실행(마지막 지시 또는 재개 메시지 이후)의 보고를 transcript에서 찾는다.
// handback: 이번 실행의 SubagentHandback 메시지, text: 이번 실행에서 블록이 있는 마지막 text
function scanTranscript(file) {
  let lines;
  try {
    lines = fs.readFileSync(file, "utf8").split("\n");
  } catch {
    return null;
  }
  let text = "";
  for (let i = lines.length - 1; i >= 0; i--) {
    let entry;
    try {
      entry = JSON.parse(lines[i]);
    } catch {
      continue;
    }
    // 지시·재개 메시지(문자열 content의 user 항목)가 이번 실행의 시작이다
    if (entry.type === "user" && typeof entry.message?.content === "string") break;
    if (entry.type !== "assistant") continue;
    for (const part of Array.isArray(entry.message?.content) ? entry.message.content : []) {
      if (part.type === "tool_use" && part.name === "SubagentHandback") return { handback: String(part.input?.message || ""), text };
      if (!text && part.type === "text" && hasStepBlock(part.text)) text = part.text;
    }
  }
  return { handback: null, text };
}

// 최종 보고는 SubagentHandback으로 전달되며 last_assistant_message에는 없거나 이전 text일 수 있다.
// SubagentStop이 transcript에 Handback이 기록되기 전에 실행될 수 있어 잠시 기다린다
function readReport(input) {
  const file = input.agent_transcript_path;
  if (!file) return input.last_assistant_message;
  const deadline = Date.now() + REPORT_WAIT_MS;
  let scan = scanTranscript(file);
  while (scan && scan.handback === null && Date.now() < deadline) {
    sleep(REPORT_POLL_MS);
    scan = scanTranscript(file);
  }
  if (!scan) return input.last_assistant_message; // transcript를 읽을 수 없을 때만 쓴다(이전 실행의 text일 수 있다)
  return scan.handback !== null ? scan.handback : scan.text;
}

// 변경 파일에 BE·관리자 FE 코드가 없을 때만 test를 na로 둘 수 있다. 변경 목록을 모르면 허용하지 않는다
function validateTest(block, files) {
  if (block.status !== "success") return [];
  const result = checkResult(block, "test");
  if (result === "pass") return [];
  if (result === "na" && files && !files.some((f) => f.startsWith("policy-chat-backend/") || f.startsWith("policy-chat-admin-frontend/"))) return [];
  return ["success라면 test 항목이 pass여야 한다 (na는 git 변경 파일에 policy-chat-backend/와 policy-chat-admin-frontend/가 모두 없을 때만 허용)"];
}

// 목록을 구할 수 없거나 비어 있으면 null
function changedFiles(ctx, base, branch) {
  const out = git(ctx, ["-c", "core.quotepath=off", "diff", "--name-only", "--no-renames", `${base}...${branch}`]);
  return out ? out.split("\n") : null;
}

function validateCommon(block, { checks: requiredChecks, successRequires = [] }) {
  const errors = [];
  if (!STATUS_LABEL[block.status]) errors.push("status는 success, failure, blocked 중 하나여야 한다");
  if (!TASK.test(block.task || "")) errors.push("task(develop-<topic>의 topic, kebab-case)가 필요하다");
  if (!hasText(block.summary)) errors.push("summary가 비어 있다");
  if (!hasText(block.reason)) errors.push("reason(판정 근거)이 비어 있다");
  const checks = Array.isArray(block.checks) ? block.checks : [];
  for (const id of requiredChecks) {
    if (!checks.some((c) => c && c.id === id)) errors.push(`필수 확인 항목 '${id}'가 checks에 없다`);
  }
  for (const c of checks) {
    if (!c || !RESULTS.includes(c.result)) errors.push(`checks '${c?.id}'의 result는 pass, fail, na 중 하나여야 한다`);
    else if (!hasText(c.evidence)) errors.push(`checks '${c.id}'의 evidence가 비어 있다`);
  }
  if (!Array.isArray(block.fixes)) errors.push("fixes는 배열이어야 한다");
  if (block.status === "success" && checks.some((c) => c?.result === "fail")) {
    errors.push("fail 항목이 있는데 status가 success다");
  }
  if ((block.status === "failure" || block.status === "blocked") && !(block.fixes || []).length) {
    errors.push("failure/blocked는 fixes(필요한 수정점·조치)가 필요하다");
  }
  if (block.status === "success") {
    for (const id of successRequires) {
      if (checkResult(block, id) !== "pass") {
        errors.push(`success라면 '${id}' 항목이 pass여야 한다. 아직 수행하지 않았으면 status를 blocked로 한다`);
      }
    }
  }
  return errors;
}

const pad = (n) => String(n).padStart(2, "0");

function appendLog(ctx, step, body) {
  const now = new Date();
  const date = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
  const rel = `docs/reports/steps/${step}/${date}.md`;
  const file = path.join(ctx.root, rel);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  const time = `${pad(now.getHours())}:${pad(now.getMinutes())}:${pad(now.getSeconds())}`;
  fs.appendFileSync(file, body.replace("{time}", time) + "\n\n");
  return rel;
}

function renderEntry(ctx, label, block, errors, sections) {
  const out = [`## ${label} · {time} · \`${ctx.input.agent_id || "-"}\``];
  if (block) {
    out.push(`**작업:** ${block.task || "-"}`);
    out.push(`**요약:** ${block.summary || "-"}`, `**사유:** ${block.reason || "-"}`);
    if (Array.isArray(block.checks) && block.checks.length) {
      out.push(
        ["| 확인 항목 | 결과 | 근거 |", "|---|---|---|"]
          .concat(block.checks.map((c) => `| ${cell(c?.id)} | ${cell(c?.result)} | ${cell(c?.evidence)} |`))
          .join("\n"),
      );
    }
  }
  out.push(...sections);
  if (block && Array.isArray(block.fixes) && block.fixes.length) {
    out.push("**수정점:**\n" + block.fixes.map((f) => `- ${f}`).join("\n"));
  }
  if (errors.length) out.push("**hook 검증 오류:**\n" + errors.map((e) => `- ${e}`).join("\n"));
  return out.join("\n\n");
}

// config: { step, checks, successRequires?, validate?(block, ctx) -> string[], feedback?(block, ctx) -> { errors?, sections?, label?, notice? } }
function handle(config, input) {
  const ctx = { input, root: projectRoot(input) };
  if (input.hook_event_name === "SubagentStart") {
    appendLog(ctx, config.step, `## ▶ 시작 · {time} · \`${input.agent_id || "-"}\``);
    return null;
  }
  if (input.hook_event_name !== "SubagentStop") return null;

  const parsed = parseBlock(readReport(input));

  const block = parsed.block;
  let errors = block ? validateCommon(block, config) : [parsed.error];
  if (block && config.validate) errors = errors.concat(config.validate(block, ctx));

  let extra = {};
  if (block && !errors.length && config.feedback) {
    extra = config.feedback(block, ctx);
    errors = extra.errors || [];
  }

  if (errors.length && !input.stop_hook_active) {
    // SubagentHandback으로 끝난 실행은 보완 요구를 받아도 이어지지 않아 기록을 먼저 남긴다
    appendLog(ctx, config.step, renderEntry(ctx, RETRY_LABEL, block, errors, []));
    return {
      decision: "block",
      reason:
        `[${config.step} step hook] 결과 보고를 보완하라. 필요한 작업을 마친 뒤 최종 응답 전체를 다시 작성하고 끝에 step-result 블록을 붙인다.\n` +
        errors.map((e) => `- ${e}`).join("\n") +
        `\n필수 checks id: ${config.checks.join(", ")}\n형식: docs/ai-process/03-step-feedback.md`,
    };
  }

  let label = UNKNOWN_LABEL;
  if (block) label = errors.length ? STATUS_LABEL.failure : extra.label || STATUS_LABEL[block.status];
  const log = appendLog(ctx, config.step, renderEntry(ctx, label, block, errors, extra.sections || []));
  const detail = errors[0] || block?.summary || "";
  const notice = !errors.length && extra.notice ? `\n${extra.notice}` : "";
  return { systemMessage: `[${config.step}] ${label} - ${detail}\n기록: ${log}${notice}` };
}

function runStep(config) {
  let raw = "";
  process.stdin.on("data", (c) => (raw += c));
  process.stdin.on("end", () => {
    let input = {};
    try {
      input = JSON.parse(raw);
      const out = handle(config, input);
      if (out) process.stdout.write(JSON.stringify(out));
    } catch (e) {
      // hook 자체 오류로 작업을 막지 않는다. 기록이 사라지지 않게 오류 항목을 남긴다
      process.stderr.write(`[${config.step} step hook] ${e.stack || e.message}`);
      try {
        const ctx = { input, root: projectRoot(input) };
        appendLog(ctx, config.step, renderEntry(ctx, HOOK_ERROR_LABEL, null, [`${input.hook_event_name || "-"}: ${e.message}`], []));
      } catch {}
    }
  });
}

module.exports = { runStep, hasText, cell, git, fileExists, checkResult, validateTest, changedFiles };
