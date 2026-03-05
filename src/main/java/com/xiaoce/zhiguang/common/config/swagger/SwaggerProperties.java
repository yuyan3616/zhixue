package com.xiaoce.zhiguang.common.config.swagger;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@Data
@ConfigurationProperties(prefix = "swagger")
public class SwaggerProperties {
    /** 是否开启 Swagger */
    private Boolean enable = true;

    /** 标题 */
    private String title = "知光";

    /** 描述 */
    private String description = "项目接口文档";

    /** 版本 */
    private String version = "1.0.0";

    /** 联系人姓名 */
    private String contactName = "Admin";

    /** 联系人邮箱 */
    private String contactEmail = "admin@example.com";

    /** 包扫描路径 (SpringDoc 不需要显式配置这个，它自动扫，但为了兼容保留字段) */
    private String packagePath;
}
