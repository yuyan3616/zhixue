package com.xiaoce.zhiguang.oss.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * OssProperties
 * <p>
 * 对象存储的属性配置类
 *
 * @author 小策
 * @date 2026/1/20 13:00
 */
@Component
@Data
@ConfigurationProperties(prefix = "config.oss")
public class OssProperties {
        /**
         * OSS 的地址 (Endpoint)
         */
        private String endpoint;

        /**
         * AccessKey ID (公钥)
         * 对应 dev-yaml: ak
         */
        private String ak;

        /**
         * AccessKey Secret (私钥)
         * 对应 dev-yaml: sk
         */
        private String sk;

        /**
         * 存储桶名称
         * 对应 yaml: bucket
         */
        private String bucket;

        /**
         * 自定义域名 / CDN 加速地址
         * 对应 yaml: public-domain
         */
        private String publicDomain;

        /**
         * 文件存储目录
         * 对应 yaml: folder
         */
        private String folder = "avatars";

}
