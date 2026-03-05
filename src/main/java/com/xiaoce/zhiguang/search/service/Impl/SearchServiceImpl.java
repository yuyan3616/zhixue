package com.xiaoce.zhiguang.search.service.Impl;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.SortOptions;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.FieldValueFactorModifier;
import co.elastic.clients.elasticsearch._types.query_dsl.FunctionBoostMode;
import co.elastic.clients.elasticsearch.core.search.HighlightField;
import co.elastic.clients.elasticsearch.core.search.Hit;
import co.elastic.clients.elasticsearch.core.search.Suggestion;
import co.elastic.clients.util.NamedValue;
import com.xiaoce.zhiguang.counter.service.impl.CounterService;
import com.xiaoce.zhiguang.knowpost.domain.vo.FeedItemResponse;
import com.xiaoce.zhiguang.search.domain.vo.SearchResponse;
import com.xiaoce.zhiguang.search.domain.vo.SuggestResponse;
import com.xiaoce.zhiguang.search.service.ISearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * SearchServiceImpl
 * <p>
 * TODO: 请在此处简要描述类的功能
 *
 * @author 小策
 * @date 2026/2/17 11:00
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SearchServiceImpl implements ISearchService {
    private final ElasticsearchClient es;
    private final CounterService counterService;
    /**
     * ES 索引名：zhiguang 内容统一索引。
     */
    private static final String INDEX = "zhiguang_content_index";

    /**
     * 【核心搜索方法】
     *
     * @param q                     搜索关键词（Query），比如 "Java教程"
     * @param size                  每页查多少条
     * @param tagsCsv               标签过滤（逗号分隔），比如 "java,backend"
     * @param after                 游标（上一页最后一条数据的加密字符串），用于翻页
     * @param currentUserIdNullable 当前登录用户ID（没登录就是 null），用来查“我有没有点赞”
     */
    @Override
    @SuppressWarnings("unchecked")
    public SearchResponse search(String q, int size, String tagsCsv, String after, Long currentUserIdNullable) {
        // 1. 【参数预处理】
        // 把 "java,backend" 这种字符串切成 List ["java", "backend"]
        List<String> tags = parseCsv(tagsCsv);
        // 把经过 Base64 加密的游标字符串解密，还原成上一页最后一条的排序值
        List<FieldValue> afterValues = parseAfter(after);
        // 2. 【定义排序规则】 (复合排序)
        // 逻辑：先看谁更匹配 -> 再看谁更新 -> 再看谁更火 -> 最后用 ID 兜底防止乱序
        List<SortOptions> sorts = new ArrayList<>();
        sorts.add(SortOptions.of(s -> s.score(o -> o.order(SortOrder.Desc)))); // 1. 相关性分数 (Score)
        sorts.add(SortOptions.of(s -> s.field(f -> f.field("publish_time").order(SortOrder.Desc)))); // 2. 发布时间
        sorts.add(SortOptions.of(s -> s.field(f -> f.field("like_count").order(SortOrder.Desc))));   // 3. 点赞数
        sorts.add(SortOptions.of(s -> s.field(f -> f.field("view_count").order(SortOrder.Desc))));   // 4. 浏览数
        sorts.add(SortOptions.of(s -> s.field(f -> f.field("content_id").order(SortOrder.Desc))));   // 5. ID (去重兜底)
        // 定义响应对象，准备接收 ES 的返回结果
        co.elastic.clients.elasticsearch.core.SearchResponse<Map<String, Object>> resp;
        try {
            // 3. 【构建 ES 查询请求】 (最复杂的一步)
            resp = es.search(s -> {
                var b = s.index(INDEX) // 指定查哪张表
                        .size(size)    // 查多少条
                        // --- 核心查询逻辑 (Function Score) ---
                        // 这是一个“加权查询”，基础分 + 业务加分 = 最终分
                        .query(qb -> qb.functionScore(fs -> fs
                                // A. 基础查询 (Bool Query)
                                .query(qb2 -> qb2.bool(bq -> {
                                    // Must: 必须匹配关键词
                                    // multiMatch: 同时查 title 和 body
                                    // "title^3": 标题匹配到了，分数乘 3 (标题党狂喜)
                                    bq.must(m -> m.multiMatch(mm -> mm.query(q)
                                            .fields("title^3", "body")));

                                    // Filter: 必须满足的硬性条件 (不影响打分，只起过滤作用)
                                    // 状态必须是 "published"
                                    bq.filter(f -> f.term(t -> t.field("status")
                                            .value(v -> v.stringValue("published"))));

                                    // 如果传了标签，必须包含这些标签
                                    if (tags != null && !tags.isEmpty()) {
                                        bq.filter(f -> f.terms(t -> t.field("tags")
                                                .terms(tv -> tv.value(tags.stream().map(FieldValue::of).toList()))));
                                    }
                                    return bq;
                                }))
                                // B. 业务加分 (Functions)
                                // 逻辑：点赞越多，分数越高。
                                // 使用 Log1p (log(1+x)) 平滑函数，防止点赞数太大的文章无脑霸榜
                                .functions(fn -> fn.fieldValueFactor(fvf -> fvf.field("like_count")
                                                .modifier(FieldValueFactorModifier.Log1p))
                                        .weight(2.0)) // 点赞权重 2.0
                                .functions(fn -> fn.fieldValueFactor(fvf -> fvf.field("view_count")
                                                .modifier(FieldValueFactorModifier.Log1p))
                                        .weight(1.0)) // 浏览权重 1.0
                                // 加分模式：基础分 + 加分项
                                .boostMode(FunctionBoostMode.Sum)
                        ))
                        // --- 高亮设置 ---
                        // 告诉 ES：把 title 和 body 里匹配到的词用 <em> 标签包起来
                        .highlight(h -> h
                                .fields(new NamedValue<>("title", new HighlightField.Builder().build()))
                                .fields(new NamedValue<>("body", new HighlightField.Builder().build()))
                        )
                        .sort(sorts); // 应用刚才定义的排序规则

                // --- 游标分页 ---
                // 如果传了 after (上一页最后一条的指纹)，就从那个位置往后查
                if (afterValues != null && !afterValues.isEmpty()) {
                    b = b.searchAfter(afterValues);
                }
                return b;
            }, (Class<Map<String, Object>>) (Class<?>) Map.class); // 告诉 ES 把结果转成 Map
            // 4. 【结果处理】 (Data Transformation)
            List<FeedItemResponse> items = new ArrayList<>();
            List<Hit<Map<String, Object>>> hits = resp.hits() == null ? Collections.emptyList() : resp.hits().hits();
            for (Hit<Map<String, Object>> hit : hits) {
                Map<String, Object> source = hit.source(); // 原始数据
                if (source == null) continue;
                // 安全取值 (防止 null 指针)
                String id = asString(source.get("content_id"));
                String title = asString(source.get("title"));
                String descriptionFromDoc = asString(source.get("description"));
                // 【高亮处理】
                // buildSnippet 会把 ES 返回的高亮片段（比如 "<em>Java</em> 教程..."）拼起来
                String snippet = buildSnippet(hit);
                // 如果有高亮片段，就展示高亮片段；否则展示原来的简介
                String description = (snippet != null && !snippet.isBlank()) ? snippet : descriptionFromDoc;
                // 取出其他字段
                List<String> tagList = asStringList(source.get("tags"));
                List<String> imgs = asStringList(source.get("img_urls"));
                String cover = imgs.isEmpty() ? null : imgs.getFirst(); // 取第一张图做封面
                String authorAvatar = asString(source.get("author_avatar"));
                String authorNickname = asString(source.get("author_nickname"));
                String tagJson = asString(source.get("author_tag_json"));
                Long likeCount = asLong(source.get("like_count"));
                Long favoriteCount = asLong(source.get("favorite_count"));
                // 【状态回查】
                // 只有当用户登录了 (currentUserIdNullable != null)
                // 才去 Redis (counterService) 查一下：“我点赞过这篇吗？”
                Boolean liked = currentUserIdNullable != null && counterService.isLiked("knowpost", id, currentUserIdNullable);
                Boolean faved = currentUserIdNullable != null && counterService.isFaved("knowpost", id, currentUserIdNullable);
                // 组装成前端需要的对象
                items.add(new FeedItemResponse(
                        id, title, description, cover, tagList, authorAvatar, authorNickname, tagJson,
                        likeCount, favoriteCount, liked, faved, null
                ));
            }
            // 5. 【生成下一页游标】
            String nextAfter = null;
            boolean hasMore = items.size() >= size; // 如果查到的数量等于 size，说明可能还有下一页
            if (!hits.isEmpty()) {  // 检查查询结果集是否为空
                // 取出最后一条数据的排序值 (sort values)
                List<FieldValue> sv = hits.getLast().sort();  // 获取结果集中最后一条数据的排序值列表
                if (sv != null && !sv.isEmpty()) {  // 检查排序值列表是否为空
                    // 把排序值拼成字符串，再用 Base64 加密，生成 "游标"
                    List<String> parts = sv.stream().map(this::fieldValueToString).collect(Collectors.toList());  // 将排序值列表转换为字符串列表
                    nextAfter = Base64.getUrlEncoder().withoutPadding().encodeToString(String.join(",", parts).getBytes());  // 将排序值列表用逗号连接后，使用Base64 URL编码生成游标
                }
            }
            return new SearchResponse(items, nextAfter, hasMore);
        } catch (Exception e) {
            return new SearchResponse(Collections.emptyList(), null, false);
        }
    }

    /**
     * 将FieldValue对象转换为字符串表示形式
     * 根据字段值的类型进行相应的转换处理
     *
     * @param fv 要转换的FieldValue对象
     * @return 转换后的字符串表示
     */
    private String fieldValueToString(FieldValue fv) {
        // 如果字段值是Double类型，则将其转换为字符串
        if (fv.isDouble()) {
            return String.valueOf(fv.doubleValue());
        }
        // 如果字段值是Long类型，则将其转换为字符串
        if (fv.isLong()) {
            return String.valueOf(fv.longValue());
        }
        // 如果字段值是String类型，则直接返回其字符串值
        if (fv.isString()) {
            return fv.stringValue();
        }
        // 如果字段值是Boolean类型，则将其转换为字符串
        if (fv.isBoolean()) {
            return String.valueOf(fv.booleanValue());
        }
        // 对于其他类型，调用_get()方法获取值并转换为字符串
        return String.valueOf(fv._get());
    }

    /**
     * 将任意对象转换为Long类型
     *
     * @param o 需要转换的对象
     * @return 转换后的Long值，如果转换失败则返回null
     */
    private Long asLong(Object o) {
        // 如果输入对象为null，直接返回null
        if (o == null) {
            return null;
        }
        // 如果对象是Number类型，直接调用其longValue()方法转换
        if (o instanceof Number n) {
            return n.longValue();
        }
        // 尝试将对象转换为字符串后解析为Long
        try {
            return Long.parseLong(String.valueOf(o));
            // 捕获所有异常，记录错误日志并返回null
        } catch (Exception e) {
            log.info("asLong error: {}", o);
            return null;
        }
    }

    /**
     * 将输入对象转换为字符串列表
     *
     * @param o 输入对象，可以是任何类型
     * @return 转换后的字符串列表，如果输入为null或无法转换则返回空列表
     */
    private List<String> asStringList(Object o) {
        // 如果输入对象为null，直接返回空列表
        if (o == null) {
            return Collections.emptyList();
        }

        // 如果输入对象是List类型，则遍历列表并将每个元素转换为字符串
        if (o instanceof List<?> l) {
            // 创建与输入列表大小相同的ArrayList
            List<String> out = new ArrayList<>(l.size());
            // 遍历列表中的每个元素
            for (Object e : l) {
                // 如果元素不为null，则将其转换为字符串并添加到结果列表中
                if (e != null) {
                    out.add(String.valueOf(e));
                }
            }
            return out;
        }
        // 如果输入对象不是List类型，则将其转换为字符串
        String s = String.valueOf(o);
        // 检查字符串是否以方括号开头和结尾（可能是数组或列表的字符串表示）
        if (s.startsWith("[") && s.endsWith("]")) {
            // 去除首尾的方括号
            s = s.substring(1, s.length() - 1);
            // 如果处理后的字符串为空，返回空列表
            if (s.isBlank()) {
                return Collections.emptyList();
            }
            // 按逗号分割字符串
            String[] parts = s.split(",");
            // 创建新的ArrayList来存储结果
            List<String> out = new ArrayList<>();
            // 遍历分割后的每个部分
            for (String part : parts) {
                // 去除首尾空白字符
                String t = part.trim();
                // 如果部分被双引号包围，则去除引号
                if (t.startsWith("\"") && t.endsWith("\"")) {
                    t = t.substring(1, t.length() - 1);
                }
                // 如果处理后的字符串不为空，则添加到结果列表中
                if (!t.isEmpty()) {
                    out.add(t);
                }
            }
            return out;
        }
        // 如果输入对象不是列表形式且不是以方括号包围的字符串，返回空列表
        return Collections.emptyList();
    }

    /**
     * 构建搜索结果片段
     *
     * @param hit 包含高亮信息的搜索结果对象
     * @return 返回拼接后的高亮文本，如果没有高亮则返回null
     */
    private String buildSnippet(Hit<Map<String, Object>> hit) {
        StringBuilder sb = new StringBuilder();
        // 获取高亮字段
        if (hit.highlight() != null) {
            // 获取标题的高亮文本列表
            List<String> ht = hit.highlight().get("title");
            // 如果标题高亮列表不为空，则将其拼接起来
            if (ht != null && !ht.isEmpty()) {
                sb.append(String.join(" ", ht));
            }
            // 获取正文的高亮文本列表
            List<String> hb = hit.highlight().get("body");
            // 如果正文高亮列表不为空
            if (hb != null && !hb.isEmpty()) {
                // 如果StringBuilder中已有内容，则添加一个空格分隔
                if (!sb.isEmpty()) {
                    sb.append(" ");
                }
                // 将正文高亮文本拼接起来
                sb.append(String.join(" ", hb));
            }
        }
        // 如果StringBuilder为空则返回null，否则返回拼接后的字符串
        return sb.isEmpty() ? null : sb.toString();
    }

    /**
     * 将对象转换为字符串表示形式
     *
     * @param o 需要转换的对象
     * @return 如果对象为null则返回null，否则返回对象的字符串表示形式
     */
    private String asString(Object o) {
        // 使用三元运算符判断对象是否为null
        // 如果为null则返回null，否则调用对象的toString()方法
        return o == null ? null : o.toString();
    }

    private List<FieldValue> parseAfter(String after) {
        // 1. 【安检】先检查前端传没传东西。
        // 如果 after 是 null 或者空字符串，说明用户在查“第一页”，不需要游标。
        // 直接返回 null，后面数据库查询逻辑看到 null 就知道是第一页了。
        if (after == null || after.isBlank()) {
            return null;
        }
        try {
            // 2. 【解密】Base64 解码。
            // 前端传过来的字符串是为了传输安全加密过的（看起来像乱码）。
            // 这一步把它还原成明文。
            // 比如：输入 "MjMuNSwxMDAx" -> 解码变成 "23.5,1001"
            String decoded = new String(Base64.getUrlDecoder().decode(after));
            // 3. 【切割】把字符串拆开。
            // 因为排序可能依据多个字段（先按分，再按ID），中间是用逗号拼起来的。
            // 这里用逗号当剪刀，把它剪成数组。
            // 比如："23.5,1001" -> 变成数组 ["23.5", "1001"]
            String[] parts = decoded.split(",");
            // 准备一个空盒子，用来装翻译好的数字
            List<FieldValue> out = new ArrayList<>(parts.length);
            // 4. 【翻译】核心逻辑：把字符串变成数字。
            // 注意：这里是硬编码的规则，必须跟数据库的排序规则完全对应！
            for (int i = 0; i < parts.length; i++) {
                String p = parts[i];
                // 规则一：第一个数字 (i==0) 默认是“分数(Score)”。
                // 分数是有小数点的（比如 98.5），所以必须翻译成 Double (小数类型)。
                if (i == 0) {
                    // FieldValue.of 是把数字包装一下，打个包发给 ES 数据库
                    out.add(FieldValue.of(Double.parseDouble(p)));
                }
                // 规则二：后面的数字 (i>0) 默认是“ID”或者“时间戳”。
                // ID 和时间戳通常是没有小数点的整数，所以翻译成 Long (长整数类型)。
                else {
                    out.add(FieldValue.of(Long.parseLong(p)));
                }
            }
            // 5. 【交货】把整理好的数字列表返回出去。
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 解析CSV格式字符串，将其拆分为字符串列表
     *
     * @param csv 需要解析的CSV格式字符串
     * @return 解析后的字符串列表，如果输入为null或空字符串则返回空列表
     */
    private List<String> parseCsv(String csv) {
        // 检查输入是否为null或空字符串，如果是则返回空列表
        if (csv == null || csv.isBlank()) {
            return Collections.emptyList();
        }

        // 将CSV字符串按逗号分割，去除每个元素的前后空格，并过滤掉空字符串
        return Arrays.stream(csv.split(",")).map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /**
     * 【搜索建议 / 自动补全】
     * 场景：用户在搜索框输 "jav"，下拉框提示 "java", "javascript"
     */
    @Override
    public SuggestResponse suggest(String prefix, int size) {
        co.elastic.clients.elasticsearch.core.SearchResponse<Map<String, Object>> resp;
        try {
            // 使用 ES 的 Suggester 功能
            resp = es.search(s -> s.index(INDEX)
                            .suggest(sug -> sug.suggesters("title_suggest", // 随便起个名
                                    sc -> sc.prefix(prefix) // 用户输入的前缀
                                            .completion(c -> c.field("title_suggest").size(size)))) // 查哪个字段
                    , (Class<Map<String, Object>>) (Class<?>) Map.class);
        } catch (Exception e) {
            return new SuggestResponse(Collections.emptyList());
        }
        // 解析 ES 返回的建议列表
        List<String> items = new ArrayList<>();
        try {
            var sugg = resp.suggest();
            List<Suggestion<Map<String, Object>>> entry = sugg == null ? null : sugg.get("title_suggest");
            if (entry != null) {
                for (var s : entry) {
                    var comp = s.completion();
                    if (comp != null && comp.options() != null) {
                        for (var opt : comp.options()) {
                            // 把建议的文本拿出来
                            String text = opt.text();
                            if (text != null && !text.isBlank()) {
                                items.add(text);
                            }
                        }
                    }
                }
            }
        }catch (Exception e){}
        return new SuggestResponse(items);
    }
}
