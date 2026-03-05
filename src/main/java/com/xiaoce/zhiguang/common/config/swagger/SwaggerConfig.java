package com.xiaoce.zhiguang.common.config.swagger;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import jakarta.annotation.Resource;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(prefix = "swagger", name = "enable", havingValue = "true", matchIfMissing = true)
public class SwaggerConfig {
    @Resource
    private SwaggerProperties properties;
    @Bean
    public OpenAPI customOpenAPI(){
        return new OpenAPI()
                .info(new Info()
                        .title(properties.getTitle())        // 动态读取标题
                        .description(properties.getDescription()) // 动态读取描述
                        .version(properties.getVersion())    // 动态读取版本
                        .contact(new Contact()
                                .name(properties.getContactName())   // 动态读取联系人
                                .email(properties.getContactEmail()) // 动态读取邮箱
                        ));
    }

    @Bean
    public GroupedOpenApi publicApi() {
        return GroupedOpenApi.builder()
                .group("知光后端接口") // 👈 这里就是你要改的名字！
                .pathsToMatch("/**")   // 匹配所有路径
                .build();
    }
}
