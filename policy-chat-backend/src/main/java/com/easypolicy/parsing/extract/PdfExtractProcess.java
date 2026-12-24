package com.easypolicy.parsing.extract;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * PDF 해석을 별도 Java 프로세스에서 실행한다. 잘못된 파일이 메모리나 시간을 다 써도 backend는 영향을 받지 않는다.
 */
@Component
public class PdfExtractProcess {

    private static final String BOOT_LAUNCHER = "org.springframework.boot.loader.launch.PropertiesLauncher";

    /** 글꼴 목록을 파일마다 다시 만들면 몇 초씩 걸려 작업 폴더 밖에 남겨 둔다. */
    private static final Path FONT_CACHE = Path.of(System.getProperty("java.io.tmpdir"), "policy-chat-fontcache");

    private final int maxPages;
    private final String maxHeap;
    private final Duration timeout;

    public PdfExtractProcess(@Value("${easy-policy.parsing.max-pages}") int maxPages,
            @Value("${easy-policy.parsing.max-heap}") String maxHeap,
            @Value("${easy-policy.parsing.timeout}") Duration timeout) {
        this.maxPages = maxPages;
        this.maxHeap = maxHeap;
        this.timeout = timeout;
    }

    /**
     * PDF 파일의 글과 표를 뽑는다. 끝날 때까지 기다린다.
     *
     * @throws PdfExtractException 암호·페이지 수·시간 제한에 걸리거나 읽을 수 없는 파일일 때
     */
    public ExtractedPdf extract(Path pdf) {
        try {
            Path workDir = Files.createTempDirectory("pdf-extract");
            Path output = workDir.resolve("result.json");
            try {
                requireSuccess(run(pdf, output, workDir));
                return JsonMapper.shared().readValue(output.toFile(), ExtractedPdf.class);
            } finally {
                try (var files = Files.list(workDir)) {
                    for (Path file : files.toList()) {
                        Files.deleteIfExists(file);
                    }
                }
                Files.deleteIfExists(workDir);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private int run(Path pdf, Path output, Path workDir) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command(pdf, output, workDir))
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        // DB 비밀번호 같은 환경 변수를 넘기지 않는다. Windows는 SystemRoot가 없으면 Java가 시작되지 않는다
        Map<String, String> environment = builder.environment();
        environment.keySet().removeIf(name -> !name.equalsIgnoreCase("SystemRoot"));
        Process process = builder.start();
        try {
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new PdfExtractException("파일을 읽는 데 시간이 너무 오래 걸려 중단했습니다.");
            }
            return process.exitValue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } finally {
            process.destroyForcibly().onExit().join();
        }
    }

    private List<String> command(Path pdf, Path output, Path workDir) throws IOException {
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx" + maxHeap,
                "-Djava.awt.headless=true",
                "-Dpdfbox.fontcache=" + Files.createDirectories(FONT_CACHE)));
        String classPath = System.getProperty("java.class.path");
        if (Files.isRegularFile(Path.of(classPath.split(System.getProperty("path.separator"))[0]))
                && !classPath.contains(System.getProperty("path.separator"))) {
            // 실행 jar는 라이브러리를 안에 담고 있어 Spring Boot 실행기로 시작 클래스를 바꾼다
            command.addAll(List.of("-Dloader.main=" + PdfExtractMain.class.getName(), "-cp", classPath, BOOT_LAUNCHER));
        } else {
            // classpath가 길면 Windows의 명령 길이 제한을 넘으므로 파일로 넘긴다
            Path arguments = Files.writeString(workDir.resolve("arguments"),
                    "-cp \"" + classPath.replace("\\", "\\\\") + "\"");
            command.addAll(List.of("@" + arguments, PdfExtractMain.class.getName()));
        }
        command.addAll(List.of(pdf.toString(), output.toString(), String.valueOf(maxPages)));
        return command;
    }

    private void requireSuccess(int exitCode) {
        switch (exitCode) {
            case 0 -> { }
            case PdfExtractMain.ENCRYPTED -> throw new PdfExtractException("암호가 걸린 PDF는 읽을 수 없습니다.");
            case PdfExtractMain.TOO_MANY_PAGES ->
                    throw new PdfExtractException("PDF는 " + maxPages + "페이지까지 처리할 수 있습니다.");
            default -> throw new PdfExtractException("PDF를 읽을 수 없습니다. 파일이 손상되지 않았는지 확인해주세요.");
        }
    }
}
