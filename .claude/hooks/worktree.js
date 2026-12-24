#!/usr/bin/env node
// WorktreeCreate·WorktreeRemove hook: worktree를 .claude/ 밖의 <메인 작업 폴더>/worktrees/<이름>에 만들고 지운다.
// Claude Code의 기본 동작을 대신한다. 만들 때는 stdout의 마지막 줄을 worktree 경로로 읽으므로 다른 출력은 stderr로 보낸다.
// 서브에이전트가 끝난 worktree에는 WorktreeRemove가 실행되지 않는다. PL이 정리한다.
const fs = require("fs");
const path = require("path");
const { execFileSync } = require("child_process");
const { WORKTREES, projectRoot, ensureIgnored } = require("./lib/project");

const input = JSON.parse(fs.readFileSync(0, "utf8"));
const root = projectRoot(input);
const base = path.join(root, WORKTREES);
const git = (...args) => execFileSync("git", args, { cwd: root, stdio: ["ignore", 2, 2] });

if (input.hook_event_name === "WorktreeCreate") {
  const name = String(input.name || "");
  if (!/^[A-Za-z0-9][\w.-]*$/.test(name)) throw new Error(`worktree 이름을 쓸 수 없다: ${name}`);
  const dir = path.join(base, name);
  ensureIgnored(base);
  // 같은 이름으로 다시 부르면 있던 worktree를 그대로 쓴다
  if (!fs.existsSync(path.join(dir, ".git"))) git("worktree", "add", "-b", `worktree-${name}`, dir, "HEAD");
  console.log(dir);
} else {
  const dir = path.resolve(String(input.worktree_path || ""));
  if (path.dirname(dir) !== base) throw new Error(`${WORKTREES}/ 밖의 폴더는 지우지 않는다: ${dir}`);
  // 커밋하지 않은 변경이나 병합하지 않은 커밋이 있으면 git이 거부하고 그대로 남는다
  git("worktree", "remove", dir);
  try {
    git("branch", "-d", `worktree-${path.basename(dir)}`);
  } catch {
    // 병합하지 않은 브랜치는 남긴다
  }
}
