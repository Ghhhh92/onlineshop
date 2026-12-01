package com.onlineshop.controller;

import com.onlineshop.auth.CustomerSession;
import com.onlineshop.auth.RequireCustomerLogin;
import com.onlineshop.common.Result;
import com.onlineshop.dto.AfterSaleInfo;
import com.onlineshop.dto.AfterSaleRequest;
import com.onlineshop.dto.ImageUploadResult;
import com.onlineshop.dto.PageResult;
import com.onlineshop.enums.AfterSaleStatus;
import com.onlineshop.service.AfterSaleService;
import com.onlineshop.service.AfterSaleImageService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/customer/after-sale")
@RequireCustomerLogin
@RequiredArgsConstructor
public class CustomerAfterSaleController {
    private final AfterSaleService afterSales;
    private final AfterSaleImageService images;

    @PostMapping(value = "/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<ImageUploadResult> image(@RequestParam("file") MultipartFile file, HttpSession session) {
        return Result.success(new ImageUploadResult(images.store(CustomerSession.currentCustomerId(session), file)));
    }

    @PostMapping
    public Result<AfterSaleInfo> submit(@Valid @RequestBody AfterSaleRequest request, HttpSession session) {
        return Result.success(afterSales.submit(CustomerSession.currentCustomerId(session), request));
    }

    @GetMapping("/list")
    public Result<PageResult<AfterSaleInfo>> list(@RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "10") int size,
                                                @RequestParam(required = false) AfterSaleStatus status,
                                                HttpSession session) {
        return Result.success(afterSales.list(CustomerSession.currentCustomerId(session), page, size, status));
    }

    @GetMapping("/{id}")
    public Result<AfterSaleInfo> detail(@PathVariable Long id, HttpSession session) {
        return Result.success(afterSales.detail(CustomerSession.currentCustomerId(session), id));
    }
}
