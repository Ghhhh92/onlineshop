package com.onlineshop.controller;

import com.onlineshop.auth.CustomerSession;
import com.onlineshop.auth.RequireCustomerLogin;
import com.onlineshop.common.Result;
import com.onlineshop.dto.AddressRequest;
import com.onlineshop.entity.CustomerAddress;
import com.onlineshop.service.CustomerAddressService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/customer/address")
@RequireCustomerLogin
@RequiredArgsConstructor
public class CustomerAddressController {
    private final CustomerAddressService addresses;

    @GetMapping("/list")
    public Result<List<CustomerAddress>> list(HttpSession session) {
        return Result.success(addresses.list(CustomerSession.currentCustomerId(session)));
    }

    @PostMapping
    public Result<CustomerAddress> add(@Valid @RequestBody AddressRequest request, HttpSession session) {
        return Result.success(addresses.add(CustomerSession.currentCustomerId(session), request));
    }

    @PutMapping("/{id}")
    public Result<CustomerAddress> edit(@PathVariable Long id, @Valid @RequestBody AddressRequest request,
                                        HttpSession session) {
        return Result.success(addresses.edit(CustomerSession.currentCustomerId(session), id, request));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id, HttpSession session) {
        addresses.delete(CustomerSession.currentCustomerId(session), id);
        return Result.success();
    }

    @PostMapping("/{id}/default")
    public Result<Void> setDefault(@PathVariable Long id, HttpSession session) {
        addresses.setDefault(CustomerSession.currentCustomerId(session), id);
        return Result.success();
    }
}
