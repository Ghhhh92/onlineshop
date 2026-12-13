package com.onlineshop.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

/**
 * 本项目自定义的配置项，对应 application.yml 里的 shop.*
 *
 * @param cors          跨域配置
 * @param defaultSeller 初始卖家账号
 * @param upload        上传文件的保存位置
 * @param agent         智能体接口配置
 * @param chat          商家问答模型配置
 * @author 李帆
 * @date 2026-10-11
 */
@ConfigurationProperties(prefix = "shop")
public record ShopProperties(@DefaultValue Cors cors, @DefaultValue DefaultSeller defaultSeller,
                             @DefaultValue Upload upload, @DefaultValue Agent agent,
                             @DefaultValue Chat chat) {

    /**
     * @param allowedOrigins 允许跨域访问后端的前端地址
     */
    public record Cors(@DefaultValue({"http://localhost:5173", "http://127.0.0.1:5173"}) List<String> allowedOrigins) {
    }

    /**
     * 卖家表为空时自动创建的账号
     *
     * @param username 用户名
     * @param password 密码
     */
    public record DefaultSeller(@DefaultValue("admin") String username, @DefaultValue("123456") String password) {
    }

    /**
     * @param dir 商品图片的保存目录，相对路径相对于后端的启动目录
     */
    public record Upload(@DefaultValue("uploads") String dir) {
    }

    /**
     * @param apiKey        智能体接口 Bearer token
     * @param publicBaseUrl 商城公网地址，用于生成图片和资源链接
     */
    public record Agent(@DefaultValue("group3-agent-key") String apiKey,
                        @DefaultValue("http://localhost:8000") String publicBaseUrl) {
    }

    /**
     * @param deepseekApiKey 国产模型密钥，为空时使用商品资料与商城规则检索回答
     * @param baseUrl        模型接口地址
     * @param model          模型名称
     * @param timeoutMs      调用超时，默认 8 秒
     */
    public record Chat(@DefaultValue("") String deepseekApiKey,
                       @DefaultValue("https://api.deepseek.com") String baseUrl,
                       @DefaultValue("deepseek-chat") String model,
                       @DefaultValue("8000") int timeoutMs) {
    }
}
