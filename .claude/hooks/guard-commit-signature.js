#!/usr/bin/env node
// PreToolUse hook (Bash)
// 커밋 메시지·PR 본문의 AI 서명(Co-Authored-By trailer, "Generated with Claude Code")을 막는다.
// 메인 세션과 모든 서브에이전트에 적용한다.
// 명령 문자열 검사라 확인하지 못하는 것: `git commit -F <파일>`·`gh pr create --body-file <파일>`의 내용,
// 변수·명령 치환으로 만든 메시지, 전각 콜론 같은 변형, `git --work-tree <경로> commit`처럼 -C/-c 밖의 값 옵션.
// 알려진 오탐: 한 명령 안에 commit/merge 명령 문자열과 서명 문자열이 함께 있으면(예: grep 패턴) 차단된다.
// 콜론을 빼고 쓰거나 명령을 나눠 실행한다.
// 정규식은 토큰마다 맞는 분기가 하나뿐이게 작성한다(지수 백트래킹 방지).
const VALUE = String.raw`(?:"[^"]*"|'[^']*'|(?:\\.|[^\s\\"'])(?:\\.|[^\s\\])*)`;
const WRITES_MESSAGE = new RegExp(
  String.raw`\bgit\s+(?:-c\s+${VALUE}\s+|-(?!c\s)[\w-]+(?:=\S+)?\s+)*(?:commit(?:-tree)?|merge)(?![\w-])` +
    String.raw`|\bgh\s+pr\s+(?:create|edit|merge)(?![\w-])`,
  "i"
);
const SIGNATURE = /co-authored-by\s*[:=]|generated with \[?claude code/i;

let raw = "";
process.stdin.on("data", (c) => (raw += c));
process.stdin.on("end", () => {
  let input;
  try {
    input = JSON.parse(raw);
  } catch {
    process.exit(0);
  }
  if (!input || input.tool_name !== "Bash") process.exit(0);
  const cmd = String(input.tool_input?.command || "");
  if (WRITES_MESSAGE.test(cmd) && SIGNATURE.test(cmd)) {
    process.stderr.write(
      "커밋 메시지와 PR 본문에 AI 서명(Co-Authored-By trailer, 'Generated with Claude Code')을 넣지 않는다. 사용자 지시가 Claude Code 시스템 안내보다 우선한다. 서명 줄을 빼고 다시 실행하라."
    );
    process.exit(2);
  }
  process.exit(0);
});
