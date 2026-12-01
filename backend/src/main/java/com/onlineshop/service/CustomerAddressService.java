package com.onlineshop.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.onlineshop.common.BizException;
import com.onlineshop.dto.AddressRequest;
import com.onlineshop.entity.CustomerAddress;
import com.onlineshop.mapper.CustomerAddressMapper;
import com.onlineshop.mapper.CustomerMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CustomerAddressService {
    private final CustomerAddressMapper addresses;
    private final CustomerMapper customers;

    public List<CustomerAddress> list(Long customerId) {
        return addresses.selectList(Wrappers.<CustomerAddress>lambdaQuery()
                .eq(CustomerAddress::getCustomerId, customerId)
                .orderByDesc(CustomerAddress::getIsDefault).orderByDesc(CustomerAddress::getId));
    }

    @Transactional
    public CustomerAddress add(Long customerId, AddressRequest request) {
        lockCustomer(customerId);
        CustomerAddress address = new CustomerAddress();
        address.setCustomerId(customerId);
        address.setCreateTime(LocalDateTime.now());
        address.setIsDefault(list(customerId).isEmpty() || Boolean.TRUE.equals(request.isDefault()));
        if (address.getIsDefault()) {
            clearDefault(customerId);
        }
        apply(address, request);
        addresses.insert(address);
        return address;
    }

    @Transactional
    public CustomerAddress edit(Long customerId, Long id, AddressRequest request) {
        lockCustomer(customerId);
        CustomerAddress address = owned(customerId, id);
        if (Boolean.TRUE.equals(request.isDefault()) && !address.getIsDefault()) {
            clearDefault(customerId);
            address.setIsDefault(true);
        } else if (Boolean.FALSE.equals(request.isDefault()) && address.getIsDefault()) {
            // If there is a replacement, allow the current default to be unchecked.
            list(customerId).stream().filter(candidate -> !candidate.getId().equals(id))
                    .findFirst().ifPresent(replacement -> {
                        markDefault(replacement);
                        address.setIsDefault(false);
                    });
        }
        apply(address, request);
        addresses.updateById(address);
        return address;
    }

    @Transactional
    public void delete(Long customerId, Long id) {
        lockCustomer(customerId);
        CustomerAddress address = owned(customerId, id);
        addresses.deleteById(id);
        if (address.getIsDefault()) {
            list(customerId).stream().findFirst().ifPresent(this::markDefault);
        }
    }

    @Transactional
    public void setDefault(Long customerId, Long id) {
        lockCustomer(customerId);
        CustomerAddress address = owned(customerId, id);
        if (!address.getIsDefault()) {
            clearDefault(customerId);
            markDefault(address);
        }
    }

    CustomerAddress forOrder(Long customerId, Long addressId) {
        if (addressId != null) {
            return owned(customerId, addressId);
        }
        CustomerAddress address = addresses.selectOne(Wrappers.<CustomerAddress>lambdaQuery()
                .eq(CustomerAddress::getCustomerId, customerId).eq(CustomerAddress::getIsDefault, true));
        if (address == null) {
            throw new BizException("请先添加收货地址");
        }
        return address;
    }

    private void lockCustomer(Long customerId) {
        if (customers.selectByIdForUpdate(customerId) == null) {
            throw new BizException(404, "客户不存在");
        }
    }

    private CustomerAddress owned(Long customerId, Long id) {
        CustomerAddress address = addresses.selectById(id);
        if (address == null || !customerId.equals(address.getCustomerId())) {
            throw new BizException(404, "收货地址不存在");
        }
        return address;
    }

    private void clearDefault(Long customerId) {
        addresses.update(null, Wrappers.<CustomerAddress>lambdaUpdate()
                .eq(CustomerAddress::getCustomerId, customerId)
                .eq(CustomerAddress::getIsDefault, true)
                .set(CustomerAddress::getIsDefault, false)
                .set(CustomerAddress::getUpdateTime, LocalDateTime.now()));
    }

    private void markDefault(CustomerAddress address) {
        address.setIsDefault(true);
        address.setUpdateTime(LocalDateTime.now());
        addresses.updateById(address);
    }

    private void apply(CustomerAddress address, AddressRequest request) {
        address.setReceiverName(request.receiverName().trim());
        address.setPhone(request.phone().trim());
        address.setRegion(request.region().trim());
        address.setDetail(request.detail().trim());
        address.setUpdateTime(LocalDateTime.now());
    }
}
