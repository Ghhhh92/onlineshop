package com.onlineshop.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.onlineshop.entity.AgentCheckoutSession;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AgentCheckoutSessionMapper extends BaseMapper<AgentCheckoutSession> {

    default AgentCheckoutSession selectByPublicId(String publicId) {
        return selectOne(Wrappers.<AgentCheckoutSession>lambdaQuery()
                .eq(AgentCheckoutSession::getPublicId, publicId));
    }

    default AgentCheckoutSession selectByPublicIdForUpdate(String publicId) {
        return selectOne(Wrappers.<AgentCheckoutSession>lambdaQuery()
                .eq(AgentCheckoutSession::getPublicId, publicId).last("FOR UPDATE"));
    }
}
