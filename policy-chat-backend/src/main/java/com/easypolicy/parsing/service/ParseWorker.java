package com.easypolicy.parsing.service;

import com.easypolicy.parsing.chunking.DraftChunker;
import com.easypolicy.parsing.extract.ExtractedPdf;
import com.easypolicy.parsing.extract.ParsingProperties;
import com.easypolicy.parsing.extract.PdfExtractException;
import com.easypolicy.parsing.extract.PdfExtractProcess;
import com.easypolicy.parsing.service.ParseJobService.ParseTask;
import com.easypolicy.post.dto.DraftChunk;
import com.easypolicy.post.service.PostFileStorage;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

/** 대기 중인 추출 작업을 하나씩 처리한다. */
@Component
@RequiredArgsConstructor
public class ParseWorker implements SchedulingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(ParseWorker.class);

    private final ParseJobService parseJobService;
    private final PostFileStorage postFileStorage;
    private final PdfExtractProcess pdfExtractProcess;
    private final ParsingProperties parsingProperties;

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addFixedDelayTask(this::runPending, parsingProperties.pollDelay());
    }

    void runPending() {
        // 워커가 하나라 지금 진행 중인 작업은 서버가 멈췄거나 결과를 저장하지 못해 남은 것이다
        parseJobService.recoverInterrupted();
        Optional<ParseTask> task = parseJobService.startNext();
        while (task.isPresent()) {
            run(task.get());
            task = parseJobService.startNext();
        }
    }

    private void run(ParseTask task) {
        try {
            ExtractedPdf pdf = pdfExtractProcess.extract(postFileStorage.resolve(task.storageKey()));
            List<DraftChunk> drafts = DraftChunker.chunk(pdf);
            if (drafts.isEmpty()) {
                throw new PdfExtractException("글자를 찾을 수 없습니다. 스캔한 이미지 PDF는 지원하지 않습니다.");
            }
            parseJobService.succeed(task, pdf.pages().size(), drafts);
        } catch (PdfExtractException e) {
            log.warn("parse job failed: jobId={}", task.jobId());
            parseJobService.fail(task, e.getMessage());
        } catch (RuntimeException | Error e) {
            // Error도 같은 파일로 되풀이될 수 있어 다시 대기시키지 않고 실패로 끝낸다
            log.error("parse job failed: jobId={}", task.jobId(), e);
            parseJobService.fail(task, "처리 중 오류가 발생했습니다. 파일을 다시 올려주세요.");
        }
    }
}
