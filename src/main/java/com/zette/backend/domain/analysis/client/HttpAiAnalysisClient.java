package com.zette.backend.domain.analysis.client;

import com.zette.backend.domain.analysis.client.dto.AiAnalysisRequest;
import com.zette.backend.domain.analysis.client.dto.AiAnalysisResponse;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI 분석 서버({@code POST /api/v1/analyze})를 호출한다. {@code zette.ai.mode=http}일 때만 쓴다.
 *
 * <ul>
 *   <li>요청: multipart의 {@code file}(원본 파일명) + {@code metadata}(JSON 문자열)
 *   <li>응답 대기: 작업 마감까지 남은 시간. 마감이 지났으면 호출하지 않는다. 본문을 다 받는 시간까지 포함한다.
 *   <li>HTTP 200: 성공·실패 JSON 모두 그대로 돌려준다 ({@code status}로 구분).
 *   <li>HTTP 400이고 본문 {@code code}가 {@code REQUEST_REJECTED}: 파일 형식 불일치 등
 *       → {@link AiIntegrationErrorCode#REQUEST_REJECTED}
 *   <li>그 밖의 상태(코드가 다르거나 읽을 수 없는 400 포함)·연결 실패: {@link AiIntegrationErrorCode#CALL_FAILED}
 * </ul>
 *
 * <p>로그에는 HTTP 상태와 오류 종류만 남긴다. 응답 본문에는 원문이 섞일 수 있다.
 */
@ConditionalOnProperty(name = "zette.ai.mode", havingValue = "http")
@Component
public class HttpAiAnalysisClient implements AiAnalysisClient {

    private static final Logger log = LoggerFactory.getLogger(HttpAiAnalysisClient.class);
    private static final String ANALYZE_PATH = "/api/v1/analyze";
    private static final String CRLF = "\r\n";
    private static final String REQUEST_REJECTED_CODE = "REQUEST_REJECTED";
    private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(5);

    private final HttpClient httpClient;
    private final URI analyzeUri;
    private final JsonMapper jsonMapper;

    public HttpAiAnalysisClient(AiClientProperties properties, JsonMapper jsonMapper) {
        if (properties.baseUrl() == null) {
            throw new IllegalStateException("zette.ai.mode=http이면 zette.ai.base-url이 필요합니다.");
        }
        Duration connectTimeout = properties.connectTimeout() == null
                ? DEFAULT_CONNECT_TIMEOUT
                : properties.connectTimeout();
        this.httpClient = HttpClient.newBuilder()
                // uvicorn은 HTTP/2 업그레이드를 받지 않는다.
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(connectTimeout)
                .build();
        this.analyzeUri = properties.baseUrl().resolve(ANALYZE_PATH);
        this.jsonMapper = jsonMapper;
    }

    @Override
    public AiAnalysisResponse analyze(AiAnalysisRequest request, Path file) {
        Instant deadline = request.deadlineAt().toInstant();
        remainingUntil(deadline);

        // 파일을 먼저 읽고 남은 시간을 다시 계산한다. 읽는 동안 마감이 지나면 AI 호출을 시작하지 않는다.
        String boundary = "zette-" + UUID.randomUUID();
        BodyPublisher body = multipartBody(boundary, request, file);
        HttpRequest httpRequest = HttpRequest.newBuilder(analyzeUri)
                .timeout(remainingUntil(deadline))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Accept", "application/json")
                .POST(body)
                .build();

        HttpResponse<byte[]> response = send(httpRequest, deadline);
        int status = response.statusCode();
        if (status == 200) {
            return readResponse(response.body());
        }
        String code = status == 400 ? errorCode(response.body()) : null;
        log.warn("AI 서버 오류 응답. jobId={} attemptId={} status={} code={}",
                request.analysisJobId(), request.attemptId(), status, code);
        throw new AiIntegrationException(REQUEST_REJECTED_CODE.equals(code)
                ? AiIntegrationErrorCode.REQUEST_REJECTED
                : AiIntegrationErrorCode.CALL_FAILED);
    }

    /** 오류 응답 {@code { code, message }}의 {@code code}. {@code message}는 원문이 섞일 수 있어 읽지 않는다. */
    private String errorCode(byte[] body) {
        try {
            JsonNode code = jsonMapper.readTree(body).get("code");
            return code != null && code.isString() ? code.asString() : null;
        } catch (JacksonException exception) {
            return null;
        }
    }

    /**
     * 요청의 {@code timeout}은 응답 헤더가 올 때까지만 적용된다. 헤더 뒤에 본문이 늦게 오거나 멈춰도 마감에 끝나도록
     * 응답 전체를 마감까지만 기다리고, 넘으면 요청을 취소한다. (동시 실행 수가 작아 스레드가 묶이면 뒤 작업이 모두 밀린다.)
     */
    private HttpResponse<byte[]> send(HttpRequest httpRequest, Instant deadline) {
        CompletableFuture<HttpResponse<byte[]>> future = httpClient.sendAsync(httpRequest, BodyHandlers.ofByteArray());
        try {
            return future.get(remainingUntil(deadline).toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException exception) {
            future.cancel(true);
            throw new AiIntegrationException(AiIntegrationErrorCode.CALL_TIMEOUT);
        } catch (InterruptedException exception) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new AiIntegrationException(AiIntegrationErrorCode.CALL_INTERRUPTED);
        } catch (ExecutionException exception) {
            if (exception.getCause() instanceof HttpTimeoutException) {
                throw new AiIntegrationException(AiIntegrationErrorCode.CALL_TIMEOUT);
            }
            log.warn("AI 서버 호출 실패. error={}", exception.getCause() == null
                    ? exception.getClass().getName()
                    : exception.getCause().getClass().getName());
            throw new AiIntegrationException(AiIntegrationErrorCode.CALL_FAILED);
        } catch (AiIntegrationException exception) {
            future.cancel(true);
            throw exception;
        }
    }

    /** 마감까지 남은 시간. 이미 지났으면 {@code CALL_TIMEOUT}. */
    private static Duration remainingUntil(Instant deadline) {
        Duration remaining = Duration.between(Instant.now(), deadline);
        if (remaining.isNegative() || remaining.isZero()) {
            throw new AiIntegrationException(AiIntegrationErrorCode.CALL_TIMEOUT);
        }
        return remaining;
    }

    private AiAnalysisResponse readResponse(byte[] body) {
        try {
            return jsonMapper.readValue(body, AiAnalysisResponse.class);
        } catch (JacksonException exception) {
            throw new AiIntegrationException(AiIntegrationErrorCode.INVALID_RESPONSE);
        }
    }

    private BodyPublisher multipartBody(String boundary, AiAnalysisRequest request, Path file) {
        String metadata = jsonMapper.writeValueAsString(request);
        String metadataPart = "--" + boundary + CRLF
                + "Content-Disposition: form-data; name=\"metadata\"" + CRLF
                + "Content-Type: application/json; charset=UTF-8" + CRLF
                + CRLF
                + metadata + CRLF;
        // 원본 파일명(한글 포함)을 UTF-8 그대로 보낸다. 브라우저와 같은 방식이며 AI 서버(Starlette)가 UTF-8로 읽는다.
        String fileHeader = "--" + boundary + CRLF
                + "Content-Disposition: form-data; name=\"file\"; filename=\"" + quote(request.fileName()) + "\"" + CRLF
                + "Content-Type: application/octet-stream" + CRLF
                + CRLF;
        String closing = CRLF + "--" + boundary + "--" + CRLF;
        return BodyPublishers.concat(
                BodyPublishers.ofString(metadataPart, StandardCharsets.UTF_8),
                BodyPublishers.ofString(fileHeader, StandardCharsets.UTF_8),
                BodyPublishers.ofByteArray(readFile(request, file)),
                BodyPublishers.ofString(closing, StandardCharsets.UTF_8));
    }

    /**
     * 파일을 보내기 전에 모두 읽는다. {@code BodyPublishers.ofFile}은 전송하면서 파일을 열어 두는데, 다 보내기 전에
     * 마감·중단으로 요청을 취소하면 JDK가 파일을 바로 닫지 않는다. 그러면 Windows에서는 분석 후 임시 파일을 지우지
     * 못한다. 업로드는 최대 25MB이고 동시 실행 수가 작아 메모리에 읽어도 된다.
     */
    private static byte[] readFile(AiAnalysisRequest request, Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (NoSuchFileException exception) {
            log.warn("AI에 보낼 임시 파일이 없습니다. jobId={}", request.analysisJobId());
            throw new AiIntegrationException(AiIntegrationErrorCode.CALL_FAILED);
        } catch (IOException exception) {
            log.warn("AI에 보낼 임시 파일을 읽지 못했습니다. jobId={} error={}",
                    request.analysisJobId(), exception.getClass().getSimpleName());
            throw new AiIntegrationException(AiIntegrationErrorCode.CALL_FAILED);
        }
    }

    /** 헤더가 깨지지 않게 따옴표·역슬래시는 이스케이프하고 줄바꿈은 지운다. */
    static String quote(String fileName) {
        return fileName.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "")
                .replace("\n", "");
    }
}
