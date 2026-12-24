// 보호 경로와 CTO 변경 제안(proposal)의 판정. guard-protected.js와 steps/cto.js가 함께 쓴다.
// docs/reports/cto/proposals/<id>/
//   proposal.json  CTO가 작성
//   decision.json  사용자의 답을 받은 메인 세션만 작성
//   result.json    cto 단계 hook만 작성
const fs = require("fs");
const path = require("path");
const { loadConfig } = require("./project");

const PROPOSAL_ROOT = "docs/reports/cto/proposals";
const TYPES = ["doc", "tech", "harness", "structure"];
const DECISIONS = ["approved", "rejected", "revise"];
const TEXT_FIELDS = ["title", "reason", "evidence", "change", "recommendation", "alternatives", "ifRejected"];

// Windows는 대소문자를 구분하지 않으므로 경로 패턴은 모두 대소문자 무시
const PROTECTED = [
  /^docs\/project\//i,
  /^docs\/reference\//i,
  /^docs\/ai-feedback\//i,
  /^docs\/README\.md$/i,
  /^harness\.config\.json$/i,
  // 루트와 각 코드 폴더
  /(^|\/)CLAUDE\.md$/i,
  /(^|\/)\.claude\//i,
];

// 공통 보호 경로이거나 harness.config.json의 protectedDirs 아래인가. 설정이 잘못되면 오류를 던진다
const isProtected = (root, p) =>
  PROTECTED.some((re) => re.test(p)) || loadConfig(root).protectedDirs.some((d) => p.toLowerCase().startsWith(`${d.toLowerCase()}/`));
const normalize = (p) => path.posix.normalize(String(p).replace(/\\/g, "/")).replace(/^\.\//, "");
const hasText = (v) => typeof v === "string" && v.trim() !== "";
const isId = (id) => /^[a-z0-9]+(-[a-z0-9]+)*$/.test(id || "");
const proposalDir = (root, id) => path.join(root, PROPOSAL_ROOT, id);
const readJson = (file) => JSON.parse(fs.readFileSync(file, "utf8"));

function validateProposal(proposal) {
  const errors = [];
  if (!TYPES.includes(proposal?.type)) errors.push(`type은 ${TYPES.join(", ")} 중 하나여야 한다`);
  for (const field of TEXT_FIELDS) if (!hasText(proposal?.[field])) errors.push(`${field}가 비어 있다`);
  if (typeof proposal?.blocking !== "boolean") errors.push("blocking(현재 작업이 이 결정에 의존하는지)은 true/false여야 한다");
  const files = proposal?.files;
  if (!Array.isArray(files) || !files.length) errors.push("files(수정할 파일의 정확한 경로)가 필요하다");
  else if (files.some((f) => !hasText(f) || path.isAbsolute(f) || normalize(f).startsWith("..") || /[*?]|\/$/.test(f))) {
    errors.push("files는 저장소 기준 상대 파일 경로여야 한다 (폴더, 와일드카드 불가)");
  }
  return errors;
}

// missing | pending | approved | rejected | revise | closed | invalid
function proposalState(root, id) {
  const dir = proposalDir(root, id);
  if (!fs.existsSync(path.join(dir, "proposal.json"))) return "missing";
  if (fs.existsSync(path.join(dir, "result.json"))) return "closed";
  if (!fs.existsSync(path.join(dir, "decision.json"))) return "pending";
  try {
    const { decision } = readJson(path.join(dir, "decision.json"));
    return DECISIONS.includes(decision) ? decision : "invalid";
  } catch {
    return "invalid";
  }
}

const readProposal = (root, id) => readJson(path.join(proposalDir(root, id), "proposal.json"));

function listIds(root) {
  const base = path.join(root, PROPOSAL_ROOT);
  if (!fs.existsSync(base)) return [];
  return fs.readdirSync(base, { withFileTypes: true }).filter((e) => e.isDirectory()).map((e) => e.name);
}

// 승인됐고 아직 처리하지 않은 제안의 대상 파일인가. 읽을 수 없는 제안은 승인으로 보지 않는다
function isApprovedTarget(root, rel) {
  const target = normalize(rel).toLowerCase();
  return listIds(root).some((id) => {
    if (proposalState(root, id) !== "approved") return false;
    try {
      const proposal = readProposal(root, id);
      return !validateProposal(proposal).length && proposal.files.some((f) => normalize(f).toLowerCase() === target);
    } catch {
      return false;
    }
  });
}

module.exports = {
  PROPOSAL_ROOT, isProtected, normalize, isId, proposalDir, validateProposal, proposalState, readProposal, listIds, isApprovedTarget,
};
