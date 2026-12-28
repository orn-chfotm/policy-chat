package com.easypolicy.chat.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.ai.adapter.EmbeddingConfig;
import com.easypolicy.board.domain.Board;
import com.easypolicy.board.repository.BoardQueryRepositoryImpl;
import com.easypolicy.board.repository.BoardRepository;
import com.easypolicy.board.service.BoardService;
import com.easypolicy.chat.dto.ContextChunk;
import com.easypolicy.chat.dto.RetrievedContext;
import com.easypolicy.search.adapter.ElasticsearchSearchAdapter;
import com.easypolicy.search.port.ChunkDocument;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchClientAutoConfiguration;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchRestClientAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import javax.sql.DataSource;

/**
 * 실행 중인 로컬 환경의 실제 데이터로 검색만 해 본다. 환경 변수 {@code RETRIEVAL_LIVE_QUESTIONS}(UTF-8 질문 파일,
 * 한 줄에 하나)가 있을 때만 실행한다. 읽기 전용이며 결과는 {@code build/retrieval-live/result.txt}에 쓴다. 질문과
 * 제목은 표준 출력, 테스트 이름, 단언 message에 넣지 않는다.
 */
@EnabledIfEnvironmentVariable(named = "RETRIEVAL_LIVE_QUESTIONS", matches = ".+")
@SpringBootTest(classes = RetrievalLiveTest.Config.class)
@ActiveProfiles("local") // 실제 로컬 설정으로 확인한다. 아래 동적 속성(읽기 전용 등)이 설정 파일보다 우선한다
class RetrievalLiveTest {

    // 전체 애플리케이션을 띄우지 않는다. Flyway, 스케줄러, Worker를 읽지 않는다
    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class,
            TransactionAutoConfiguration.class, JacksonAutoConfiguration.class,
            ElasticsearchRestClientAutoConfiguration.class, ElasticsearchClientAutoConfiguration.class})
    @EntityScan(basePackageClasses = Board.class)
    @EnableJpaRepositories(basePackageClasses = BoardRepository.class)
    @ComponentScan(basePackageClasses = ElasticsearchSearchAdapter.class)
    @Import({BoardService.class, BoardQueryRepositoryImpl.class, EmbeddingConfig.class, ChatConfig.class,
            ContextBuilder.class, RetrievalService.class})
    static class Config {
    }

    private static final Path RESULT = Path.of("build/retrieval-live/result.txt");

    @DynamicPropertySource
    static void localServers(DynamicPropertyRegistry registry) {
        String url = env("DB_URL", "jdbc:postgresql://localhost:5432/policychat");
        // 모든 DB 세션을 읽기 전용으로 만든다
        String readOnlyUrl = url + (url.contains("?") ? "&" : "?")
                + "options=-c%20default_transaction_read_only%3Don";
        registry.add("spring.datasource.url", () -> readOnlyUrl);
        registry.add("spring.datasource.username", () -> env("DB_USERNAME", ""));
        registry.add("spring.datasource.password", () -> env("DB_PASSWORD", ""));
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "none");
        registry.add("spring.elasticsearch.uris", () -> env("ES_URIS", "http://localhost:9200"));
        registry.add("easy-policy.ai.embedding.base-url",
                () -> env("OLLAMA_EMBEDDING_URL", "http://localhost:11434"));
    }

    @Autowired
    ApplicationContext context;

    @Autowired
    DataSource dataSource;

    @Autowired
    RetrievalService retrievalService;

    @Test
    void 실제_데이터에서_질문의_근거를_찾는다() throws IOException {
        assertThat(context.getBeanDefinitionNames())
                .noneMatch(name -> name.toLowerCase().contains("flyway") || name.endsWith("Worker")
                        || name.endsWith("Scheduler"));
        assertThat(context.getBeanNamesForType(ScheduledAnnotationBeanPostProcessor.class)).isEmpty();
        assertThat(new JdbcTemplate(dataSource).queryForObject("show transaction_read_only", String.class))
                .isEqualTo("on");

        List<String> questions = Files.readAllLines(Path.of(System.getenv("RETRIEVAL_LIVE_QUESTIONS")),
                        StandardCharsets.UTF_8).stream()
                .map(line -> line.replace("\uFEFF", "").strip())
                .filter(line -> !line.isEmpty())
                .toList();
        List<String> lines = new ArrayList<>();
        for (String question : questions) {
            write(lines, question, retrievalService.retrieve(question));
        }
        Files.createDirectories(RESULT.getParent());
        Files.write(RESULT, lines, StandardCharsets.UTF_8);
    }

    private static void write(List<String> lines, String question, RetrievedContext result) {
        lines.add("질문: " + question);
        lines.add("kNN 1위 점수: " + result.topVectorScore());
        int rank = 0;
        for (ContextChunk context : result.chunks()) {
            ChunkDocument chunk = context.chunk();
            lines.add(context.core()
                    ? "  %d위 | %s | %s | %s | %s".formatted(++rank, chunk.title(),
                            chunk.clauseNo() == null ? "-" : chunk.clauseNo(), source(chunk), context.vectorScore())
                    : "  관련 | %s | %s".formatted(chunk.title(), source(chunk)));
        }
        lines.add("");
    }

    private static String source(ChunkDocument chunk) {
        String pages = chunk.sourceAnchor().stream()
                .filter(anchor -> anchor.pageStart() != null)
                .map(anchor -> anchor.pageStart().equals(anchor.pageEnd()) || anchor.pageEnd() == null
                        ? anchor.pageStart() + "쪽" : anchor.pageStart() + "-" + anchor.pageEnd() + "쪽")
                .collect(Collectors.joining(", "));
        if (!pages.isEmpty()) {
            return pages;
        }
        return chunk.sourceAnchor().stream().anyMatch(anchor -> "PDF".equals(anchor.sourceKind()))
                ? "PDF(쪽 없음)" : "직접 작성";
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
