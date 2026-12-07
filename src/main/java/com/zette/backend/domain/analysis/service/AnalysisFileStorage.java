package com.zette.backend.domain.analysis.service;

import com.zette.backend.domain.analysis.config.AnalysisProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * 업로드 원본을 분석이 끝날 때까지만 보관한다.
 * 경로는 DB에 저장하지 않고 작업 ID로 찾으며, 사용자 파일명은 경로에 쓰지 않는다.
 */
@Component
public class AnalysisFileStorage {

    private static final Logger log = LoggerFactory.getLogger(AnalysisFileStorage.class);

    private final Path directory;

    public AnalysisFileStorage(AnalysisProperties properties) {
        this.directory = properties.tempDir().toAbsolutePath();
        try {
            Files.createDirectories(directory);
            if (directory.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("분석 임시 폴더를 준비할 수 없습니다.", exception);
        }
    }

    public void save(long jobId, MultipartFile file) {
        try {
            file.transferTo(pathOf(jobId));
        } catch (IOException exception) {
            delete(jobId);
            throw new UncheckedIOException("업로드 파일을 임시 저장할 수 없습니다.", exception);
        }
    }

    public Path pathOf(long jobId) {
        return directory.resolve("job-" + jobId);
    }

    public void delete(long jobId) {
        deleteQuietly(pathOf(jobId));
    }

    /** 서버가 갑자기 종료되는 등으로 남은 파일을 지운다. */
    public void deleteOlderThan(Instant threshold) {
        List<Path> files;
        try (Stream<Path> stream = Files.list(directory)) {
            files = stream.filter(path -> path.getFileName().toString().startsWith("job-")).toList();
        } catch (IOException exception) {
            log.warn("분석 임시 폴더를 조회하지 못했습니다. error={}", exception.getClass().getSimpleName());
            return;
        }
        for (Path file : files) {
            try {
                if (Files.getLastModifiedTime(file).toInstant().isBefore(threshold)) {
                    deleteQuietly(file);
                }
            } catch (IOException exception) {
                // 그 사이 분석이 끝나 이미 지워진 파일이다.
                log.debug("임시 파일을 확인하지 못했습니다. file={}", file.getFileName());
            }
        }
    }

    private void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException exception) {
            log.warn("임시 파일을 삭제하지 못했습니다. file={} error={}",
                    file.getFileName(), exception.getClass().getSimpleName());
        }
    }
}
