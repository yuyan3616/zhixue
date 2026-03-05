package com.xiaoce.zhiguang.llm.rag.service;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.xiaoce.zhiguang.common.config.Es.EsProperties;
import com.xiaoce.zhiguang.common.exception.BusinessException;
import com.xiaoce.zhiguang.common.exception.ErrorCode;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPosts;
import com.xiaoce.zhiguang.knowpost.mapper.KnowPostsMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * RagIndexService
 * <p>
 * RAG 索引构建服务：
 * - 将公开且已发布的知文切片并写入向量库
 * - 通过指纹（SHA256/ETag）判断是否需要重建，保证幂等
 * - 采用 delete-by-query 清理旧切片，再批量 upsert 新切片
 * 作用是：把数据库里的文章，“搬运”到向量数据库（Elasticsearch）里去。
 * 为什么要搬运？因为数据库只能精确搜索（比如 SQL WHERE title LIKE %...%）
 * 而向量数据库可以进行语义搜索（比如搜“如何优化Java性能”，能搜出这篇文章，即使标题里没有这几个字）。
 * @author 小策
 * @date 2026/2/7 11:22
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class RagIndexService {
    // 【核心组件1】Spring AI 提供的向量库接口，用来把处理好的文本存进去
    private final VectorStore vectorStore;
    // 【核心组件2】查数据库的 Mapper，用来查文章的标题、状态、下载地址
    private final KnowPostsMapper knowPostMapper;
    // 【核心组件3】HTTP 客户端，用来根据 URL 下载 Markdown 正文
    private final RestTemplate http = new RestTemplate();
    // 【核心组件4】Elasticsearch 原生客户端。因为 Spring AI 的 delete 功能可能不够灵活，
    // 这里直接用原生客户端做“按条件删除”和“查重”
    private final ElasticsearchClient es;
    // 配置文件，里面存了索引的名字（比如 "know_post_index"）
    private final EsProperties esProps;

    public void ensureIndexed(long postId) {
        log.info("【ES同步】开始为文章 ID: {} 建立索引...", postId);
        // 外部调用的入口。只传一个文章 ID。
        // 实际上直接调用了下面的核心方法。
        int result = reindexSinglePost(postId);
        if (result == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,"文章索引失败");
        }
    }
    public int reindexSinglePost(long postId) {
        //1. 查询数据库是否有该文章
        KnowPosts row = knowPostMapper.selectById(postId);
        // 2. 数据库中没有
        if (row == null) {
            log.warn("Post {} not found", postId);
            return 0;
        }
        // 3. 业务校验：只有“已发布”且“公开”的文章才允许被 AI 搜到
        // 如果是草稿或私密文章，直接跳过。
        if (!"published".equalsIgnoreCase(row.getStatus()) || !"public".equalsIgnoreCase(row.getVisible())) {
            log.warn("Post {} is not public/published, skip indexing", postId);
            return 0;
        }
        // 4. 校验下载地址：没有 contentUrl 说明文章没有正文文件，跳过
        if (!StringUtils.hasText(row.getContentUrl())) {
            log.warn("Post {} missing contentUrl or not found", postId);
            return 0;
        }
        // 5. 【幂等性检查】这是为了省钱省资源！
        // 获取当前数据库里的指纹（SHA256 哈希值）
        String currentSha = row.getContentSha256();
        String currentEtag = row.getContentEtag();
        if (isUpToDate(postId, currentSha, currentEtag)) {
            log.info("Post {} already indexed with same fingerprint, skip", postId);
            return 0;
        }
        // 6. 下载正文：根据 URL 把 Markdown 文本下载下来
        String text = fetchContent(row.getContentUrl());
        if (!StringUtils.hasText(text)) {
            log.warn("Post {} content empty", postId);
            return 0;
        }
        // 7. 【切片】把长文本切成小段（Chunk）。
        // 先按 Markdown 的标题(#)切，再按固定长度切。
        List<String> chunks = chunkMarkdown(text);

        // 8. 清理旧数据：在写入新版之前，先把向量库里这个 postId 对应的旧切片全删了。
        // 防止搜出两个版本的同一篇文章。
        deleteExistingChunks(postId);
        // 9. 组装 Document 对象
        // Document 是 Spring AI 定义的标准对象，包含“文本内容”和“元数据(Metadata)”
        List<Document> docs = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            // 给每个切片生成唯一的 ID，格式是 "文章ID#片段序号"
            String cid = postId + "#" + i;
            // 准备元数据，这些数据会和向量一起存进去
            Map<String, Object> meta = new HashMap<>();
            meta.put("postId", String.valueOf(postId)); // 以后可以按 postId 删除
            meta.put("chunkId", cid);
            meta.put("position", i); // 记录是第几段
            meta.put("contentEtag", currentEtag);
            meta.put("contentSha256", currentSha); // 存入指纹，下次用来做比对
            meta.put("contentUrl", row.getContentUrl());
            meta.put("title", row.getTitle()); // 存标题，搜出来时能显示标题
            docs.add(new Document(chunks.get(i), meta));
        }
        try {
            // 批量写入向量库
            vectorStore.add(docs);
        } catch (Exception e) {
            log.error("VectorStore add failed: {}", e.getMessage());
            return 0;
        }
        // 返回本次写入的切片数量
        return docs.size();
    }

