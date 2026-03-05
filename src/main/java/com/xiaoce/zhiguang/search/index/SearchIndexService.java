package com.xiaoce.zhiguang.search.index;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.Refresh;
import co.elastic.clients.elasticsearch.core.IndexRequest;
import co.elastic.clients.elasticsearch.core.IndexResponse;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaoce.zhiguang.common.utils.CollectionUtil;
import com.xiaoce.zhiguang.counter.service.impl.CounterService;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPostDetailRow;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPostFeedRow;
import com.xiaoce.zhiguang.knowpost.mapper.KnowPostsMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SearchIndexService
 * <p>
 * 搜索索引写入服务：负责 upsert/软删 以及首次启动的索引回灌。
 *
 * @author 小策
 * @date 2026/2/14 18:08
 */
@RequiredArgsConstructor
@Service
@Slf4j
public class SearchIndexService {

    // ES 里的索引名，相当于数据库里的“表名”
    private static final String INDEX = "zhiguang_content_index";
    // 注入 ES 客户端，用于跟 ES 服务器对话
    private final
    ElasticsearchClient es;
    // 注入数据库 Mapper，用于查文章数据
    private final KnowPostsMapper knowPostsMapper;
    // 注入计数服务，用于查点赞数、收藏数
    private final CounterService counterService;
    // 注入 JSON 工具，用于把字符串转成 List
    private final ObjectMapper objectMapper;
    // HTTP 客户端，用于下载文章正文 HTML
    private final RestTemplate http = new RestTemplate();
    @PostConstruct
    public void ensureBackfill() {
        try {
            long cnt = es.count(c -> c.index(INDEX)).count();
            //如果es不是空的
            if (cnt > 0) return;
            int limit = 500;
            int offset = 0;
            while (true) {
                List<KnowPostFeedRow> rows = knowPostsMapper.listFeedPublic(limit, offset);
                if (CollectionUtil.isEmpty(rows)) break;
                for (KnowPostFeedRow row : rows) {
                    //填充到es当中
                    upsertKnowPosts(row.getId());
                }
                offset += rows.size();

            }
            log.info("Search index backfill completed: {} documents", es.count(c -> c.index(INDEX)).count());
        } catch (Exception e) {
            log.warn("Search index backfill skipped: {}", e.getMessage());
        }
    }
        /**
         * 【上新逻辑】Upsert (Update or Insert)
         * 作用：给定一个文章 ID，把它的最新详情（标题、正文、点赞数等）同步到 ES。
         */
        public void upsertKnowPosts(long id){
            try{
                KnowPostDetailRow row = knowPostsMapper.findDetailById(id);
                if (row == null) {
                    log.warn("Index upsert skipped: post {} not found", id);
                    return;
                }
                Map<String, Object> doc = new HashMap<>();
                doc.put("content_id", row.getId());
                doc.put("content_type", row.getType());
                doc.put("title", row.getTitle());
                doc.put("description", row.getDescription());
                doc.put("author_id", row.getCreatorId());
                doc.put("author_avatar", row.getAuthorAvatar());
                doc.put("author_nickname", row.getAuthorNickname());
                doc.put("author_tag_json", row.getAuthorTagJson());
                if (row.getPublishTime() != null) {
                    doc.put("publish_time", row.getPublishTime().toEpochMilli());
                }
                doc.put("status", row.getStatus());
                doc.put("tags", parseStringArray(row.getTags()));
                doc.put("img_urls", parseStringArray(row.getImgUrls()));
                if (row.getIsTop() != null) {
                    doc.put("is_top", row.getIsTop());
                }
                // 正文优先拉取 contentUrl，失败则使用描述
                String body = fetchContentSafe(row.getContentUrl());
                if (body == null || body.isBlank()) {
                    body = row.getDescription();
                }
                if (body != null) {
                    doc.put("body", truncate(body, 4000));
                }

                // 动态数据注入 (用于混合排序) ---
                // 从 Redis/计数服务获取最新的点赞、收藏数。
                // 目的：支持 Function Score Query，让热度高的文章排在前面。
                Map<String, Long> counts = counterService.getCounts("knowpost", String.valueOf(id), List.of("like","fav"));
                doc.put("like_count", counts.getOrDefault("like", 0L));
                doc.put("favorite_count", counts.getOrDefault("fav", 0L));
                doc.put("view_count", 0L);
                if (row.getTitle() != null && !row.getTitle().isBlank()) {
                    doc.put("title_suggest", row.getTitle());
                }
                // 【写入 ES】发送索引请求
                IndexRequest<Map<String, Object>> req = IndexRequest.of(b -> b
                                .index(INDEX)// 索引名 (相当于数据库的表名)
                                .id(String.valueOf(id))// 文档 ID (必须是字符串)
                                .document(doc)// 文档内容 JSON
                                // 刷新策略：Refresh.WaitFor
                                // 含义：不强制服务器立即刷新(保护性能)，但本请求会阻塞等待，直到数据可见才返回。
                                // 场景：用户发布后，希望立马跳转并看到自己的帖子。
                                .refresh(Refresh.WaitFor));
                IndexResponse resp = es.index(req);
                log.info("Indexed post {} result={} version={}", id, resp.result(), resp.version());
            }catch (Exception e){

            }
        }
/**
 * 截断字符串方法，如果字符串长度超过指定最大长度，则截取前max个字符
 * @param s 需要截断的字符串
 * @param max 最大允许长度
 * @return 截断后的字符串，如果输入字符串为null则返回null
 */
    private String truncate(String s, int max) {
    // 检查输入字符串是否为null
        if (s == null) {
            return null;
        }
    // 使用三元运算符判断字符串长度是否超过max
    // 如果长度小于等于max，返回原字符串
    // 如果长度大于max，返回截取后的子字符串
        return s.length() <= max ? s : s.substring(0, max);
    }

/**
 * 安全地从指定URL获取内容并正确处理字符编码
 * @param url 要获取内容的URL地址
 * @return 返回解码后的字符串内容，如果URL无效或发生异常则返回null
 */
    private String fetchContentSafe(String url) {
    // 检查URL是否为空或空白字符串
            if (url == null || url.isBlank()) {
                return null;
            }
            try {
        // 创建HTTP请求头，设置接受的媒体类型
                HttpHeaders headers = new HttpHeaders();
                headers.setAccept(List.of(MediaType.TEXT_HTML, MediaType.TEXT_PLAIN, MediaType.APPLICATION_JSON));
        // 发送HTTP GET请求
                ResponseEntity<byte[]> resp = http.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
        // 获取响应体
                byte[] bytes = resp.getBody();
        // 检查响应体是否为空
                if (bytes == null || bytes.length == 0) {
                    return null;
                }
        // 获取内容类型和字符编码信息
                MediaType contentType = resp.getHeaders().getContentType();
                Charset headerCharset = (contentType != null) ? contentType.getCharset() : null;
        // 从HTML内容中嗅探字符编码
                Charset metaCharset = sniffHtmlCharset(bytes);
        // 选择最合适的字符编码
                Charset charset = pickCharset(bytes, headerCharset, metaCharset);
        // 使用选定的字符编码将字节数组转换为字符串
                return new String(bytes, charset);
            }catch (Exception e){
                log.warn("Failed to fetch content from URL: {}", url, e);
                return null;
            }
    }

