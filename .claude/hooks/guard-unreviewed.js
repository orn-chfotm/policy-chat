#!/usr/bin/env node
// PreToolUse hook (Bash|PowerShell): Reviewer를 통과하지 않은 내용이 develop·main에 들어가는 것을 막는다.
// 메인 세션과 모든 서브에이전트에 적용한다. develop-<topic>과 PA 브랜치의 커밋은 리뷰할 최종본을 만드는 데 필요하므로 막지 않는다.
// 명령 문자열 검사라 스크립트 파일·별칭·변수·`bash -c`·`eval`로 감싼 git 명령, `gh pr merge`, GitHub 화면의 병합은 확인하지 못한다.
// 아래의 develop·main은 harness.config.json의 branches에 적은 이름이다.
// hook이 시간 초과로 끝나거나 실행되지 않으면 명령은 막히지 않는다.
const path = require("path");
const { protectedBranches, git, isAncestor, isReviewed } = require("./lib/reviews");
const { projectRoot } = require("./lib/project");

const GLOBAL_VALUE_OPTIONS = ["-C", "-c", "--git-dir", "--work-tree", "--namespace"];
const MERGE_VALUE_OPTIONS = ["-m", "-F", "-s", "-X", "--file", "--strategy", "--strategy-option", "--into-name", "--cleanup"];
const REBASE_VALUE_OPTIONS = ["--onto", "-s", "-X", "-x", "--exec", "--strategy", "--strategy-option"];
// git 앞에 올 수 있는 셸 예약어와 실행 접두어
const PREFIXES = /^(?:if|then|elif|else|while|until|do|!|time|env|command|exec|nohup|sudo|timeout|nice)$/;
// 따옴표 안은 그대로 두고 리다이렉트(2>&1, > file, < file)만 지운다
const REDIRECT = /("(?:\\.|[^"\\])*"|'[^']*')|(?:(?<![^\s;|&(){}])\d|&)?(?:>>?|<{1,3})(?:&[\d-]|[|-]?[ \t]*(?:"[^"]*"|'[^']*'|[^\s;|&(){}<>]+))/g;
// 이 브랜치에서 새 내용을 직접 만드는 명령
const WRITES = ["commit", "cherry-pick", "rebase", "revert", "am"];

function deny(why) {
  process.stderr.write(
    `리뷰를 통과하지 않은 내용이 develop·main에 들어갈 수 있어 차단했다: ${why}\n` +
      "작업 브랜치(develop-<topic>)에서 통합을 마치고 Reviewer의 성공 판정을 받은 뒤, 사용자 확인을 받아 `git merge --no-ff develop-<topic>`으로 병합한다. " +
      "리뷰 뒤에 코드가 바뀌었거나 병합 충돌이 나면 작업 브랜치에서 고치고 다시 리뷰받는다. 절차: .claude/docs/ai-process/02-workflow.md 1절 8~9항",
  );
  process.exit(2);
}

