package com.onlineshop.service;

import com.onlineshop.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class AfterSaleImageService {
    public static final String URL_PREFIX = "/api/after-sale/image/";
    private static final Pattern FILENAME = Pattern.compile("[0-9a-f]{32}\\.(?:jpg|png)");

    private final ProductImageService uploads;

    public String store(Long customerId, MultipartFile file) {
        return prefix(customerId) + ProductImageService.store(file, directory(customerId));
    }

    public boolean isStored(Long customerId, String url) {
        String prefix = prefix(customerId);
        if (url == null || !url.startsWith(prefix)) {
            return false;
        }
        String filename = url.substring(prefix.length());
        return FILENAME.matcher(filename).matches() && Files.isRegularFile(directory(customerId).resolve(filename));
    }

    public Resource load(Long customerId, String filename) {
        if (!isStored(customerId, prefix(customerId) + filename)) {
            throw new BizException(404, "售后图片不存在");
        }
        return new FileSystemResource(directory(customerId).resolve(filename));
    }

    private String prefix(Long customerId) {
        return URL_PREFIX + customerId + "/";
    }

    private Path directory(Long customerId) {
        return uploads.directory().resolve("after-sale").resolve(customerId.toString());
    }
}
