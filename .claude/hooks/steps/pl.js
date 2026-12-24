#!/usr/bin/env node
// PL 단계 콜백: 통합 결과와 사용자가 검수할 브랜치를 확인한다.
const { runStep, git, checkResult, validateTest, changedFiles } = require("../lib/step-common");
const { loadConfig } = require("../lib/project");

const branchExists = (ctx, name) => git(ctx, ["rev-parse", "--verify", "--quiet", `refs/heads/${name}`]) !== null;

runStep({
  step: "pl",
  checks: ["task-split", "merge", "build", "test", "protected-diff"],
  successRequires: ["task-split", "merge", "build", "protected-diff"],
  validate(block, ctx) {
    if (checkResult(block, "merge") === "pass" && (!block.branch || !branchExists(ctx, block.branch))) {
      return [`branch에 적은 통합 브랜치가 없다: ${block.branch || "(비어 있음)"}`];
    }
    if (block.status !== "success") return [];
    const { integration } = loadConfig(ctx.root).branches;
    if (block.branch !== `${integration}-${block.task}`) {
      return [`branch는 ${integration}-${block.task}여야 한다: ${block.branch || "(비어 있음)"}`];
    }
    return validateTest(block, ctx, changedFiles(ctx, integration, block.branch));
  },
  feedback(block, ctx) {
    if (!block.branch || !branchExists(ctx, block.branch)) return {};
    const head = git(ctx, ["rev-parse", `refs/heads/${block.branch}`]);
    const sections = [`**검수할 브랜치:** \`${block.branch}\` (hook이 확인한 HEAD \`${head}\`)`];
    const { integration } = loadConfig(ctx.root).branches;
    const files = git(ctx, ["diff", "--name-only", `${integration}...${block.branch}`]);
    if (files) sections.push(`**${integration} 대비 변경 파일:**\n` + files.split("\n").map((f) => `- ${f}`).join("\n"));
    return { sections };
  },
});