    /**
     * 编码仲裁器：决定最终使用哪个编码来解析网页
     * @param bytes 网页原始字节流
     * @param headerCharset HTTP 响应头里声明的编码（可能为空，也可能不准）
     * @param metaCharset 从 HTML 内容里嗅探到的编码（通常最准）
     * @return 最终决定的最佳 Charset
     */
    private Charset pickCharset(byte[] bytes, Charset headerCharset, Charset metaCharset) {
        // ==========================================
        // 第一步：毫无保留地信任“作者”
        // ==========================================
        // 如果我们在网页内容里（meta标签）找到了编码说明（比如 <meta charset="GBK">），
        // 那就别猜了，直接用它。作者说啥就是啥，这是最高优先级。
        if (metaCharset != null) {
            return metaCharset;
        }
        // ==========================================
        // 第二步：快递员没说话（Header为空），开始“盲猜”
        // ==========================================
        // 如果服务器没告诉我们编码，Meta也没找到。这时候只能靠“试错”。
        // 在中国互联网环境下，99% 的网页不是 UTF-8 就是 GBK（或者它的超集 GB18030）。
        if (headerCharset == null) {
            Charset utf8 = StandardCharsets.UTF_8;
            Charset gb18030 = Charset.forName("GB18030");

            // 核心算法：试错法 (Heuristic Detection)
            // 分别用 UTF-8 和 GB18030 尝试解码，计算生成的“乱码占位符”数量。
            // countReplacementChars 应该是统计字符串中 '' (Unicode \uFFFD) 或 '?' 出现的次数。
            // 谁生成的乱码少，就选谁。
            return countReplacementChars(new String(bytes, utf8)) <= countReplacementChars(new String(bytes, gb18030))
                    ? utf8 : gb18030;
        }
        // ==========================================
        // 第三步：快递员说话了，但看起来像在“敷衍”（ISO-8859-1）
        // ==========================================
        // isLikelyWrongCharsetHeader 这个方法通常用来判断 headerCharset 是不是 "ISO-8859-1"。
        // 很多老旧服务器配置懒惰，默认都发 ISO-8859-1，但其实里面装的是中文。
        // 这时候不能轻信快递员，我们要搞一场“三方 PK”。
        if (isLikelyWrongCharsetHeader(headerCharset)) {
            Charset utf8 = StandardCharsets.UTF_8;
            Charset gb18030 = Charset.forName("GB18030");

            // 进行“三方 PK”：UTF-8 vs GB18030 vs Header指定的编码
            int repUtf8 = countReplacementChars(new String(bytes, utf8));
            int repGb = countReplacementChars(new String(bytes, gb18030));
            int repHeader = countReplacementChars(new String(bytes, headerCharset));

            // 这里的逻辑是：优先信任 UTF-8，其次 GB18030。
            // 只有当 UTF-8 和 GB18030 的乱码都比 Header 多时，才信 Header。

            // 如果 UTF-8 的乱码最少（或并列最少），选 UTF-8
            if (repUtf8 <= repGb && repUtf8 <= repHeader) return utf8;
            // 如果 GB18030 的乱码比 Header 少（且比 UTF-8 多），选 GB18030
            if (repGb <= repHeader) return gb18030;
        }
        // ==========================================
        // 第四步：快递员很专业
        // ==========================================
        // 如果 headerCharset 既不为空，也不是那种敷衍的 ISO-8859-1（比如它明确说是 "Big5"），
        // 那我们就信任服务器的配置
        return headerCharset;
    }
/**
 * 检查字符集是否可能为错误的字符集头部
 * 该方法用于判断给定的字符集是否为ISO-8859-1或US-ASCII，这两种字符集通常在HTTP头中使用时可能不是最佳选择
 * @param charset 需要检查的字符集对象
 * @return 如果字符集是ISO-8859-1或US-ASCII则返回true，表示可能是错误的字符集设置；否则返回false
 */
    private boolean isLikelyWrongCharsetHeader(Charset charset) {
    // 比较给定的字符集是否与ISO-8859-1相等
    // 或者比较给定的字符集是否与US-ASCII相等
    // 如果是这两种字符集中的任意一种，则返回true，表示可能是错误的字符集设置
        return StandardCharsets.ISO_8859_1.equals(charset) || StandardCharsets.US_ASCII.equals(charset);
    }

/**
 * 计算字符串中替换字符的数量
 * 替换字符通常表示Unicode替换字符\uFFFD，用于表示无效或无法解码的Unicode字符
 * 统计一个字符串中包含多少个“乱码占位符”（Replacement Character）。
 * @param s 需要检查的字符串
 * @return 字符串中替换字符的数量，如果输入为null或空字符串则返回0
 */
    private int countReplacementChars(String s) {
        // 检查字符串是否为null或空，如果是则直接返回0
        if (s == null || s.isEmpty()) return 0;
        // 初始化计数器
        int cnt = 0;
        // 遍历字符串中的每个字符
        for (int i = 0; i < s.length(); i++) {
            // 检查当前字符是否为替换字符\uFFFD
            if (s.charAt(i) == '\uFFFD') cnt++;
        }
        return cnt;
    }

