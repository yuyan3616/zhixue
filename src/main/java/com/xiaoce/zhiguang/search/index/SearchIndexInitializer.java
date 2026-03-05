package com.xiaoce.zhiguang.search.index;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.mapping.*;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * SearchIndexInitializer
 * <p>
 * 搜索索引初始化服务
 * 职责：
 * 1. 在应用启动时（@PostConstruct）自动运行。
 * 2. 检查 Elasticsearch 中是否存在名为 "zhiguang_content_index" 的索引。
 * 3. 如果不存在，则创建索引并定义详细的 Mapping（表结构）。
 * 关键技术点：
 * - IK 分词器：用于中文语义切分。
 * - Completion Suggester：用于实现搜索框自动补全。
 * @author 小策
 * @date 2026/2/14 17:48
 */
@Service
@RequiredArgsConstructor
public class SearchIndexInitializer {
    // ES 官方 Java 客户端
    private final ElasticsearchClient es;

    // 索引名称常量（类似数据库的表名）
    private static final String INDEX = "zhiguang_content_index";

    /**
     * 初始化入口
     * @PostConstruct 保证了 Spring 容器启动并注入依赖后，立即执行此方法。
     */
    @PostConstruct
    public void ensureIndex() {
        try {
            // 1. 【检查存在性】
            // 问 ES：“你家仓库里有没有叫 zhiguang_content_index 的货架？”
            boolean exists = es.indices().exists(e -> e.index(INDEX)).value();

            // 如果已经有了，直接返回，不要重复创建（否则会报错）。
            if (exists) {
                return;
            }

            // 2. 【创建索引与定义结构】
            // 如果没有，开始动工建造。
            es.indices().create(c -> c
                    .index(INDEX) // 设置索引名
                    .mappings(m -> m // 开始定义字段结构 (Mapping)

                            // --- 基础 ID 字段 ---
                            // content_id: 内容 ID，用 long 类型存储，支持精确查找和范围查询
                            .properties("content_id", Property.of(p -> p.long_(LongNumberProperty.of(b -> b))))

                            // --- 过滤字段 ---
                            // content_type: 文章类型（如 article, video），用 keyword。
                            // keyword 特点：不分词，必须完全匹配（"article" != "Article"），适合聚合、排序和精确过滤。
                            .properties("content_type", Property.of(p -> p.keyword(KeywordProperty.of(b -> b))))

                            // --- 全文检索字段 (核心) ---
                            // description: 描述。使用 ik_max_word 分词器。
                            // 效果：将“南京市长江大桥”切分为“南京市、南京、长江大桥、长江、大桥”等，尽可能多地生成词元，增加被搜到的概率。
                            .properties("description", Property.of(p -> p.text(TextProperty.of(b -> b.analyzer("ik_max_word")))))

                            // title: 标题。这里用了【读写分离】的分词策略，是搜索优化的经典手段。
                            // 写入时 (analyzer = ik_max_word)：尽可能切碎，建立丰富的倒排索引。
                            // 搜索时 (search_analyzer = ik_smart)：稍微“聪明”一点，按最符合语义的方式切分用户输入的词，避免搜出太多不相关的噪音。
                            .properties("title", Property.of(p -> p.text(TextProperty.of(b -> b.analyzer("ik_max_word").searchAnalyzer("ik_smart")))))

                            // body: 正文。也做全文检索。
                            .properties("body", Property.of(p -> p.text(TextProperty.of(b -> b.analyzer("ik_max_word")))))

                            // --- 辅助过滤字段 ---
                            // tags: 标签（如 "Java", "并发"）。keyword 类型，适合点击标签进行筛选。
                            .properties("tags", Property.of(p -> p.keyword(KeywordProperty.of(b -> b))))

                            // --- 作者信息 ---
                            // 这些字段主要用于前端展示或按作者筛选，不需要全文检索，所以用 long 或 keyword。
                            .properties("author_id", Property.of(p -> p.long_(LongNumberProperty.of(b -> b))))
                            .properties("author_avatar", Property.of(p -> p.keyword(KeywordProperty.of(b -> b))))
                            .properties("author_nickname", Property.of(p -> p.keyword(KeywordProperty.of(b -> b))))
                            .properties("author_tag_json", Property.of(p -> p.keyword(KeywordProperty.of(b -> b))))

                            // --- 统计与排序字段 ---
                            // publish_time: 发布时间。date 类型，用于“按最新排序”。
                            .properties("publish_time", Property.of(p -> p.date(DateProperty.of(b -> b))))

                            // 计数统计：integer 类型，用于“按热度排序”（点赞多、浏览多的排前面）。
                            .properties("like_count", Property.of(p -> p.integer(IntegerNumberProperty.of(b -> b))))
                            .properties("favorite_count", Property.of(p -> p.integer(IntegerNumberProperty.of(b -> b))))
                            .properties("view_count", Property.of(p -> p.integer(IntegerNumberProperty.of(b -> b))))

                            // --- 状态控制 ---
                            // status: 比如 "published", "draft"。keyword 类型，用于过滤只显示已发布的文章。
                            .properties("status", Property.of(p -> p.keyword(KeywordProperty.of(b -> b))))

                            // img_urls: 图片链接，不需要搜索，只用于展示，keyword 即可（或者 text 不分词）。
                            .properties("img_urls", Property.of(p -> p.keyword(KeywordProperty.of(b -> b))))

                            // is_top: 是否置顶。
                            .properties("is_top", Property.of(p -> p.keyword(KeywordProperty.of(b -> b))))

                            // --- 自动补全专用字段 ---
                            // title_suggest: 类型是 completion。
                            // 这是 ES 专门为 "Auto-Complete" 设计的高性能结构（FST），比前缀查询快得多。
                            // 作用：用户输 "J"，立马提示 "Java", "JDK"。
                            .properties("title_suggest", Property.of(p -> p.completion(CompletionProperty.of(b -> b))))
                    )
            );
        } catch (Exception ignored) {
            // 3. 【容错处理】
            // 为什么这里吞掉了异常？
            // 在生产环境中，ES 服务可能暂时不可用，或者索引已经被其他实例创建了。
            // 为了不让整个 Java 应用因为连不上 ES 而启动失败（Crash），这里选择了“降级”处理。
            // 隐患：如果索引没创建成功，后续写入数据时 ES 会自动创建索引，但 Mapping 会变成默认的（分词器会失效），导致搜索效果变差。
            // 建议：记录 log.error，方便排查。
        }
    }

}
