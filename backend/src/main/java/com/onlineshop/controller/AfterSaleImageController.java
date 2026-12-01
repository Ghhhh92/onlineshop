package com.onlineshop.controller;

import com.onlineshop.auth.CustomerLoginInterceptor;
import com.onlineshop.auth.CustomerSession;
import com.onlineshop.auth.LoginInterceptor;
import com.onlineshop.auth.SellerSession;
import com.onlineshop.common.BizException;
import com.onlineshop.service.AfterSaleImageService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AfterSaleImageController {
    private final AfterSaleImageService images;
    private final CustomerLoginInterceptor customerLogin;
    private final LoginInterceptor sellerLogin;

    @GetMapping(AfterSaleImageService.URL_PREFIX + "{customerId}/{filename}")
    public ResponseEntity<Resource> image(@PathVariable Long customerId, @PathVariable String filename,
                                           HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (customerId.equals(CustomerSession.currentCustomerId(session))) {
            customerLogin.requireCustomer(session);
        } else if (SellerSession.currentSellerId(session) != null) {
            sellerLogin.requireSeller(session);
        } else if (CustomerSession.currentCustomerId(session) == null) {
            throw new BizException(401, "请先登录");
        } else {
            throw new BizException(404, "售后图片不存在");
        }

        Resource image = images.load(customerId, filename);
        MediaType type = filename.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(type).body(image);
    }
}