// 명령을 연산자로 나누고 토큰으로 자른다. 따옴표 안의 연산자는 나누지 않는다
function segments(raw) {
  const cmd = raw.replace(/\\\r?\n/g, " ").replace(REDIRECT, (_, quoted) => quoted ?? " ");
  const list = [[]];
  for (const m of cmd.matchAll(/&&|\|\||[;|\n&(){}`]|(?:"(?:\\.|[^"\\])*"|'[^']*'|\\.|[^\s;|&(){}`"'\\])+/g)) {
    if (/^(?:&&|\|\||[;|\n&(){}`])$/.test(m[0])) list.push([]);
    else list[list.length - 1].push(m[0].replace(/"((?:\\.|[^"\\])*)"|'([^']*)'/g, (_, a, b) => a ?? b));
  }
  return list.filter((tokens) => tokens.length);
}

function positionals(args, valueOptions = []) {
  const out = [];
  for (let i = 0; i < args.length; i++) {
    if (valueOptions.includes(args[i])) i++;
    else if (!args[i].startsWith("-")) out.push(args[i]);
  }
  return out;
}

// Git Bash 경로(/d/project)를 Windows 경로로 바꾼다
const resolveDir = (base, dir) =>
  path.resolve(base, process.platform === "win32" ? dir.replace(/^\/([a-zA-Z])(?=\/|$)/, "$1:/") : dir);

function check(cmd, cwd, root) {
  const commonDir = (dir) => {
    const out = git(dir, ["rev-parse", "--git-common-dir"]);
    return out && path.resolve(dir, out).toLowerCase();
  };
  const project = commonDir(root);
  const isProtected = (name) => protectedBranches(root).includes(String(name || "").replace(/^refs\/heads\//, ""));
  const inProject = (dir) => /[$~]/.test(dir) || !path.relative(root, dir).match(/^\.\.|^[a-zA-Z]:/);
  let dir = cwd;
  // 같은 명령 안의 checkout·switch 결과를 폴더별로 기억한다
  const switched = new Map();

  for (const tokens of segments(cmd)) {
    // 접두어의 옵션과 값(예: timeout -k 5 60)도 함께 벗긴다
    for (let prefixed = false; tokens.length; tokens.shift()) {
      if (PREFIXES.test(tokens[0])) prefixed = true;
      else if (!/^\w+=/.test(tokens[0]) && !(prefixed && /^(?:-|\d)/.test(tokens[0]))) break;
    }
    if (/^(cd|Set-Location|pushd)$/i.test(tokens[0] || "")) {
      const target = positionals(tokens.slice(1))[0];
      if (target) dir = resolveDir(dir, target);
      continue;
    }
    if (!/^(?:.*[\\/])?git(?:\.exe)?$/i.test(tokens[0] || "")) continue;

    let target = dir;
    let i = 1;
    for (; tokens[i]?.startsWith("-"); i++) {
      if (tokens[i] === "-C") target = resolveDir(target, tokens[i + 1] || ".");
      if (GLOBAL_VALUE_OPTIONS.includes(tokens[i])) i++;
    }
    const sub = tokens[i];
    const args = tokens.slice(i + 1);
    const repo = commonDir(target);
    // 다른 저장소이거나, 이 프로젝트 밖의 확인할 수 없는 경로(방금 만든 폴더 등)
    if (repo ? repo !== project : !inProject(target)) continue;

    // 브랜치를 직접 옮기는 명령
    if (sub === "push" || sub === "fetch") {
      const refs = positionals(args).slice(1).map((r) => r.replace(/^\+/, "").split(":"));
      const moved = refs.find(([src, dst]) => dst && isProtected(dst) && src.replace(/^refs\/heads\//, "") !== dst.replace(/^refs\/heads\//, ""));
      if (moved) deny(`git ${sub} ${moved.join(":")}`);
      continue;
    }
    if (sub === "update-ref" && isProtected(positionals(args, ["-m"])[0])) deny("git update-ref");
    if (sub === "branch" && args.some((a) => /^(-[fMC]|--force)$/.test(a)) && positionals(args).some(isProtected)) deny("git branch로 브랜치를 강제로 옮긴다");
    if (sub === "checkout" || sub === "switch") {
      const reset = args.findIndex((a) => /^(-B|-C|--force-create)$/.test(a));
      if (reset >= 0 && isProtected(args[reset + 1])) deny(`git ${sub} ${args[reset]} ${args[reset + 1]}`);
      // 이름 뒤에 다른 인자가 있으면(git checkout develop <파일>) 브랜치 전환이 아니다
      const [name, ...files] = positionals(args);
      const creates = args.some((a) => /^(-b|-c|--create)$/.test(a));
      if (name && !args.includes("--") && (reset >= 0 || creates || (!files.length && git(root, ["rev-parse", "--verify", "--quiet", `refs/heads/${name}`]) !== null))) {
        switched.set(target.toLowerCase(), name);
      }
      continue;
    }

    // git rebase <기준> <브랜치>는 현재 브랜치와 관계없이 <브랜치>를 고친다
    if (sub === "rebase" && isProtected(positionals(args, REBASE_VALUE_OPTIONS)[1])) deny("develop·main을 git rebase로 고친다");
    if (sub !== "merge" && sub !== "pull" && sub !== "reset" && !WRITES.includes(sub)) continue;
    const branch = switched.get(target.toLowerCase()) ?? git(target, ["branch", "--show-current"]);
    if (branch === null) deny(`작업 폴더를 확인할 수 없다(${target}). 경로를 변수 없이 적는다`);
    if (!isProtected(branch)) continue;

    if (WRITES.includes(sub)) {
      // 저장소에 커밋이 하나도 없으면 첫 커밋은 허용한다. 명령이 실패하면(null) 허용하지 않는다
      const isFirst = sub === "commit" && git(target, ["rev-list", "-n", "1", "--all"]) === "";
      if (!args.includes("--abort") && !isFirst) deny(`${branch}에서 git ${sub}`);
    } else if (sub === "merge") {
      if (args.includes("--abort") || args.includes("--quit")) continue;
      const refs = positionals(args, MERGE_VALUE_OPTIONS);
      if (!refs.length) deny(`${branch}에서 병합할 브랜치를 적지 않은 git merge`);
      const bad = refs.find((ref) => !isReviewed(root, ref));
      if (bad) deny(`${bad}의 최신 커밋에 Reviewer 성공 기록이 없다`);
    } else if (sub === "pull") {
      const refs = positionals(args).slice(1);
      if (refs.some((ref) => ref !== branch)) deny(`${branch}에서 git pull ${refs.join(" ")}`);
    } else {
      const ref = positionals(args)[0];
      const sha = ref && git(target, ["rev-parse", "--verify", "--quiet", `${ref}^{commit}`]);
      if (sha && !isAncestor(root, sha, `refs/heads/${branch}`) && !isReviewed(root, sha)) deny(`${branch}에서 git reset ${ref}`);
    }
  }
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
  const cmd = String(input?.tool_input?.command || "");
  if (!/\bgit\b/i.test(cmd)) process.exit(0);
  const cwd = input.cwd || process.cwd();
  const root = projectRoot(input);
  try {
    check(cmd, cwd, root);
  } catch (e) {
    deny(`검사 중 오류가 났다(${e.message})`);
  }
  process.exit(0);
});
