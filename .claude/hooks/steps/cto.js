#!/usr/bin/env node
// CTO 단계 콜백: 판단(근거·대안), 변경 제안, 승인에 따른 문서 수정을 확인하고 제안의 처리 결과를 기록한다.
const fs = require("fs");
const path = require("path");
const { runStep, hasText, fileExists, checkResult } = require("../lib/step-common");
const {
  PROPOSAL_ROOT, isProtected, normalize, isId, proposalDir, validateProposal, proposalState, readProposal, listIds,
} = require("../lib/proposals");

const listOf = (v) => (Array.isArray(v) ? v : []);
const fileKey = (f) => normalize(f).toLowerCase();

function validateNewProposal(root, id) {
  if (!isId(id)) return [`제안 id는 kebab-case여야 한다: ${id}`];
  const state = proposalState(root, id);
  if (state === "missing") return [`${PROPOSAL_ROOT}/${id}/proposal.json이 없다`];
  if (state !== "pending") return [`'${id}'는 결정 대기 상태가 아니다 (${state}). proposals에는 새 제안만 적는다`];
  try {
    return validateProposal(readProposal(root, id)).map((e) => `제안 '${id}': ${e}`);
  } catch (e) {
    return [`제안 '${id}'의 proposal.json을 읽을 수 없다: ${e.message}`];
  }
}

// 종료한 보고의 식별값. 같은 보고가 다시 검사될 수 있어 result.json에 남긴다
function reportKey(block, ctx) {
  const sorted = (v) => listOf(v).map(String).sort();
  return ctx.input.agent_id ? JSON.stringify([ctx.input.agent_id, block.task, sorted(block.applied), sorted(block.files)]) : null;
}

function closedBySameReport(block, ctx, id) {
  const key = reportKey(block, ctx);
  if (!key) return false;
  try {
    const result = JSON.parse(fs.readFileSync(path.join(proposalDir(ctx.root, id), "result.json"), "utf8"));
    return result.status === "applied" && result.report === key;
  } catch {
    return false;
  }
}

// 승인된 제안을 적용 완료(applied) 또는 적용 후 확인 대기(verifying)로 보고한 경우: 대상 파일을 모두 files에 적어야 한다.
// verifying은 승인을 닫지 않는다(result.json을 쓰지 않는다). 확인을 마친 뒤 applied로 다시 보고한다.
function validateApplied(block, ctx) {
  const { root } = ctx;
  const errors = [];
  const applied = listOf(block.applied);
  const verifying = listOf(block.verifying);
  if (applied.length && block.status !== "success") return ["applied는 status가 success일 때만 쓴다"];
  const reported = new Set(checkResult(block, "docs") === "pass" ? listOf(block.files).map(fileKey) : []);
  const approvedFiles = new Set();
  const addTargets = (id, field) => {
    for (const f of listOf(readProposal(root, id).files)) {
      approvedFiles.add(fileKey(f));
      if (!reported.has(fileKey(f))) errors.push(`'${id}'를 ${field}로 보고하려면 docs가 pass이고 files에 ${f}가 있어야 한다`);
    }
  };
  for (const id of applied) {
    const state = isId(id) ? proposalState(root, id) : "missing";
    if (state !== "approved" && !(state === "closed" && closedBySameReport(block, ctx, id))) {
      errors.push(`applied의 '${id}'는 승인 상태의 제안이 아니다 (${state})`);
      continue;
    }
    addTargets(id, "applied");
  }
  for (const id of verifying) {
    if (applied.includes(id)) {
      errors.push(`'${id}'를 applied와 verifying에 함께 적을 수 없다`);
      continue;
    }
    const state = isId(id) ? proposalState(root, id) : "missing";
    if (state !== "approved") {
      errors.push(`verifying의 '${id}'는 승인 상태의 제안이 아니다 (${state})`);
      continue;
    }
    addTargets(id, "verifying");
  }
  if (block.status === "success") {
    for (const f of reported) {
      if (isProtected(root, f) && !approvedFiles.has(f)) errors.push(`보호 경로 '${f}'를 수정했으면 그 승인 제안을 applied 또는 verifying에 적는다`);
    }
  }
  return errors;
}

function writeResult(root, id, status, report) {
  if (proposalState(root, id) === "closed") return; // 처음 처리한 기록을 유지한다
  const result = { status, at: new Date().toISOString(), ...(report && { report }) };
  fs.writeFileSync(path.join(proposalDir(root, id), "result.json"), JSON.stringify(result, null, 2) + "\n");
}

