#!/usr/bin/env node
// PM 단계 콜백: 요구사항 문서와 스텝 실행/스킵 결정을 확인한다.
const { runStep, hasText, cell, fileExists, checkResult } = require("../lib/step-common");

const PIPELINE_STEPS = ["design", "cto", "pl", "reviewer"];

runStep({
  step: "pm",
  checks: ["requirements", "pipeline", "user-confirm"],
  successRequires: ["requirements", "pipeline", "user-confirm"],
  validate(block, ctx) {
    const errors = [];
    const pipeline = Array.isArray(block.pipeline) ? block.pipeline : [];
    for (const step of PIPELINE_STEPS) {
      const item = pipeline.find((p) => p && p.step === step);
      if (!item) errors.push(`pipeline에 '${step}' 실행 여부가 없다`);
      else if (!hasText(item.reason)) errors.push(`pipeline '${step}'의 reason이 비어 있다`);
      else if (typeof item.run !== "boolean" && !(step === "reviewer" && item.run === "pl")) {
        errors.push(`pipeline '${step}'의 run은 true/false여야 한다 (reviewer만 "pl" 허용)`);
      }
    }
    if (checkResult(block, "requirements") === "pass" && !fileExists(ctx, block.report)) {
      errors.push(`report에 적은 요구사항 문서가 없다: ${block.report || "(비어 있음)"}`);
    }
    return errors;
  },
  feedback(block) {
    const runLabel = (run) => (run === true ? "실행" : run === false ? "스킵" : "PL 판단");
    const sections = [
      ["| 스텝 | 결정 | 사유 |", "|---|---|---|"]
        .concat(block.pipeline.map((p) => `| ${cell(p.step)} | ${runLabel(p.run)} | ${cell(p.reason)} |`))
        .join("\n"),
    ];
    if (block.report) sections.push(`**요구사항 문서:** ${block.report}`);
    return { sections };
  },
});
