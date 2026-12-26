plugins {
    java
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "com.easypolicy"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

val springAiVersion = "2.1.0"
val springdocVersion = "3.2.1"
val querydslVersion = "7.8.2"
// querydsl-apt는 7.8.x 패치 버전이 없다
val querydslAptVersion = "7.8"

dependencyManagement {
    imports {
        mavenBom("org.springframework.ai:spring-ai-bom:$springAiVersion")
    }
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    // 클라이언트 버전은 Spring Boot가 정한다. ES 서버(docker/elasticsearch)도 같은 버전을 쓴다
    implementation("org.springframework.boot:spring-boot-starter-elasticsearch")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("io.github.openfeign.querydsl:querydsl-jpa:$querydslVersion")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:$springdocVersion")
    // starter를 쓰지 않는다. 임베딩과 답변 생성의 endpoint가 달라 Bean을 직접 등록한다
    implementation("org.springframework.ai:spring-ai-ollama")
    // Tabula 1.0.5가 PDFBox 2.x에 의존해 2.x의 마지막 버전으로 맞춘다. slf4j-simple은 Spring Boot의 로그 설정과 충돌한다
    implementation("org.apache.pdfbox:pdfbox:2.0.37")
    implementation("technology.tabula:tabula:1.0.5") {
        exclude(group = "org.slf4j", module = "slf4j-simple")
    }
    runtimeOnly("org.postgresql:postgresql")

    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")
    annotationProcessor("io.github.openfeign.querydsl:querydsl-apt:$querydslAptVersion:jpa")
    annotationProcessor("jakarta.persistence:jakarta.persistence-api")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.testcontainers:testcontainers-elasticsearch")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}

tasks.withType<Test> {
    useJUnitPlatform()
}