/**
 * 删除指定帖子ID关联的所有现有数据块
 * @param postId 要删除数据块的帖子ID
 */
    private void deleteExistingChunks(long postId) {
        try {
            // 检查索引名称是否为空，如果为空则直接返回
            if (!StringUtils.hasText(esProps.getIndex())) return;
            // 使用Elasticsearch的deleteByQuery API删除匹配的数据
            es.deleteByQuery(d -> d
                    // 指定要操作的索引
                    .index(esProps.getIndex())
                    // 设置查询条件，匹配metadata.postId字段等于指定postId的文档
                    .query(q -> q.term(t -> t
                            .field("metadata.postId")
                            .value(v -> v.stringValue(String.valueOf(postId))))));
        } catch (Exception e) {
            // 记录删除操作失败的警告日志
            log.warn("Delete old chunks failed for post {}: {}", postId, e.getMessage());
        }
    }
    /**
    * 将Markdown文本分割为块
    * @param text 输入的Markdown文本
    * @return 分割后的文本块列表
    */
    private List<String> chunkMarkdown(String text) {
        // 创建一个列表用于存储分割后的段落
        List<String> paras = new ArrayList<>();
        // 按行分割输入文本
        String[] lines = text.split("\r?\n");
        // 使用StringBuffer构建当前段落
        StringBuffer buf = new StringBuffer();
        // 遍历每一行
        for (String line : lines) {
            // 检查当前行是否是标题行（以#开头）
            boolean isHeader = line.startsWith("#");
            // 如果是标题行且缓冲区不为空，说明遇到了新的标题，需要收束上一段
            if (isHeader && !buf.isEmpty()) { // 遇到新的标题，收束上一段
                // 将缓冲区内容添加到段落列表中
                paras.add(buf.toString());
                // 清空缓冲区
                buf.setLength(0);
            }
            // 将当前行添加到缓冲区，并添加换行符
            buf.append(line).append('\n');
        }
        // 处理最后一段内容（如果缓冲区不为空）
        if (!buf.isEmpty()) paras.add(buf.toString()); //收尾工作
        // 调用getChunks方法进一步处理段落
        return getChunks(paras);
    }

