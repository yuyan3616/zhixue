package com.xiaoce.zhiguang.llm.rag.service;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;

/**
 * RagQueryService
 * <p>
 * RAG 问答查询服务
 * 核心职责：将“用户问题”与“向量库检索结果”结合，发送给大模型，并流式返回答案。
 * @author 小策
 * @date 2026/2/14 15:48
 */
@Service
@RequiredArgsConstructor
public class RagQueryService {

    // 向量检索接口（Elasticsearch 向量库封装）
    private final VectorStore vectorStore;
    // 大模型对话客户端（在 LlmConfig 中通过 @Qualifier 绑定 deepSeekChatModel）
    private final ChatClient chatClient;
    // 索引服务：确保帖子在问答前已建立/更新索引
    private final RagIndexService indexService;

    /**
     * 核心方法：流式问答
     *
     * @param postId    当前正在提问的文章 ID（限定问答范围）
     * @param question  用户的提问
     * @param topK      需要引用文中多少个最相关的片段（通常 3-5 个）
     * @param maxTokens 模型回答的最大长度限制
     * @return Flux<String> 响应式流，前端可以通过 SSE (Server-Sent Events) 实时接收
     */
    public Flux<String> streamAnswerFlux(long postId, String question, int topK, int maxTokens) {
        // 【索引保障】Just-In-Time Indexing
        // 在开始问答前，先检查一下这篇文章是不是最新的。
        // 如果运营刚改了文章还没同步，这里会触发同步，防止 AI 基于旧内容胡说八道。
        indexService.ensureIndexed(postId);
        // 【检索上下文】(Retrieve)
        // 根据用户的问题，去向量库里找出这篇文章中最相关的几个片段。这里传入了 topK (比如 3)，但底层实际会查更多。
        List<String> contexts = searchContexts(String.valueOf(postId), question, Math.max(1, topK));
        // 【构建提示词】(Augment - Context Construction)
        // 将找出来的多个片段用分隔符拼成一个长字符串。
        // 例子： "片段1内容... \n\n---\n\n 片段2内容..."
        String context = String.join("\n\n---\n\n", contexts);
        // 【构建 Prompt】(Prompt Engineering)
        // System Prompt: 设定人设和边界，防止模型产生幻觉（Hallucination）。
        // 关键点：“只能依据提供的上下文作答”，这是防幻觉的核心指令。
        String system = "你是中文知识助手。只能依据提供的知文上下文回答；无法确定的请说明不确定。";
        // User Prompt: 将 问题 + 知识素材 喂给模型。
        String user = "问题：" + question + "\n\n上下文如下（可能不完整）：\n" + context + "\n\n请基于以上上下文作答。";
        // 5. 【调用大模型】(Generate & Stream)
        // 使用 Spring AI 的 Fluent API 发起调用
        return chatClient.prompt()
                .system(system) // 设置系统指令
                .user(user)     // 设置用户输入
                // 配置 DeepSeek 特定参数
                .options(DeepSeekChatOptions.builder()
                        .model("deepseek-chat") // 指定模型版本
                        .temperature(0.2)       // 温度设低点(0.2)，让 AI 更严谨，不要天马行空
                        .maxTokens(maxTokens)   // 限制废话长度
                        .build())
                .stream()   // 开启流式模式
                .content(); // 提取内容部分，返回 Flux<String>
    }
    /**
     * 语义检索上下文
     * 策略：Oversampling + In-Memory Filtering (过采样 + 内存过滤)
     * @param postId 限定的文章 ID
     * @param query  查询语句
     * @param topK   最终需要的片段数量
     * @return 过滤后的文本片段列表
     */

    private List<String> searchContexts(String postId, String query, int topK) {
        // 【宽召回策略】
        // 为什么要 fetchK = topK * 3？
        // 因为向量检索是基于“语义相似度”的，如果不加过滤，搜出来的可能是“其他文章”里相似的段落。
        // 我们多拿一点（比如要 5 个，先拿 15 个），然后再在内存里把“其他文章”的剔除掉。
        // 至少取 20 个，防止 topK 太小时样本不够。
        int fetchK = Math.max(topK * 3, 20);
        //【向量库查询】
        // vectorStore.similaritySearch 会计算 query 和库里文档的 Cosine Distance (余弦距离)
        List<Document> docs = vectorStore.similaritySearch(SearchRequest.builder()
                .topK(fetchK)
                .query(query)
                .build());
        // 3. 【服务端过滤】(Post-Filtering)
        List<String> out = new ArrayList<>(topK);
        for (Document doc : docs) {
            Object pid = doc.getMetadata().getOrDefault("postId", "");
            if (pid != null && postId.equals(String.valueOf(pid))) {
                String text = doc.getText();
                if (text != null && !text.isEmpty()) {
                    out.add(text);
                    // 4. 【数量截断】
                    // 一旦凑够了 topK 个合格的切片，就停止，不多给。
                    // 给多了会浪费 Token，也可能引入噪音。
                    if (out.size() >= topK) {
                        break;
                    }
                }
            }
        }
            return out;
    }
}

