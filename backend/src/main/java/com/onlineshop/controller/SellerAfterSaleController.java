package com.onlineshop.controller;

import com.onlineshop.auth.RequireLogin;
import com.onlineshop.common.Result;
import com.onlineshop.dto.AfterSaleInfo;
import com.onlineshop.dto.AfterSaleResultRequest;
import com.onlineshop.dto.PageResult;
import com.onlineshop.enums.AfterSaleStatus;
import com.onlineshop.service.AfterSaleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/seller/after-sale")
@RequireLogin
@RequiredArgsConstructor
public class SellerAfterSaleController {
    private final AfterSaleService afterSales;

    @GetMapping("/list")
    public Result<PageResult<AfterSaleInfo>> list(@RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "10") int size,
                                                @RequestParam(required = false) AfterSaleStatus status) {
        return Result.success(afterSales.list(null, page, size, status));
    }

    @GetMapping("/{id}")
    public Result<AfterSaleInfo> detail(@PathVariable Long id) {
        return Result.success(afterSales.detail(null, id));
    }

    @PostMapping("/{id}/result")
    public Result<AfterSaleInfo> finish(@PathVariable Long id, @Valid @RequestBody AfterSaleResultRequest request) {
        return Result.success(afterSales.finish(id, request));
    }
}