// 제안 본문의 제목(##)이 기록의 판정 항목처럼 보이지 않도록 본문은 옮기지 않고, 옮기는 값은 한 줄로 만든다
const oneLine = (v) => String(v).replace(/\s*\r?\n\s*/g, " ");

function renderProposal(root, id) {
  const p = readProposal(root, id);
  return [
    `### 승인 요청: ${id} (${p.type}${p.blocking ? ", 현재 작업이 의존" : ""})`,
    oneLine(p.title),
    `- 대상 파일: ${p.files.join(", ")}`,
    `- 추천: ${oneLine(p.recommendation)}`,
    `- 제안서(이유, 변경 내용, 대안): ${path.join(proposalDir(root, id), "proposal.json")}`,
  ].join("\n");
}

runStep({
  step: "cto",
  checks: ["decision", "docs", "proposals"],
  validate(block, ctx) {
    const errors = [];
    const proposals = listOf(block.proposals);
    if ((checkResult(block, "proposals") === "pass") !== proposals.length > 0) {
      errors.push("새 제안이 있으면 proposals check를 pass로 하고 proposals에 id를 적는다. 없으면 na로 하고 점검한 범위를 evidence에 쓴다");
    }
    for (const id of proposals) errors.push(...validateNewProposal(ctx.root, id));
    errors.push(...validateApplied(block, ctx));
    if (checkResult(block, "decision") === "pass") {
      const decisions = Array.isArray(block.decisions) ? block.decisions : [];
      if (!decisions.length) errors.push("decisions에 결정 내용이 필요하다");
      if (decisions.some((d) => !hasText(d?.decision) || !hasText(d?.why) || !hasText(d?.alternatives))) {
        errors.push("decisions의 각 항목에는 decision, why, alternatives(대안과 트레이드오프)가 필요하다");
      }
    }
    if (checkResult(block, "docs") === "pass") {
      const files = Array.isArray(block.files) ? block.files : [];
      if (!files.length) errors.push("files에 수정한 문서 경로가 필요하다 (수정이 없으면 docs는 na)");
      for (const f of files) if (!fileExists(ctx, f)) errors.push(`수정했다고 적은 파일이 없다: ${f}`);
    }
    return errors;
  },
  feedback(block, ctx) {
    const sections = (block.decisions || []).map(
      (d) => `**판단:** ${d.decision}\n- 근거: ${d.why}\n- 대안·트레이드오프: ${d.alternatives}`,
    );
    if (block.files?.length) sections.push("**수정한 문서:**\n" + block.files.map((f) => `- ${f}`).join("\n"));

    // 처리 결과 기록: 적용 완료는 applied, 반려·수정 요청은 resolved
    const closed = listOf(block.applied).map((id) => [id, "applied"]);
    for (const id of listIds(ctx.root)) {
      if (["rejected", "revise"].includes(proposalState(ctx.root, id))) closed.push([id, "resolved"]);
    }
    for (const [id, status] of closed) writeResult(ctx.root, id, status, status === "applied" ? reportKey(block, ctx) : null);
    if (closed.length) sections.push("**처리한 제안:**\n" + closed.map(([id, status]) => `- ${id}: ${status}`).join("\n"));

    const verifying = listOf(block.verifying);
    if (verifying.length) sections.push("**적용했지만 확인 대기인 제안:**\n" + verifying.map((id) => `- ${id}`).join("\n"));
    const unapplied = listIds(ctx.root).filter((id) => proposalState(ctx.root, id) === "approved" && !verifying.includes(id));
    if (unapplied.length) sections.push("**승인됐지만 적용 전인 제안:**\n" + unapplied.map((id) => `- ${id}`).join("\n"));

    const proposals = listOf(block.proposals);
    if (!proposals.length) return { sections };
    sections.push(...proposals.map((id) => renderProposal(ctx.root, id)));
    sections.push("**사용자 행동:** 제안별로 승인, 반려, 수정 요청 중 하나를 알려준다. 결정 전에는 대상 파일을 수정할 수 없다.");
    const waiting = block.status !== "failure" && proposals.some((id) => readProposal(ctx.root, id).blocking);
    return {
      sections,
      label: waiting ? "🕓 승인 대기" : undefined,
      notice: `승인 요청 ${proposals.length}건: ${proposals.join(", ")}`,
    };
  },
});
