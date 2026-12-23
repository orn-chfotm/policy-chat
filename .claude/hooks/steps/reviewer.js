#!/usr/bin/env node
// Reviewer 단계 콜백: 필수/권장 지적 목록과 리뷰 보고서를 확인한다.
const { runStep, hasText, fileExists } = require("../lib/step-common");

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
    }
    return errors;
  },
  feedback(block) {
    const sections = ["required", "recommended"].map((severity) => {
      const items = block.findings.filter((f) => f.severity === severity);
      const lines = items.map((f) => `- \`${f.file}${f.line ? `:${f.line}` : ""}\` ${f.issue}\n  - 수정점: ${f.fix}`);
      return `**${SEVERITY[severity]} 지적 ${items.length}건**` + (lines.length ? "\n" + lines.join("\n") : "");
    });
    if (block.report) sections.push(`**보고서:** ${block.report}`);
    return { sections };
  },
});
