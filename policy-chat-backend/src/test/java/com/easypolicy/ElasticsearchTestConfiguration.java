package com.easypolicy;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.utility.DockerImageName;

/** 로컬 실행과 같은 Dockerfile(ES + Nori)로 띄우는 Basic 라이선스 ES. */
@TestConfiguration(proxyBeanMethods = false)
public class ElasticsearchTestConfiguration {

    @Bean
    @ServiceConnection
    ElasticsearchContainer elasticsearchContainer() {
        // 이미지를 지우지 않아야 다음 실행에서 캐시를 써 Nori를 다시 내려받지 않는다
        String image = new ImageFromDockerfile("policy-chat-elasticsearch-test", false)
                .withFileFromPath("Dockerfile", Path.of("../docker/elasticsearch/Dockerfile"))
                .get();
        return new ElasticsearchContainer(DockerImageName.parse(image)
                .asCompatibleSubstituteFor("docker.elastic.co/elasticsearch/elasticsearch"))
                .withEnv("xpack.license.self_generated.type", "basic")
                .withEnv("xpack.security.enabled", "false")
                .withEnv("ES_JAVA_OPTS", "-Xms512m -Xmx512m")
                // 부하가 없어도 시작에 40초 넘게 걸려 기본 대기 60초로는 모자란다
                .withStartupTimeout(Duration.ofMinutes(3));
    }
}