    /**
     * 嗅探 HTML 字节流的编码格式
     * 原理：读取 HTML 头部的一小部分内容，通过正则匹配 <meta> 标签中的 charset 属性
     * 这个方法就是一个“试探者”。在不知道该用什么“密码本”来翻译网页时，
     * 它先偷看一眼网页开头的内容，试图找到作者留下的“解码说明书”，从而保证你看到的网页是正常的汉字，而不是乱码。
     *  @param bytes 网页的原始二进制字节数组
     * @return 探测到的 Charset 对象，如果没找到或解析失败则返回 null
     */
    private Charset sniffHtmlCharset(byte[] bytes) {
        // 1. 限制读取范围 (性能优化)
        // HTML 标准规定 <meta> 标签必须放在 <head> 中，通常在前 1KB 内。
        // 读取前 8192 字节 (8KB) 足够涵盖绝大多数网页的头部信息，避免将几兆的大文件全部转为 String，节省内存和 CPU。
        int limit = Math.min(bytes.length, 8192);

        // 2. 预转换 (关键技巧)
        // 此时我们还不知道 bytes 是什么编码（可能是 GBK 也可能是 UTF-8），直接转换会乱码。
        // 使用 ISO-8859-1 (单字节编码) 是一种“透视”技巧：
        // 它能将 byte 1:1 映射为 char，虽然中文部分会变成乱码，但 ASCII 字符（如英文、数字、<meta>、charset=）保持不变。
        // 这样我们就可以在不知道真实编码的情况下，用正则去匹配 charset 关键字了。
        String head = new String(bytes, 0, limit, StandardCharsets.ISO_8859_1);

        // 3. 正则匹配
        // 目标：提取 charset= 后面的值
        // 正则含义：
        // charset\s*=\s* -> 匹配 "charset" 加上等号（允许中间有空格）
        // ['"]?           -> 匹配可选的单引号或双引号 (有的网页写 charset="utf-8"，有的不写引号)
        // ([a-zA-Z0-9_\-]+) -> 【捕获组1】提取实际的编码名称，允许字母、数字、下划线、连字符
        //Pattern.CASE_INSENSITIVE忽略大小写
        Matcher m = Pattern.compile("charset\\s*=\\s*['\\\"]?([a-zA-Z0-9_\\-]+)",
                Pattern.CASE_INSENSITIVE).matcher(head);

        // 如果没找到 charset 定义，直接放弃，返回 null
        if (!m.find()) {
            return null;
        }

        // 4. 提取编码字符串
        String cs = m.group(1);
        if (cs == null || cs.isBlank()) {
            return null;
        }
        cs = cs.trim(); // 去除可能的首尾空格

        // 5. 编码名称归一化 (兼容性处理)

        // 情况 A: 修正非标准的 "utf8" 写法
        // 标准 Charset 名称是 "UTF-8"，但很多老网页偷懒写成 "utf8"，Java 可能不识别，这里手动修正。
        if ("utf8".equalsIgnoreCase(cs)) {
            return StandardCharsets.UTF_8;
        }

        // 情况 B: 中文编码“大一统” (最佳实践)
        // GB2312 < GBK < GB18030。
        // 很多网页声明自己是 gb2312 或 gbk，但里面实际包含了繁体字或生僻字。
        // 如果真的用 GB2312 去解，会报错或乱码。
        // GB18030 是最新的超集，向下兼容前两者。无论网页声明什么，用 GB18030 去解中文永远是最安全的。
        if ("gbk".equalsIgnoreCase(cs) || "gb2312".equalsIgnoreCase(cs) || "gb18030".equalsIgnoreCase(cs)) {
            return Charset.forName("GB18030");
        }

        // 6. 尝试获取 Charset 对象
        try {
            // 对于其他标准编码（如 Windows-1252, Big5, Shift_JIS 等），直接查找
            return Charset.forName(cs);
        } catch (Exception e) {
            // 如果网页里写了一个 Java 不认识的乱七八糟的编码名（例如 charset="ooxx"），
            // 捕获异常并返回 null，防止程序崩溃。
            return null;
        }
    }

    private List<String> parseStringArray(String json) {
            if (json == null || json.isBlank()){
                return Collections.emptyList();
            }
            try {
                return objectMapper.readValue(json,new TypeReference<>(){});
            }catch (Exception e){
                log.warn("Failed to parse string array: {}", json);
                return Collections.emptyList();
            }
    }


    public void softDeleteKnowPost(Long id) {
        try {
            Map<String, Object> doc = new HashMap<>();
            doc.put("content_id", id);
            doc.put("status", "deleted");
            IndexRequest<Object> res = IndexRequest.of(b -> b
                    .index(INDEX)
                    .id(String.valueOf(id))
                    .document(doc)
                    .refresh(Refresh.WaitFor)
            );
            es.index(res);
        }catch (Exception e){
            log.error("Index soft delete failed for post {}: {}", id, e.getMessage());
        }
    }
}
