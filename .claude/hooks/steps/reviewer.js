#!/usr/bin/env node
// Reviewer 단계 콜백: 지적 목록, 리뷰 보고서, 리뷰한 최종본 커밋을 확인하고 통과한 커밋을 기록한다.
const { runStep, hasText, fileExists, git } = require("../lib/step-common");
const { recordApproved } = require("../lib/reviews");

const headOf = (ctx, branch) => git(ctx, ["rev-parse", "--verify", "--quiet", `refs/heads/${branch}`]);

const SEVERITY = { required: "필수", recommended: "권장" };

runStep({
  step: "reviewer",
  checks: ["correctness", "security", "convention", "design-match"],
  successRequires: ["correctness", "security", "convention"],
  validate(block, ctx) {
    const errors = [];
    if (!Array.isArray(block.findings)) return ["findings 배열이 필요하다 (지적이 없으면 빈 배열)"];
    if (block.findings.some((f) => !SEVERITY[f?.severity] || !hasText(f.file) || !hasText(f.issue) || !hasText(f.fix))) {
      errors.push("findings의 각 항목에는 severity(required/recommended), file, issue, fix가 필요하다");
    }
    if (block.status === "success" && block.findings.some((f) => f?.severity === "required")) {
      errors.push("필수 지적이 있으면 status는 failure여야 한다");
    }
    if (block.status !== "blocked") {
      const report = String(block.report || "");
      if (!report.startsWith("docs/reports/review/") || !fileExists(ctx, report)) {
        errors.push(`report에는 docs/reports/review/ 아래의 실제 보고서 경로가 필요하다: ${report || "(비어 있음)"}`);
      }
      if (!hasText(block.branch) || !hasText(block.commit)) {
        errors.push("리뷰한 최종본의 branch와 commit(전체 해시)이 필요하다");
      } else if (headOf(ctx, block.branch) !== block.commit) {
        errors.push(`commit이 ${block.branch}의 최신 커밋이 아니다. 리뷰 중 브랜치가 바뀌었으면 blocked로 보고한다`);
      }
    }
    return errors;
  },
  feedback(block, ctx) {
    if (block.status === "success") recordApproved(ctx.root, block.branch, block.commit);
    const sections = ["required", "recommended"].map((severity) => {
      const items = block.findings.filter((f) => f.severity === severity);
      const lines = items.map((f) => `- \`${f.file}${f.line ? `:${f.line}` : ""}\` ${f.issue}\n  - 수정점: ${f.fix}`);
      return `**${SEVERITY[severity]} 지적 ${items.length}건**` + (lines.length ? "\n" + lines.join("\n") : "");
    });
    if (block.commit) sections.push(`**리뷰한 최종본:** \`${block.branch}\` (커밋 \`${block.commit}\`)`);
    if (block.report) sections.push(`**보고서:** ${block.report}`);
    return { sections };
  },
});
