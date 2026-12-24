#!/usr/bin/env node
// PA 단계 콜백: 브랜치·커밋을 확인하고 변경 파일을 git에서 직접 뽑는다.
const { runStep, git, checkResult, validateTest, changedFiles } = require("../lib/step-common");
const { loadConfig } = require("../lib/project");

runStep({
  step: "pa",
  checks: ["acceptance", "build", "test", "scope", "design-match", "commit"],
  successRequires: ["acceptance", "build", "scope", "commit"],
  validate(block, ctx) {
    // success인데 commit이 pass가 아닌 경우는 successRequires가 잡는다
    if (checkResult(block, "commit") !== "pass") return [];
    if (!block.branch || !block.commit) return ["branch와 commit(해시)이 필요하다"];
    if (git(ctx, ["rev-parse", "--verify", "--quiet", `refs/heads/${block.branch}`]) === null) {
      return [`브랜치가 없다: ${block.branch}`];
    }
    if (git(ctx, ["merge-base", "--is-ancestor", block.commit, `refs/heads/${block.branch}`]) === null) {
      return [`커밋 ${block.commit}이 ${block.branch}에 없다`];
    }
    if (block.status !== "success") return [];

    const base = `${loadConfig(ctx.root).branches.integration}-${block.task}`;
    if (!block.branch.startsWith(`${base}-PA`) || !/^\d+$/.test(block.branch.slice(base.length + 3))) {
      return [`branch는 ${base}-PA<N> 형식이어야 한다: ${block.branch}`];
    }
    if (git(ctx, ["rev-parse", "--verify", "--quiet", `refs/heads/${base}`]) === null) {
      return [`통합 브랜치가 없다: ${base}`];
    }
    const head = git(ctx, ["rev-parse", `refs/heads/${block.branch}`]);
    if (git(ctx, ["rev-parse", "--verify", "--quiet", `${block.commit}^{commit}`]) !== head) {
      return [`commit은 ${block.branch}의 최신 커밋이어야 한다`];
    }
    if (git(ctx, ["merge-base", "--is-ancestor", block.commit, `refs/heads/${base}`]) !== null) {
      return [`커밋 ${block.commit}은 이미 ${base}에 있다. 이번 작업의 새 커밋이 필요하다`];
    }
    return validateTest(block, ctx, changedFiles(ctx, base, block.branch));
  },
  feedback(block, ctx) {
    if (checkResult(block, "commit") !== "pass") return {};
    const base = block.branch.replace(/-PA\d+$/, "");
    const files = base === block.branch ? null : git(ctx, ["diff", "--name-only", `${base}...${block.branch}`]);
    const sections = [`**브랜치:** \`${block.branch}\` (커밋 \`${block.commit}\`)`];
    sections.push(
      files
        ? `**변경 파일 (${base} 대비, git 기준):**\n` + files.split("\n").map((f) => `- ${f}`).join("\n")
        : `**변경 파일:** ${base} 대비 목록을 확인할 수 없다`,
    );
    return { sections };
  },
});
