package com.onlineshop.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.onlineshop.entity.AgentCart;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AgentCartMapper extends BaseMapper<AgentCart> {

    default AgentCart selectByPublicId(String publicId) {
        return selectOne(Wrappers.<AgentCart>lambdaQuery().eq(AgentCart::getPublicId, publicId));
    }

    default AgentCart selectByPublicIdForUpdate(String publicId) {
        return selectOne(Wrappers.<AgentCart>lambdaQuery()
                .eq(AgentCart::getPublicId, publicId).last("FOR UPDATE"));
    }
}
