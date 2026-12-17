package com.hotel.integration.oss.support;

import com.hotel.common.exception.BizException;
import com.hotel.integration.oss.FileStorage;
import com.hotel.integration.oss.StorageProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * 把文件写到 hotel.storage.local-dir，返回 /files/{日期}/{文件名}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LocalFileStorage implements FileStorage {

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private final StorageProperties properties;

    @PostConstruct
    public void init() {
        try {
            Files.createDirectories(root());
        } catch (IOException e) {
            throw new BizException("文件目录创建失败");
        }
    }

    @Override
    public String save(byte[] content, String originalFilename) {
        if (content == null || content.length == 0) {
            throw new BizException("文件内容为空");
        }
        String stored = LocalDate.now().format(DAY) + "/" + UUID.randomUUID().toString().replace("-", "")
                + "_" + safeName(originalFilename);
        Path target = root().resolve(stored).normalize();
        if (!target.startsWith(root())) {
            throw new BizException("文件名不合法");
        }
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException e) {
            log.warn("save file failed: {}", e.getMessage());
            throw new BizException("文件保存失败");
        }
        return "/files/" + stored;
    }

    public Path root() {
        String dir = StringUtils.hasText(properties.getLocalDir()) ? properties.getLocalDir() : "./uploads";
        return Paths.get(dir).toAbsolutePath().normalize();
    }

    private String safeName(String originalFilename) {
        String name = "file.bin";
        if (StringUtils.hasText(originalFilename)) {
            name = Paths.get(originalFilename).getFileName().toString();
        }
        name = name.replaceAll("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]", "_");
        if (!StringUtils.hasText(name) || ".".equals(name) || "..".equals(name)) {
            return "file.bin";
        }
        return name;
    }
}