/**
 * 将段落列表分割成较小的文本块，确保每个块不超过800字符，并在必要时保留部分重叠以保持语义连续性
 * @param paras 原始段落列表
 * @return 分割后的文本块列表，每个块长度不超过800字符
 */
    private List<String> getChunks(List<String> paras) {
    // 创建一个新的列表用于存储分割后的文本块
        List<String> chunks = new ArrayList<>();
    // 遍历输入的每个段落
        for (String para : paras) {
        // 如果段落长度小于800字符，直接添加到结果列表中
            if (para.length() < 800) chunks.add(para);
            else {
            // 对于较长的段落，需要分割成多个小块
                int start = 0;
            // 使用循环将长段落分割成小块
                while (start < para.length()) {
                // 计算当前块的结束位置，最多800字符
                    int end = Math.min(start + 800, para.length());
                // 添加当前块到结果列表
                    chunks.add(para.substring(start, end));
                    if (end >= para.length()) break;
                    start = Math.max(end - 100, start + 1); // 重叠 100 字符以保留语义连续
                }
            }
        }
        return chunks;
    }

    /**
 * 检查指定帖子是否为最新版本，通过比较当前内容的SHA256或ETag与索引中的值
 * @param postId 要检查的帖子ID
 * @param currentSha 当前内容的SHA256值
 * @param currentEtag 当前内容的ETag值
 * @return 如果内容是最新的返回true，否则返回false
 */
    private boolean isUpToDate(long postId, String currentSha, String currentEtag) {
        try {
            // 如果没配索引名，没法查，默认当做需要更新
            if (!StringUtils.hasText(esProps.getIndex())){
                return false;
            }
        // 在Elasticsearch中搜索指定postId的文档
            SearchResponse<Map> resp = es.search(s -> s.index(esProps.getIndex()) // 指定去哪个索引查
                    .size(1) // 只要查到一条切片就行
                            .query(q -> q.term(t -> t
                                    .field("metadata.postId") // 搜索条件：metadata.postId == 传入的 postId
                                    .value(v -> v.stringValue(String.valueOf(postId))))),
                    Map.class);
            // 如果没查到，说明是新文章，返回 false (需要索引)
            List<Hit<Map>> hits = resp.hits().hits();
            if (hits == null || hits.isEmpty()) return false;
            Map source = hits.getFirst().source();
            if (source == null) return false;
        // 获取metadata字段并进行类型检查
            Object metaObj = source.get("metadata");
            if (!(metaObj instanceof Map<?, ?> meta)) return false;
        // 从索引的文档中提取SHA256和ETag值
            String indexedSha = asString(meta.get("contentSha256"));
            String indexedEtag = asString(meta.get("contentEtag"));
            // 【核心比对】
            // 如果向量库里的 SHA256 和 数据库里现在的 SHA256 一样，说明内容没变。
            if (StringUtils.hasText(currentSha) && StringUtils.hasText(indexedSha)) {
                return Objects.equals(currentSha, indexedSha);
            }
            if (StringUtils.hasText(currentEtag) && StringUtils.hasText(indexedEtag)) {
                return Objects.equals(currentEtag, indexedEtag);
            }
            return false;
        } catch (IOException e) {
            log.warn("Fingerprint check failed for post {}: {}", postId, e.getMessage());
            return false;
        }
        }
/**
 * 将对象转换为字符串的静态方法
 * 该方法统一处理了对象为null的情况，避免了NullPointerException
 *
 * @param o 需要转换为字符串的对象
 * @return 如果输入对象为null，则返回null；否则返回对象的字符串表示形式
 */
    private static String asString(Object o) {
        // 统一处理 null → String 的转换
        return o == null ? null : java.lang.String.valueOf(o);
    }
    /**
     * 该方法通过HTTP请求获取指定URL的文本内容
     * @param url 需要拉取内容的网页地址
     * @return 返回从指定URL获取的Markdown文本内容，如果发生异常则返回null
     */
    /**
     * 该方法通过 HTTP 请求获取指定 URL 的文本内容
     * 【修复乱码版】：强制使用 UTF-8 解码，无视不靠谱的服务器 Header
     * @param url 需要拉取内容的网页地址
     * @return 返回文本内容，发生异常返回 null
     */
    private String fetchContent(String url) {
        try {
            // 1. 获取字节数组
            ResponseEntity<byte[]> response = http.getForEntity(url, byte[].class);
            byte[] bytes = response.getBody();
            if (bytes == null || bytes.length == 0) {
                log.warn("【拉取文本】内容为空, url: {}", url);
                return null;
            }

            // 2. 【核心修复】：强制采用 UTF-8 进行解码！
            // 抛弃去读取 response.getHeaders().getContentType().getCharset() 的幻想
            // 因为很多 OSS 或静态服务器会默认返回错误的 ISO-8859-1 导致中文变乱码。
            // 现代文本文件（不管是 .txt 还是 .md），99.9% 都是 UTF-8。
            String text = new String(bytes, StandardCharsets.UTF_8);

            // 3. 【防爆盾】：简单检测一下解出来的内容是不是彻底乱掉了（比如其实是个二进制图片文件被当成文本了）
            // 如果内容里包含大量无法显示的替换字符 ()，说明可能不是合法的 UTF-8 文本
            if (text.contains("\uFFFD")) {
                log.warn("【拉取文本】解析出大量乱码字符()，URL可能指向非UTF-8文本或二进制文件: {}", url);
                // 这里你可以选择返回 null 跳过，或者依然强行返回。
                // 建议对于 RAG 场景，乱码直接丢弃，不要污染向量库。
                return null;
            }
            return text;
        } catch (Exception e) {
            log.error("【拉取文本】HTTP 请求失败, URL: {}, 错误: {}", url, e.getMessage());
            return null;
        }
    }

}


