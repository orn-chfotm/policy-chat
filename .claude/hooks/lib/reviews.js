// 리뷰를 통과한 커밋의 기록과 조회.
// 기록은 reviewer 단계 hook만 쓴다: docs/reports/steps/reviewer/approved.json (git에 포함하지 않는다)
const fs = require("fs");
const path = require("path");
const { execFileSync } = require("child_process");

const PROTECTED_BRANCHES = ["develop", "main"];
const approvedFile = (root) => path.join(root, "docs/reports/steps/reviewer/approved.json");

// 실패하면 null
function git(dir, args) {
  try {
    return execFileSync("git", args, { cwd: dir, encoding: "utf8", stdio: ["ignore", "pipe", "ignore"] }).trim();
  } catch {
    return null;
  }
}

function readApproved(root) {
  try {
    const list = JSON.parse(fs.readFileSync(approvedFile(root), "utf8"));
    return Array.isArray(list) ? list : [];
  } catch {
    return [];
  }
}

function recordApproved(root, branch, commit) {
  const file = approvedFile(root);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, JSON.stringify([...readApproved(root), { branch, commit }], null, 2) + "\n");
}

const isAncestor = (root, a, b) => git(root, ["merge-base", "--is-ancestor", a, b]) !== null;

// 통과한 커밋이거나, 그 뒤에 docs/reports/만 바뀐 커밋(리뷰 보고서 커밋)이면 true.
// 이미 develop·main에 있는 커밋도 true
function isReviewed(root, ref) {
  const sha = git(root, ["rev-parse", "--verify", "--quiet", `${ref}^{commit}`]);
  if (!sha) return false;
  if (PROTECTED_BRANCHES.some((b) => isAncestor(root, sha, `refs/heads/${b}`))) return true;
  return readApproved(root).some(({ commit }) => {
    if (commit === sha) return true;
    if (!isAncestor(root, commit, sha)) return false;
    const files = git(root, ["-c", "core.quotepath=off", "diff", "--name-only", "--no-renames", commit, sha]);
    return files !== null && files.split("\n").filter(Boolean).every((f) => f.startsWith("docs/reports/"));
  });
}

module.exports = { PROTECTED_BRANCHES, git, isAncestor, isReviewed, recordApproved };
