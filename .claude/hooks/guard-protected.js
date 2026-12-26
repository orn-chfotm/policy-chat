#!/usr/bin/env node
// PreToolUse hook (Edit|Write|NotebookEdit|Bash)
// 1) 서브에이전트 중에는 cto만 보호 경로를 수정할 수 있고, 사용자가 승인한 제안의 대상 파일만 가능하다.
//    메인 세션(=사용자)은 검사하지 않는다.
// 2) reviewer 에이전트는 읽기 전용이다. docs/reports/review/ 보고서 작성만 허용한다.
// Bash 검사는 명령 문자열 휴리스틱이라 우회가 가능하다. 최종 방어선은 병합 전 git diff 확인이다.
const fs = require("fs");
const path = require("path");
const { isProtected, isApprovedTarget, proposalDir } = require("./lib/proposals");
const { WORKTREES, projectRoot, loadConfig } = require("./lib/project");

// Bash 명령 문자열 안에서 보호 경로를 찾는 패턴 (상대/절대 경로 모두). 폴더는 그 안의 파일과 폴더 자체를 모두 잡는다
const PROTECTED_IN_CMD = [
  /(^|[\s"'=:(\/])(?:\.\/)?docs\/(?:project|reference|ai-feedback)(?![\w.-])/,
  /(^|[\s"'=:(\/])(?:\.\/)?docs\/README\.md/,
  /(^|[\s"'=:(\/])CLAUDE\.md/,
  /(^|[\s"'=:(\/])(?:\.\/)?harness\.config\.json/,
  /\.claude(?![\w.-])/,
];
// Windows는 대소문자를 구분하지 않으므로 경로 패턴은 모두 대소문자 무시
const PROTECTED_IN_CMD_CI = PROTECTED_IN_CMD.map((r) => new RegExp(r.source, "i"));
// Bash 명령 안의 경로 우회 표기(`/./`, `//`, `a/../`)를 접는다
const cleanCmd = (s) => {
  let c = s;
  for (let i = 0; i < 5; i++) {
    c = c.replace(/\/\.(?=\/)/g, "").replace(/\/{2,}/g, "/").replace(/[^\/\s"'=:]+\/\.\.\//g, "");
  }
  return c;
};
const FILE_WRITE =
  /(?:^|[\s;&|(`])(?:rm|rmdir|mv|cp|tee|touch|truncate|ln|dd|install|mkdir|chmod|chown)(?=\s)|\b(?:sed|perl)\b[^|;&]*\s-[a-zA-Z]*i|\b(?:Set-Content|Add-Content|Out-File|Remove-Item|Move-Item|Copy-Item|New-Item|Clear-Content)\b|\bgit\s+(?:-\S+\s+)*(?:checkout|restore|reset|rm|mv|apply|clean|stash)\b|\b(?:writeFileSync|appendFileSync|writeFile|appendFile|createWriteStream|copyFileSync|renameSync|unlinkSync|rmSync|mkdirSync)\b|\bwrite_text\b|\bwrite_bytes\b|\bopen\([^)]*['"][wax]\+?b?['"]/i;
// 마지막 줄: 인라인 스크립트(node -e, python -c 등)의 파일 쓰기 함수. 문자열 휴리스틱이라 모든 우회를 막지는 못한다
const GIT_WRITE =
  /\bgit\s+(?:-\S+\s+)*(?:add|commit|checkout|switch|reset|restore|merge|rebase|push|pull|apply|stash|cherry-pick|rm|mv|clean|am|revert|tag)\b/;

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
  const agent = input.agent_type;
  if (!agent) process.exit(0);

  // 디자인 채택 기록은 사용자의 결정이다. cto를 포함한 모든 서브에이전트의 쓰기를 막는다
  const SELECTION_MSG = "selection.json(디자인 채택 기록)은 사용자의 답을 받은 메인 세션만 쓸 수 있다. 채택이 필요하면 작업을 멈추고 상위에 보고하라.";
  const requested = input.tool_input || {};
  if (input.tool_name === "Bash") {
    const c = cleanCmd(String(requested.command || "").replace(/\\/g, "/"));
    if (/selection\.json/i.test(c) && (FILE_WRITE.test(c) || /\d*>>?\s*["']?[^\s;&|)<>]*selection\.json/i.test(c))) {
      deny(SELECTION_MSG);
    }
  } else {
    const file = require("path").posix.normalize(String(requested.file_path || requested.notebook_path || "").replace(/\\/g, "/"));
    if (/(^|\/)docs\/artifacts\/design\/[^/]+\/selection\.json$/i.test(file)) deny(SELECTION_MSG);
  }

  // 리뷰 통과 기록은 reviewer 단계 hook만 쓴다
  const APPROVED_MSG = "approved.json(리뷰 통과 기록)은 reviewer 단계 hook만 쓴다. 리뷰가 필요하면 최종 응답으로 상위에 보고하라.";
  if (input.tool_name === "Bash") {
    const c = cleanCmd(String(requested.command || "").replace(/\\/g, "/"));
    if (/reviewer\/approved\.json/i.test(c) && (FILE_WRITE.test(c) || />>?\s*["']?[^\s;&|)<>]*approved\.json/i.test(c))) deny(APPROVED_MSG);
  } else if (/(^|\/)docs\/reports\/steps\/reviewer\/approved\.json$/i.test(path.posix.normalize(String(requested.file_path || requested.notebook_path || "").replace(/\\/g, "/")))) {
    deny(APPROVED_MSG);
  }

  // 현재 폴더(cwd)는 하위 폴더일 수 있으므로 프로젝트 루트를 우선한다
  const slash = (v) => String(v || "").replace(/\\/g, "/").replace(/\/+$/, "");
  const projectDir = slash(projectRoot(input));
  // 프로젝트 폴더 밖의 worktree에서 연 세션은 CLAUDE_PROJECT_DIR이 그 worktree다
  const roots = [projectDir, slash(process.env.CLAUDE_PROJECT_DIR), slash(input.cwd)].filter(Boolean);
  const rel = (target) => {
    // `.`, `..`, `//` 같은 우회 표기를 먼저 정규화한다
    let p = path.posix.normalize(String(target).replace(/\\/g, "/"));
    // Git Bash 경로(/d/project)를 Windows 경로로 바꾼다
    if (process.platform === "win32") p = p.replace(/^\/([a-zA-Z])\//, "$1:/");
    // 프로젝트 루트와 worktree 경로(worktrees/<name>/)를 벗겨 상대 경로로 만든다
    const root = roots.find((r) => p.toLowerCase().startsWith(r.toLowerCase() + "/"));
    if (root) p = p.slice(root.length + 1);
    return p.replace(/^\.\//, "").replace(new RegExp(`^${WORKTREES}/[^/]+/`, "i"), "");
  };
  // 설정을 읽을 수 없으면 보호할 폴더를 알 수 없으므로 쓰기를 막는다
  const orDeny = (check) => {
    try {
      return check();
    } catch (e) {
      deny(e.message);
    }
  };
  const protectedMsg = (p) =>
    agent === "cto"
      ? `'${p}'는 사용자가 승인한 제안의 대상 파일이 아니다. docs/reports/cto/proposals/<id>/proposal.json으로 제안하고 승인을 받은 뒤 수정하라.`
      : `'${p}'는 CTO만 수정할 수 있다. 수정이 필요하면 최종 응답으로 상위에 요청하라. 보고서/산출물은 docs/reports/, docs/artifacts/ 에 작성한다.`;
  const RECORD_MSG = "제안의 decision.json은 사용자의 답을 받은 메인 세션만, result.json은 cto 단계 hook만 쓴다. 결정이 필요하면 작업을 마치고 상위에 보고하라.";
  const READONLY_MSG = "Reviewer는 읽기 전용이다. 코드를 수정하지 말고 지적만 하라. 보고서는 docs/reports/review/ 에만 쓸 수 있다.";

  const tool = input.tool_name;
  const ti = input.tool_input || {};

  if (tool === "Bash") {
    const cmd = cleanCmd(String(ti.command || "").replace(/\\/g, "/"));
    const targets = [];
    const re = /\d*>>?\s*([^\s;&|)<>]+)/g;
    let m;
    while ((m = re.exec(cmd))) {
      const t = m[1].replace(/^["']|["']$/g, "");
      if (t !== "/dev/null") targets.push(t);
    }
    if (agent === "reviewer" && (targets.length || FILE_WRITE.test(cmd) || GIT_WRITE.test(cmd))) {
      deny(READONLY_MSG);
    }
    // 제안 파일은 Edit/Write로만 쓴다. 그래야 파일별 규칙을 적용할 수 있다
    const RECORD_IN_CMD = /cto\/proposals|decision\.json/i;
    if (targets.some((t) => RECORD_IN_CMD.test(t)) || (FILE_WRITE.test(cmd) && RECORD_IN_CMD.test(cmd))) {
      deny(`${RECORD_MSG} 제안 파일은 Bash로 쓸 수 없다.`);
    }
    const hit = orDeny(() => targets.map(rel).find((t) => isProtected(projectDir, t)));
    if (hit) deny(agent === "cto" ? `'${hit}': CTO도 Bash로 보호 경로를 수정할 수 없다. 승인된 제안의 파일은 Edit/Write로 수정한다.` : protectedMsg(hit));
    const inProtectedDir = () => orDeny(() => loadConfig(projectDir).protectedDirs).some((d) => new RegExp(`(^|[\\s"'=:(/])${d.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}(?![\\w.-])`, "i").test(cmd));
    if (FILE_WRITE.test(cmd) && (PROTECTED_IN_CMD_CI.some((r) => r.test(cmd)) || inProtectedDir())) {
      deny("보호 경로(docs/project, docs/reference, docs/ai-feedback, docs/README.md, harness.config.json과 거기 적은 protectedDirs, 모든 CLAUDE.md와 .claude)를 변경하는 명령으로 보여 차단했다. CTO도 Bash로는 변경할 수 없다. 읽기 목적이면 쓰기 명령 없이 다시 실행하라.");
    }
    process.exit(0);
  }

  const target = ti.file_path || ti.notebook_path;
  if (!target) process.exit(0);
  const p = rel(target);
  if (agent === "reviewer" && !p.startsWith("docs/reports/review/")) deny(READONLY_MSG);

  const record = /^docs\/reports\/cto\/proposals\/(?:([^/]+)\/)?([^/]*)$/i.exec(p);
  if (record) {
    const [, id, file] = record;
    if (agent !== "cto") deny("제안(docs/reports/cto/proposals/)은 CTO만 작성한다. 의견은 최종 응답으로 상위에 전달하라.");
    if (/^(decision|result)\.json$/i.test(file)) deny(RECORD_MSG);
    const decided = id && ["decision.json", "result.json"].some((f) => fs.existsSync(path.join(proposalDir(projectDir, id), f)));
    if (decided) deny(`'${id}'는 결정이 기록된 제안이라 수정할 수 없다. 내용을 바꾸려면 새 제안(예: ${id}-r2)을 만든다.`);
    process.exit(0);
  }

  if (orDeny(() => isProtected(projectDir, p)) && !(agent === "cto" && isApprovedTarget(projectDir, p))) deny(protectedMsg(p));
  process.exit(0);
});
