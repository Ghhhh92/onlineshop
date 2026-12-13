package com.onlineshop.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.onlineshop.entity.AgentIdempotency;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AgentIdempotencyMapper extends BaseMapper<AgentIdempotency> {

    default AgentIdempotency selectByKey(String key) {
        return selectOne(Wrappers.<AgentIdempotency>lambdaQuery()
                .eq(AgentIdempotency::getIdemKey, key));
    }
}
