// 프로젝트마다 다른 값(harness.config.json)과 메인 작업 폴더의 위치. 모든 hook이 함께 쓴다.
const fs = require("fs");
const path = require("path");

const CONFIG = "harness.config.json";
// 메인 작업 폴더 아래에서 worktree를 만드는 폴더
const WORKTREES = "worktrees";

// worktree 안의 경로면 메인 작업 폴더의 같은 위치를, 아니면 그대로 돌려준다.
// worktree의 .git은 `gitdir: <메인>/.git/worktrees/<이름>`이 적힌 파일이다
function mainRoot(dir) {
  const start = path.resolve(dir);
  for (let top = start; ; top = path.dirname(top)) {
    const dotGit = path.join(top, ".git");
    if (fs.existsSync(dotGit)) {
      if (!fs.statSync(dotGit).isFile()) return start;
      const found = /^gitdir:\s*(.+?)[\\/]\.git[\\/]worktrees[\\/]/m.exec(fs.readFileSync(dotGit, "utf8"));
      return found ? path.resolve(top, found[1], path.relative(top, start)) : start;
    }
    if (path.dirname(top) === top) return start;
  }
}

const projectRoot = (input) => mainRoot(process.env.CLAUDE_PROJECT_DIR || input.cwd || process.cwd());

// 설정이 없거나 잘못되면 검사를 건너뛰지 않도록 오류를 던진다
function loadConfig(root) {
  const guide = `형식: .claude/docs/ai-process/README.md의 "새 프로젝트에 적용"`;
  let config;
  try {
    config = JSON.parse(fs.readFileSync(path.join(root, CONFIG), "utf8"));
  } catch (e) {
    throw new Error(`루트의 ${CONFIG}을 읽을 수 없다(${e.message}). ${guide}`);
  }
  const isName = (v) => typeof v === "string" && /^[^\s\\]+$/.test(v) && !v.endsWith("/");
  // ./a, a//b, ../a, 절대 경로는 경로 비교에서 어긋나므로 받지 않는다
  const isDir = (v) => isName(v) && path.posix.normalize(v) === v && !/^(?:\.\.?(?:\/|$)|\/|[a-zA-Z]:)/.test(v);
  const { branches, testRequiredDirs, protectedDirs = [] } = config || {};
  if (!isName(branches?.integration) || !isName(branches?.release)) throw new Error(`${CONFIG}의 branches.integration, branches.release가 필요하다. ${guide}`);
  if (!Array.isArray(testRequiredDirs) || !testRequiredDirs.length || !testRequiredDirs.every(isDir)) {
    throw new Error(`${CONFIG}의 testRequiredDirs(테스트가 필수인 폴더, 끝에 / 없이)가 필요하다. ${guide}`);
  }
  if (!Array.isArray(protectedDirs) || !protectedDirs.every(isDir)) throw new Error(`${CONFIG}의 protectedDirs는 프로젝트 루트 기준 폴더 목록이다(./ 없이, 끝에 / 없이). ${guide}`);
  const missing = [...testRequiredDirs, ...protectedDirs].filter((d) => !fs.existsSync(path.join(root, d)));
  if (missing.length) throw new Error(`${CONFIG}에 적은 폴더가 없다: ${missing.join(", ")}. ${guide}`);
  return { branches, testRequiredDirs, protectedDirs };
}

// 로컬 기록 폴더가 git에 올라가지 않게 폴더 안에 .gitignore를 둔다
function ensureIgnored(dir) {
  fs.mkdirSync(dir, { recursive: true });
  const file = path.join(dir, ".gitignore");
  if (!fs.existsSync(file)) fs.writeFileSync(file, "*\n");
}

module.exports = { WORKTREES, mainRoot, projectRoot, loadConfig, ensureIgnored };
