package com.xiaoce.zhiguang.common.config.Es;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import co.elastic.clients.transport.rest_client.RestClientTransport;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpHost;
import org.apache.http.auth.AuthScope;
import org.apache.http.impl.client.BasicCredentialsProvider;
import org.elasticsearch.client.RestClient;
import org.elasticsearch.client.RestClientBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.apache.http.auth.UsernamePasswordCredentials;

/**
 * 它的核心任务是 “把死数据变成活工具”。 Spring Boot 启动时，会运行这个类里的逻辑：
 * 读取：把装满数据的“分拣筐” (EsProperties) 拿过来。
 * 判断：看代码第 26 行 if (StringUtils.hasText(...)) —— 它在做逻辑判断！“如果有密码，我就配置身份验证器；如果没密码，我就跳过”。这是纯属性文件做不到的。
 * 组装：调用官方 SDK（RestClient.builder），把 IP、超时时间、密码都塞进去。
 * 产出：最后 return 一个 ElasticsearchClient 对象（Bean）。
 */
@Configuration
@EnableConfigurationProperties(EsProperties.class) // 读取配置文件
@RequiredArgsConstructor
public class EsConfig {
    // 读取配置文件
    private final EsProperties esProperties;

    @Bean
    public ElasticsearchClient elasticsearchClient() {
        //// 作用：专门用来装账号和密码。不管一会儿用不用得上，先拿在手里拿着。
        BasicCredentialsProvider creds = new BasicCredentialsProvider();

        //// 2. 智能检查：看看配置文件（esProperties）里有没有填密码？
        // StringUtils.isBlank 意思是：如果是空的、或者只有空格，都算“没填”。
        //  取反(!) 的意思是：如果不为空（也就是填了密码），才执行下面的操作。
        if(!StringUtils.isBlank(esProperties.getPassword())){
            // 3. 如果填了密码，就把账号密码做成一张“身份证”，塞进刚才那个空钱包里
            // AuthScope.ANY 意思是：这张身份证通用于任何地址，不管连哪个 IP 都能用。
            creds.setCredentials(AuthScope.ANY,
                    new UsernamePasswordCredentials(esProperties.getUsername(), esProperties.getPassword()));
        }
        RestClientBuilder restClientBuilder = RestClient
                // 第一步：输入地址（拨号）。HttpHost.create 会把 "localhost:9200" 解析成标准格式
                .builder(HttpHost.create(esProperties.getHost()))
                // 第二步：把刚才那个“钱包”递给机器
                // 意思是：一会儿连接的时候，如果对方要查身份证，你就把这个钱包（creds）掏出来给它看
                .setHttpClientConfigCallback(httpClientBuilder -> httpClientBuilder
                        .setDefaultCredentialsProvider(creds));
        // 这是一个基础的连接器，能连上网，但只会发最原始的信号，不太聪明。
        RestClient restClient = restClientBuilder.build();
        // 6. 给机器安装一个“同声传译官”（Jackson）
        // 作用：Java 说的是对象（User），ES 说的是 JSON 文本。
        // 这个 Transport 就是负责把这两者互相翻译的中间层。
        RestClientTransport transport = new RestClientTransport(restClient, new JacksonJsonpMapper());
        // 这个 client 就是可以在 Service 层直接用的工具了。
        return new ElasticsearchClient(transport);
    }


}
