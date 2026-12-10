package com.zette.backend.domain.analysis.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisRequest;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** JDK 내장 HTTP 서버를 가짜 AI 서버로 띄워 실제 HTTP로 확인한다. */
class HttpAiAnalysisClientTest {

    private static final ZoneOffset KST = ZoneOffset.ofHours(9);

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final AtomicReference<String> receivedContentType = new AtomicReference<>();
    private final AtomicReference<byte[]> receivedBody = new AtomicReference<>();
    private final AtomicInteger callCount = new AtomicInteger();

    @TempDir
    Path tempDir;

    private HttpServer server;
    private ExecutorService serverThreads;
    private Path file;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // 느린 응답을 흉내 내는 핸들러가 서버를 막지 않고, 테스트가 끝나면 바로 멈추게 한다.
        serverThreads = Executors.newCachedThreadPool();
        server.setExecutor(serverThreads);
        server.start();
        file = Files.write(tempDir.resolve("upload.bin"), "%PDF-1.7 test".getBytes(StandardCharsets.UTF_8));
    }

    @AfterEach
    void tearDown() {
        serverThreads.shutdownNow();
        server.stop(0);
    }

    @Test
    void sendsFileAndMetadataAsMultipart() throws IOException {
        respond(200, successJson(), Duration.ZERO);

        AiAnalysisResponse response = client().analyze(request("청년 \"월세\" 공고.pdf", Duration.ofMinutes(3)), file);

        assertThat(response.isSuccess()).isTrue();
        assertThat(response.analysisResult().fields()).hasSize(6);
        assertThat(response.documentTitle()).isEqualTo("2026년 청년 월세 지원사업 참여자 모집 공고");

        String body = new String(receivedBody.get(), StandardCharsets.UTF_8);
        String boundary = receivedContentType.get().replaceFirst("^multipart/form-data; boundary=", "");
        assertThat(receivedContentType.get()).startsWith("multipart/form-data; boundary=");
        assertThat(body)
                .contains("Content-Disposition: form-data; name=\"file\"; filename=\"청년 \\\"월세\\\" 공고.pdf\"")
                .contains("%PDF-1.7 test")
                .endsWith("--" + boundary + "--\r\n");

        String metadataPart = body.substring(
                body.indexOf("name=\"metadata\""), body.indexOf("--" + boundary, body.indexOf("name=\"metadata\"")));
        JsonNode metadata = jsonMapper.readTree(metadataPart.substring(metadataPart.indexOf('{')).trim());
        assertThat(metadata.get("analysis_job_id").asString()).isEqualTo("123");
        assertThat(metadata.get("attempt_id").asString()).isEqualTo("456");
        assertThat(metadata.get("result_schema_version").asString()).isEqualTo("1.0.0");
        assertThat(metadata.get("language").asString()).isEqualTo("ko");
        assertThat(metadata.get("timezone").asString()).isEqualTo("Asia/Seoul");
        assertThat(OffsetDateTime.parse(metadata.get("deadline_at").asString()).getOffset()).isEqualTo(KST);
        assertThat(metadata.has("file_name")).isFalse();
    }

    @Test
    void failureJsonIsReturnedAsIs() {
        respond(200, """
                {"result_schema_version": "1.0.0", "status": "failure",
                 "request_context": {"analysis_job_id": "123", "attempt_id": "456"},
                 "error": {"category": "parsing", "code": "PARSING_FAILED", "message": "원문",
                           "retryable": false, "requires_reupload": true, "failed_stage": "parsing"}}
                """, Duration.ZERO);

        AiAnalysisResponse response = client().analyze(request("a.pdf", Duration.ofMinutes(3)), file);

        assertThat(response.isFailure()).isTrue();
        assertThat(response.error().code()).isEqualTo("PARSING_FAILED");
    }

    @Test
    void badRequestIsRejected() {
        respond(400, "{\"code\": \"REQUEST_REJECTED\", \"message\": \"파일 형식\"}", Duration.ZERO);

        assertIntegrationError(AiIntegrationErrorCode.REQUEST_REJECTED);
    }

    /** 400이어도 REQUEST_REJECTED가 아니면 파일 문제로 보지 않는다. (다른 파일로 업로드 안내를 하지 않음) */
    @Test
    void badRequestWithOtherCodeIsCallFailure() {
        respond(400, "{\"code\": \"INVALID_METADATA\", \"message\": \"metadata\"}", Duration.ZERO);

        assertIntegrationError(AiIntegrationErrorCode.CALL_FAILED);
    }

    @Test
    void unreadableBadRequestIsCallFailure() {
        respond(400, "<html>Bad Request</html>", Duration.ZERO);

        assertIntegrationError(AiIntegrationErrorCode.CALL_FAILED);
    }

    @Test
    void serverErrorIsCallFailure() {
        respond(500, "{\"code\": \"INTERNAL_ERROR\", \"message\": \"오류\"}", Duration.ZERO);

        assertIntegrationError(AiIntegrationErrorCode.CALL_FAILED);
    }

    @Test
    void nonJsonResponseIsInvalid() {
        respond(200, "<html>bad gateway</html>", Duration.ZERO);

        assertIntegrationError(AiIntegrationErrorCode.INVALID_RESPONSE);
    }

    @Test
    void waitsOnlyUntilDeadline() {
        respond(200, successJson(), Duration.ofSeconds(5));

        long started = System.nanoTime();
        assertThatThrownBy(() -> client().analyze(request("a.pdf", Duration.ofMillis(500)), file))
                .isInstanceOfSatisfying(AiIntegrationException.class,
                        exception -> assertThat(exception.errorCode()).isEqualTo(AiIntegrationErrorCode.CALL_TIMEOUT));
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3));
    }

    /** 헤더는 바로 오고 본문이 늦게 와도 마감에 끝난다. (요청 timeout은 헤더까지만 적용된다.) */
    @Test
    void slowBodyStopsAtDeadline() {
        server.createContext("/api/v1/analyze", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write("{".getBytes(StandardCharsets.UTF_8));
            exchange.getResponseBody().flush();
            sleep(Duration.ofSeconds(5));
            exchange.close();
        });

        long started = System.nanoTime();
        assertThatThrownBy(() -> client().analyze(request("a.pdf", Duration.ofMillis(500)), file))
                .isInstanceOfSatisfying(AiIntegrationException.class,
                        exception -> assertThat(exception.errorCode()).isEqualTo(AiIntegrationErrorCode.CALL_TIMEOUT));
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3));
    }

    /** 서버 종료 등으로 기다리던 스레드가 중단되면 CALL_INTERRUPTED로 끝나고 중단 표시를 남긴다. */
    @Test
    void interruptedCallIsReported() throws InterruptedException {
        respond(200, successJson(), Duration.ofSeconds(5));
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        AtomicReference<Boolean> interrupted = new AtomicReference<>();
        Thread caller = new Thread(() -> {
            try {
                client().analyze(request("a.pdf", Duration.ofMinutes(3)), file);
            } catch (RuntimeException exception) {
                thrown.set(exception);
            }
            interrupted.set(Thread.currentThread().isInterrupted());
        });

        caller.start();
        while (callCount.get() == 0 && caller.isAlive()) {
            Thread.onSpinWait();
        }
        caller.interrupt();
        caller.join(Duration.ofSeconds(3));

        assertThat(caller.isAlive()).isFalse();
        assertThat(thrown.get()).isInstanceOfSatisfying(AiIntegrationException.class,
                exception -> assertThat(exception.errorCode()).isEqualTo(AiIntegrationErrorCode.CALL_INTERRUPTED));
        assertThat(interrupted.get()).isTrue();
    }

    /** 주소를 잘못 설정한 경우 등. */
    @Test
    void notFoundIsCallFailure() {
        respond(404, "{\"detail\": \"Not Found\"}", Duration.ZERO);

        assertIntegrationError(AiIntegrationErrorCode.CALL_FAILED);
    }

    @Test
    void expiredDeadlineIsNotSent() {
        respond(200, successJson(), Duration.ZERO);

        assertThatThrownBy(() -> client().analyze(request("a.pdf", Duration.ofSeconds(-1)), file))
                .isInstanceOfSatisfying(AiIntegrationException.class,
                        exception -> assertThat(exception.errorCode()).isEqualTo(AiIntegrationErrorCode.CALL_TIMEOUT));
        assertThat(callCount.get()).isZero();
    }

    @Test
    void unreachableServerIsCallFailure() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        HttpAiAnalysisClient client = new HttpAiAnalysisClient(
                new AiClientProperties("http", URI.create("http://127.0.0.1:" + closedPort), Duration.ofSeconds(1)),
                jsonMapper);

        assertThatThrownBy(() -> client.analyze(request("a.pdf", Duration.ofMinutes(3)), file))
                .isInstanceOfSatisfying(AiIntegrationException.class,
                        exception -> assertThat(exception.errorCode()).isEqualTo(AiIntegrationErrorCode.CALL_FAILED));
    }

    @Test
    void missingTempFileIsCallFailure() {
        respond(200, successJson(), Duration.ZERO);

        assertThatThrownBy(() -> client().analyze(request("a.pdf", Duration.ofMinutes(3)), tempDir.resolve("none")))
                .isInstanceOfSatisfying(AiIntegrationException.class,
                        exception -> assertThat(exception.errorCode()).isEqualTo(AiIntegrationErrorCode.CALL_FAILED));
        assertThat(callCount.get()).isZero();
    }

    @Test
    void lineBreaksInFileNameAreRemoved() {
        assertThat(HttpAiAnalysisClient.quote("a\r\nb\\c\".pdf")).isEqualTo("ab\\\\c\\\".pdf");
    }

    /**
     * 파일을 다 보내기 전에 마감으로 끝나도 임시 파일이 열려 있지 않아야 한다. 열려 있으면 Windows에서는 분석 후
     * 임시 파일을 지우지 못한다. Mac·Linux는 열린 파일도 지워지므로 lsof로 열린 파일이 없는지도 확인한다.
     */
    @Test
    void fileIsNotLeftOpenWhenUploadIsCutOff() throws IOException, InterruptedException {
        // 본문을 읽지 않는 서버. 파일이 소켓 버퍼보다 커서 전송이 도중에 멈춘다.
        server.createContext("/api/v1/analyze", exchange -> {
            callCount.incrementAndGet();
            sleep(Duration.ofSeconds(10));
            exchange.close();
        });
        Path largeFile = Files.write(tempDir.resolve("large-upload.bin"), new byte[16 * 1024 * 1024]);

        assertThatThrownBy(() -> client().analyze(request("a.pdf", Duration.ofSeconds(1)), largeFile))
                .isInstanceOfSatisfying(AiIntegrationException.class,
                        exception -> assertThat(exception.errorCode()).isEqualTo(AiIntegrationErrorCode.CALL_TIMEOUT));

        assertThat(openHandleCount(largeFile)).isZero();
        Files.delete(largeFile);
        assertThat(largeFile).doesNotExist();
    }

    /** 이 JVM이 파일을 열고 있는 수. lsof가 없으면(Windows 등) 0으로 보고 삭제 확인에 맡긴다. */
    private static long openHandleCount(Path target) throws InterruptedException {
        try {
            Process process = new ProcessBuilder(
                    "lsof", "-p", String.valueOf(ProcessHandle.current().pid())).redirectErrorStream(true).start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            process.waitFor();
            String name = target.getFileName().toString();
            return output.lines().filter(line -> line.endsWith(name)).count();
        } catch (IOException exception) {
            return 0;
        }
    }

    private void assertIntegrationError(AiIntegrationErrorCode expected) {
        assertThatThrownBy(() -> client().analyze(request("a.pdf", Duration.ofMinutes(3)), file))
                .isInstanceOfSatisfying(AiIntegrationException.class,
                        exception -> assertThat(exception.errorCode()).isEqualTo(expected));
    }

    private HttpAiAnalysisClient client() {
        URI baseUrl = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        return new HttpAiAnalysisClient(new AiClientProperties("http", baseUrl, Duration.ofSeconds(1)), jsonMapper);
    }

    private void respond(int status, String body, Duration delay) {
        server.createContext("/api/v1/analyze", exchange -> {
            callCount.incrementAndGet();
            receivedContentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            try (InputStream input = exchange.getRequestBody()) {
                receivedBody.set(input.readAllBytes());
            }
            sleep(delay);
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            try {
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (IOException ignored) {
                // 클라이언트가 마감으로 먼저 끊은 경우
            } finally {
                exchange.close();
            }
        });
    }

    private static void sleep(Duration delay) {
        try {
            Thread.sleep(delay);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private String successJson() {
        try (InputStream json = new ClassPathResource("mock/ai-analysis-success.json").getInputStream()) {
            return new String(json.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private AiAnalysisRequest request(String fileName, Duration untilDeadline) {
        OffsetDateTime now = OffsetDateTime.now(KST);
        return new AiAnalysisRequest(
                "123", "456", now, "1.0.0", "ko", "Asia/Seoul", now.plus(untilDeadline), fileName);
    }
}
