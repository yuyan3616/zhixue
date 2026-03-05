package com.xiaoce.zhiguang.knowpost.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.xiaoce.zhiguang.cache.hotkey.HotKeyDetector;
import com.xiaoce.zhiguang.common.exception.BusinessException;
import com.xiaoce.zhiguang.common.exception.ErrorCode;
import com.xiaoce.zhiguang.common.utils.BeanCopyUtils;
import com.xiaoce.zhiguang.common.utils.CollectionUtil;
import com.xiaoce.zhiguang.counter.service.ICounterService;
import com.xiaoce.zhiguang.counter.service.IUserCounterService;
import com.xiaoce.zhiguang.knowpost.annotation.DelayedDoubleDelete;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPostDetailRow;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPosts;
import com.xiaoce.zhiguang.knowpost.domain.vo.KnowPostDetailResponse;
import com.xiaoce.zhiguang.knowpost.id.SnowflakeIdGenerator;
import com.xiaoce.zhiguang.knowpost.mapper.KnowPostsMapper;
import com.xiaoce.zhiguang.knowpost.service.IKnowPostsService;
import com.xiaoce.zhiguang.llm.rag.service.RagIndexService;
import com.xiaoce.zhiguang.oss.config.OssProperties;
import com.xiaoce.zhiguang.user.domain.po.Users;
import com.xiaoce.zhiguang.user.service.IUserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * <p>
 * 知识库文章表 服务实现类
 * </p>
 *
 * @author 小策
 * @since 2026-01-20
 */
@Slf4j
@Service
public class KnowPostsServiceImpl extends ServiceImpl<KnowPostsMapper, KnowPosts> implements IKnowPostsService {

    private final SnowflakeIdGenerator idGen;
    private final ObjectMapper objectMapper;
    private final OssProperties ossProperties;
    private final ICounterService counterService;
    private final IUserCounterService userCounterService;
    private final StringRedisTemplate redis;
    private final IUserService userService;
    @Qualifier("knowPostDetailCache")
    private final Cache<String, KnowPostDetailResponse> knowPostDetailCache;
    private final HotKeyDetector hotKey;
    private static final int DETAIL_LAYOUT_VER = 1;
    private final ConcurrentHashMap<String, Object> singleFlight = new ConcurrentHashMap<>();
    private final RagIndexService ragIndexService;


    public KnowPostsServiceImpl(SnowflakeIdGenerator idGen, ObjectMapper objectMapper,
                                OssProperties ossProperties, ICounterService counterService,
                                IUserCounterService userCounterService, StringRedisTemplate redis,
                                @Qualifier("knowPostDetailCache") Cache<String, KnowPostDetailResponse> knowPostDetailCache,
                                HotKeyDetector hotKey, RagIndexService ragIndexService,
                                IUserService userService) {

        this.idGen = idGen;
        this.objectMapper = objectMapper;
        this.ossProperties = ossProperties;
        this.counterService = counterService;
        this.userCounterService = userCounterService;
        this.redis = redis;
        this.knowPostDetailCache = knowPostDetailCache;
        this.hotKey = hotKey;
        this.ragIndexService = ragIndexService;
        this.userService = userService;
    }

    /**
     * 使指定ID的缓存失效
     *
     * @param id 要使缓存失效的文章ID
     */
    private void invalidateCache(long id) {
        // 构建缓存键，包含文章ID和布局版本号
        String pageKey = "knowpost:detail:" + id + ":v" + DETAIL_LAYOUT_VER;
        // 从Redis中删除缓存
        redis.delete(pageKey);
        // 从本地缓存中删除
        knowPostDetailCache.invalidate(pageKey);
    }

    /**
     * 根据对象键生成公开访问的URL
     *
     * @param objectKey 对象在OSS中的键
     * @return 完整的公开访问URL
     */
    private String publicUrl(String objectKey) {
        // 从配置中获取公开域名
        String publicDomain = ossProperties.getPublicDomain();
        // 如果配置中设置了公开域名，则使用公开域名拼接URL
        if (publicDomain != null && !publicDomain.isBlank()) {
            // 移除域名末尾的斜杠（如果有），然后与对象键拼接
            return publicDomain.replaceAll("/$", "") + "/" + objectKey;
        }
        // 如果未配置公开域名，则使用默认的endpoint格式拼接URL
        return "https://" + ossProperties.getBucket() + "." + ossProperties.getEndpoint() + "/" + objectKey;
    }

    /**
     * 将字符串列表转换为JSON字符串，如果列表为空则返回null
     *
     * @param tagList 需要转换为JSON的字符串列表
     * @return 转换后的JSON字符串，如果输入列表为空则返回null
     * @throws BusinessException 当JSON处理失败时抛出业务异常
     */
    private String toJsonOrNull(List<String> tagList) {
        // 检查列表是否为空，如果为空则直接返回null
        if (CollectionUtil.isEmpty(tagList)) {
            return null;
        }
        try {
            // 使用ObjectMapper将列表转换为JSON字符串
            return objectMapper.writeValueAsString(tagList);
        } catch (JsonProcessingException e) {
            // 捕获JSON处理异常，并抛出业务异常
            throw new BusinessException(ErrorCode.BAD_REQUEST, "JSON 处理失败");
        }
    }

    /**
     * 验证可见性参数是否有效
     *
     * @param visible 可见性参数字符串，可能为null
     * @return 如果可见性参数有效则返回true，否则返回false
     */
    private boolean isValidVisible(String visible) {
        // 检查输入参数是否为null
        if (visible == null) {
            return false;
        }
        // 使用switch表达式检查可见性参数是否为允许的值之一
        return switch (visible) {
            // 允许的可见性值：public, followers, school, private, unlisted
            case "public", "followers", "school", "private", "unlisted" -> true;
            // 其他所有值都视为无效
            default -> false;
        };
    }

    @Override    // 标记重写父类方法
    @Transactional // 标记事务注解，确保方法在事务中执行
    public long createDraft(long creatorId) {
        // 生成唯一ID
        long id = idGen.nextId();
        // 获取当前时间戳
        Instant now = Instant.now();
        // 构建知识帖子对象
        KnowPosts knowPosts = KnowPosts.builder()
                .id(id)                    // 设置帖子ID
                .creatorId(creatorId)      // 设置创建者ID
                .status("draft")           // 设置帖子状态为"草稿"        // 设置帖子类型为"图文"
                .type("image_text")         // 设置帖子可见性为"公开"
                .visible("public")              // 设置是否置顶为"否"
                .isTop(false)           // 设置创建时间为当前时间
                .createTime(now)           // 设置更新时间为当前时间
                .updateTime(now)
                // 保存帖子对象到数据库
                .build();
        // 返回新创建的帖子ID
        this.save(knowPosts);
        return id;
    }

    /**
     * 确认并关联文章的实际内容文件。
     * <p>
     * 场景：前端直接将文件上传到 OSS 后，拿到 objectKey 等元数据，调用此接口通知后端。
     * 后端负责：
     * 1. 校验并更新数据库记录。
     * 2. 清除旧缓存，防止用户看到旧内容。
     * 3. 异步触发 AI 索引，为后续的 RAG（检索增强生成）做准备。
     * </p>
     *
     * @param creatorId 操作者ID（用于权限校验，确保是作者本人）。
     * @param id        文章草稿ID。
     * @param objectKey 文件在 OSS 中的路径（唯一标识）。
     * @param etag      文件的 ETag（通常是 MD5），用于校验文件一致性。
     * @param size      文件大小（字节）。
     * @param sha256    文件的 SHA-256 哈希值，用于后续可能的去重或完整性校验。
     */
    @Override
    @Transactional(rollbackFor = Exception.class) // 使用事务注解，确保方法执行过程中出现异常时事务会回滚
    @DelayedDoubleDelete(id = "#id", delay = 500)
    public void confirmContent(long creatorId, long id, String objectKey, String etag, Long size, String sha256) {
        //延迟双删策略：第一次删除缓存是在事务提交前，第二次是在事务提交后延迟500ms
        // 这样可以确保数据库主从同步完成后再删除缓存，避免缓存不一致问题
        invalidateCache(id);
        boolean success = lambdaUpdate().eq(KnowPosts::getId, id)
                .eq(KnowPosts::getCreatorId, creatorId)
                .set(objectKey != null, KnowPosts::getContentObjectKey, objectKey)
                .set(etag != null, KnowPosts::getContentEtag, etag)
                .set(size != null, KnowPosts::getContentSize, size)
                .set(sha256 != null, KnowPosts::getContentSha256, sha256)
                .set(KnowPosts::getContentUrl, publicUrl(objectKey)) // 生成公开访问URL
                .set(KnowPosts::getUpdateTime, Instant.now()) // 设置更新时间为当前时间
                .update();
        if (!success) {
            // 如果更新失败，抛出业务异常
            throw new BusinessException(ErrorCode.BAD_REQUEST, "草稿不存在或无权限");
        }
        // 【核心机制：注册监听器】
        // 翻译：等下如果数据库事务“盖章生效”了，请帮我做下面的事
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                // 触发 RAG（检索增强生成）预索引
                // 这是一个“附加动作”，不是核心业务，所以用 try-catch 包裹。
                // 目的：将文章内容发送给向量数据库或 LLM 服务，提前生成 Embeddings。
                // 好处：当文章正式发布时，无需等待索引时间，用户立刻就能搜到。
                //这里由于是草稿状态直接跳过了
                try {
                    // ensureIndexed 内部应该是幂等的：如果已索引则跳过，未索引则创建。
                    ragIndexService.ensureIndexed(id);
                } catch (Exception e) {
                    // 7. 容错处理
                    // 如果 AI 服务挂了，只记录警告日志，不要阻断用户保存文章的主流程。
                    // 此时文章已保存成功，索引可以在后续通过定时任务补偿。
                    log.warn("Pre-index after content confirm failed, post {}: {}", id, e.getMessage());
                }
            }
        });
    }

    /**
     * 更新文章元数据
     *
     * @param creatorId   创建者ID
     * @param id          文章ID
     * @param title       文章标题
     * @param tagId       标签ID
     * @param tags        标签列表
     * @param imgUrls     图片URL列表
     * @param visible     可见性设置
     * @param isTop       是否置顶
     * @param description 文章描述
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @DelayedDoubleDelete(id = "#id", delay = 500)
    public void updateMetadata(long creatorId, long id, String title, Long tagId, List<String> tags, List<String> imgUrls, String visible, Boolean isTop, String description) {
        // 使指定ID的缓存失效，确保获取最新数据
        invalidateCache(id);
        // 构建KnowPosts对象，设置更新后的文章元数据
        boolean success = lambdaUpdate().set(title != null, KnowPosts::getTitle, title)
                .set(tagId != null, KnowPosts::getTagId, tagId)
                .set(tags != null, KnowPosts::getTags, toJsonOrNull(tags))
                .set(imgUrls != null, KnowPosts::getImgUrls, toJsonOrNull(imgUrls))
                .set(visible != null, KnowPosts::getVisible, visible)
                .set(isTop != null, KnowPosts::getIsTop, isTop)
                .set(description != null, KnowPosts::getDescription, description)
                .set(KnowPosts::getUpdateTime, Instant.now()) // 更新更新时间
                .eq(KnowPosts::getId, id) // 确保更新的是指定ID的文章
                .eq(KnowPosts::getCreatorId, creatorId) // 确保操作者是文章作者
                .update();
        if (!success) {
            // 如果更新失败，抛出业务异常，提示草稿不存在或无权限
            throw new BusinessException(ErrorCode.BAD_REQUEST, "草稿不存在或无权限");
        }
    }

    /**
     * 发布文章的方法
     * 使用了事务管理和延迟双删除的自定义注解
     *
     * @param creatorId 创建者ID
     * @param id        文章ID
     */
    @Override
    @Transactional
    @DelayedDoubleDelete(id = "#id", delay = 500) // 自定义注解，用于延迟双删除，指定id参数和500毫秒延迟
    public void publish(long creatorId, long id) {
        invalidateCache(id); // 清除指定ID的缓存
        // 执行更新操作，如果更新失败则抛出业务异常
        boolean success = lambdaUpdate().eq(KnowPosts::getId, id)
                .eq(KnowPosts::getCreatorId, creatorId)
                .set(KnowPosts::getStatus, "published")
                .set(KnowPosts::getPublishTime, Instant.now())
                .set(KnowPosts::getUpdateTime, Instant.now())
                .update();
        if (!success) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "草稿不存在或无权限");
        }
        // 注册事务同步回调，在事务提交后执行
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() { // 重写afterCommit方法，在事务提交后执行
                try {
                    userCounterService.incrementPosts(creatorId,1); // 增加用户文章计数
                }catch (Exception e){
                    log.warn("Increment post count failed, user {}: {}", creatorId, e.getMessage());
                }
                try {
                    // 触发 RAG（检索增强生成）预索引
                    // 这是一个“附加动作”，不是核心业务，所以用 try-catch 包裹。
                    // 目的：将文章内容发送给向量数据库或 LLM 服务，提前生成 Embeddings。
                    // 好处：当文章正式发布时，无需等待索引时间，用户立刻就能搜到。
                    ragIndexService.ensureIndexed(id);
                } catch (Exception e) {
                    log.warn("Pre-index after publish failed, post {}: {}", id, e.getMessage());
                }
            }
        });
    }


    /**
     * 更新帖子置顶状态的方法
     *
     * @param creatorId 创建者ID，用于验证权限
     * @param id        帖子ID，需要更新的目标帖子
     * @param isTop     是否置顶，true表示置顶，false表示取消置顶
     * @throws BusinessException 当草稿不存在或无权限时抛出业务异常
     */
    @Override
    @DelayedDoubleDelete(id = "#id", delay = 500)
    @Transactional
    public void updateTop(long creatorId, long id, boolean isTop) {
        invalidateCache(id); // 清除缓存，确保数据一致性
        boolean success = lambdaUpdate().eq(KnowPosts::getId, id)  // 设置更新条件：帖子ID匹配
                .eq(KnowPosts::getCreatorId, creatorId)  // 设置更新条件：创建者ID匹配，验证权限
                .set(KnowPosts::getIsTop, isTop)  // 设置更新字段：置顶状态
                .set(KnowPosts::getUpdateTime, Instant.now())  // 设置更新字段：更新时间
                .update();  // 执行更新操作
        if (!success) {  // 如果更新失败
            throw new BusinessException(ErrorCode.BAD_REQUEST, "草稿不存在或无权限");  // 抛出业务异常
        }
    }

    /**
     * 更新帖子的可见性
     * 该方法使用事务管理，并带有延迟双删除功能
     *
     * @param creatorId 发帖者ID，用于验证权限
     * @param id        要更新的帖子ID
     * @param visible   可见性值，必须是合法的可见性选项
     * @throws BusinessException 如果可见性值不合法或帖子不存在/无权限
     */
    @Override
    @Transactional
    @DelayedDoubleDelete(id = "#id", delay = 500)
    public void updateVisibility(long creatorId, long id, String visible) {
        // 验证可见性值是否合法
        if (!isValidVisible(visible)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "可见性取值非法");
        }
        // 使相关缓存失效
        invalidateCache(id);
        // 执行数据库更新操作，设置新的可见性和更新时间
        boolean success = lambdaUpdate().eq(KnowPosts::getId, id)
                .eq(KnowPosts::getCreatorId, creatorId)  // 确保只有发帖者能修改
                .set(KnowPosts::getVisible, visible)      // 设置新的可见性
                .set(KnowPosts::getUpdateTime, Instant.now())  // 更新修改时间
                .update();  // 执行更新操作
        // 检查更新是否成功
        if (!success) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "草稿不存在或无权限");
        }
    }

    /**
     * 删除指定ID的草稿，带有事务支持和延迟双删功能
     *
     * @param creatorId 创建者ID，用于权限验证
     * @param id        要删除的草稿ID
     * @throws BusinessException 当草稿不存在或无权限时抛出
     */
    @Override
    @Transactional
    @DelayedDoubleDelete(id = "#id", delay = 500)
    public void delete(long creatorId, long id) {
        invalidateCache(id);  // 首先使缓存失效
        // 使用Lambda更新器更新草稿状态
        boolean success = lambdaUpdate()
                .eq(KnowPosts::getId, id)  // 设置条件：草稿ID等于传入的id
                .eq(KnowPosts::getCreatorId, creatorId)  // 设置条件：创建者ID等于传入的creatorId
                .set(KnowPosts::getStatus, "deleted")  // 设置状态为"deleted"
                .set(KnowPosts::getUpdateTime, Instant.now())  // 更新修改时间为当前时间
                .update();  // 执行更新操作
        // 如果更新失败，抛出业务异常
        if (!success)
            throw new BusinessException(ErrorCode.BAD_REQUEST, "草稿不存在或无权限");
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    userCounterService.incrementPosts(creatorId, -1); // 增加用户文章计数
                } catch (Exception e) {
                    log.warn("Pre-index after publish failed, post {}: {}", id, e.getMessage());
                }
            }
        });
    }

    /**
     * 获取知文详情（含作者信息、图片列表）。
     * <p>
     * 流程：
     * 1. 尝试读取 Redis 缓存。
     * 2. 若缓存命中，直接返回（需叠加实时计数与用户状态）。
     * 3. 若缓存未命中，使用 SingleFlight 锁机制防止缓存击穿。
     * 4. 锁内再次检查缓存（双重检查）。
     * 5. 若仍未命中，回源查询数据库。
     * 6. 校验内容状态与访问权限。
     * 7. 组装数据并写入 Redis 缓存（带随机过期时间与热点自动延期）。
     * 8. 返回最终结果（叠加用户维度状态）。
     * </p>
     *
     * @param id                    知文 ID
     * @param currentUserIdNullable 当前用户 ID（可空，用于判断权限与点赞状态）
     * @return 知文详情响应
     */
    @Override
    @Transactional(readOnly = true)
    public KnowPostDetailResponse getDetail(long id, Long currentUserIdNullable) {
        // 1. 构造缓存 Key：knowpost:detail:{id}:v{version}
        String pageKey = "knowpost:detail:" + id + ":v" + DETAIL_LAYOUT_VER;
        KnowPostDetailResponse local = knowPostDetailCache.getIfPresent(pageKey);
        //如果本地缓存不为空
        if (local != null) {
            // 如果是热点数据，则延长缓存时间 异步记录热点
            CompletableFuture.runAsync(() -> recordHotKeyAndExtendTtl(id, pageKey));
            log.info("detail source=local key={}", pageKey);
            return enrichDetailResponse(local, currentUserIdNullable, true);
        }
        String cached = redis.opsForValue().get(pageKey);
        // 2. 第一次尝试处理缓存命中
        // 如果缓存中有数据（且不是 "NULL"），则解析并返回
        KnowPostDetailResponse resp = tryProcessCacheHit(cached, id, pageKey, currentUserIdNullable, "page");
        if (resp != null) {
            return resp;
        }
        // 3. 缓存未命中，进入 SingleFlight 模式
        // 对同一个 pageKey 加锁，防止高并发下大量请求同时打到数据库（缓存击穿/惊群效应）
        Object lock = singleFlight.computeIfAbsent(pageKey, k -> new Object());
        try {
            synchronized (lock) {
                // 4. 双重检查（Double Check）
                // 在获取锁后，再次检查缓存，因为在排队等待锁的过程中，前一个请求可能已经把数据写入缓存了
                String again = redis.opsForValue().get(pageKey);
                try {
                    resp = tryProcessCacheHit(again, id, pageKey, currentUserIdNullable, "page(after-flight)");
                } catch (BusinessException e) {
                    // 如果缓存中明确记录了 "NULL"（即内容不存在），则直接抛出异常，不再查库
                    singleFlight.remove(pageKey);
                    throw e;
                }
                if (resp != null) {
                    // 缓存已由其他线程填充，直接返回
                    singleFlight.remove(pageKey);
                    return resp;
                }
                // 5. 回源查询数据库
                KnowPosts post = this.getById(id);
                // 增加判空，防止 copy 时空指针，并处理缓存穿透
                if (post == null || "deleted".equals(post.getStatus())) {
                    // 缓存空对象，防止攻击者一直查不存在的 ID
                    redis.opsForValue().set(pageKey, "NULL",
                            java.time.Duration.ofSeconds(30 + ThreadLocalRandom.current().nextInt(31)));
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "内容不存在");
                }
                KnowPostDetailRow row = BeanCopyUtils.copy(post, KnowPostDetailRow.class);
                //补充缺失的属性
                Users user = userService.findById(row.getCreatorId()).orElseThrow(()-> new BusinessException(ErrorCode.BAD_REQUEST, "作者不存在"));
                if (user != null ) {
                    row.setAuthorAvatar(user.getAvatar());
                    row.setAuthorNickname(user.getNickname());
                } else {
                    row.setAuthorNickname("未知用户"); // 兜底
                    row.setAuthorAvatar("");
                }
                //6.防止缓存穿透和缓存雪崩
                if (row == null || "deleted".equals(row.getStatus())) {
                    redis.opsForValue().set(pageKey, "NULL",
                            java.time.Duration.ofSeconds(30 + ThreadLocalRandom.current().nextInt(31)));
                    singleFlight.remove(pageKey);
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "内容不存在");
                }
                // 7. 权限校验
                // 公开策略：状态为 published 且可见性为 public 的内容可直接访问
                // 私有策略：否则仅作者本人可见
                boolean isPublic = "published".equals(row.getStatus()) && "public".equals(row.getVisible());
                //当前用户等于创建该知文的用户
                boolean isOwner = currentUserIdNullable != null && row.getCreatorId() != null
                        && currentUserIdNullable.equals(row.getCreatorId());
                if (!isPublic && !isOwner) {
                    singleFlight.remove(pageKey);
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "无权限查看");
                }
                // 8. 组装响应对象
                // 解析图片和标签 JSON
                List<String> images = parseStringArray(row.getImgUrls());
                List<String> tags = parseStringArray(row.getTags());
                Map<String, Long> counts = counterService.getCounts("knowpost", String.valueOf(row.getId()), List.of("like", "fav"));

                Long likeCount = counts.getOrDefault("like", 0L);
                Long favoriteCount = counts.getOrDefault("fav", 0L);
                resp = new KnowPostDetailResponse(
                        String.valueOf(row.getId()),
                        row.getTitle(),
                        row.getDescription(),
                        row.getContentUrl(),
                        images,
                        tags,
                        String.valueOf(row.getCreatorId()),
                        row.getAuthorAvatar(),
                        row.getAuthorNickname(),
                        row.getAuthorTagJson(),
                        likeCount,
                        favoriteCount,
                        null, // liked 状态暂时留空，由 enrich 填充
                        null, // faved 状态暂时留空，由 enrich 填充
                        row.getIsTop(),
                        row.getVisible(),
                        row.getType(),
                        row.getPublishTime()
                );
                //写入缓存
                try {
                    String json = objectMapper.writeValueAsString(resp);
                    int baseTtl = 60;
                    // 增加随机抖动（Jitter），防止大量缓存同时过期（雪崩）
                    int jitter = ThreadLocalRandom.current().nextInt(30);
                    // 根据热度检测结果动态调整 TTL，热点内容缓存时间更长
                    int target = hotKey.ttlForPublic(baseTtl, pageKey);
                    redis.opsForValue().set(pageKey, json, java.time.Duration.ofSeconds(Math.max(target, baseTtl + jitter)));
                    // L1 填充 写入本地缓存
                    knowPostDetailCache.put(pageKey, resp);
                } catch (Exception ignore) {}

                    // 10. 释放锁并返回最终结果
                    // 返回前调用 enrich 填充用户维度的 liked/faved 状态
                    singleFlight.remove(pageKey);
                    return enrichDetailResponse(resp, currentUserIdNullable, false);
                }
        } finally {
            // 释放锁
            // 无论上面是 return 了，还是 throw Exception 了，这里一定会执行！
            // 这行代码是防止内存泄漏的“救命稻草”。
            singleFlight.remove(pageKey);
        }
    }

/**
 * 解析JSON字符串为字符串列表
 * @param json 需要解析的JSON格式字符串
 * @return 解析后的字符串列表，如果输入为空或解析失败则返回空列表
 */
    private List<String> parseStringArray(String json) {
    // 检查输入是否为空或空白字符串
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
        // 使用ObjectMapper将JSON字符串解析为List<String>类型
           return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        }catch (Exception e){
        // 发生异常时返回空列表
            return Collections.emptyList();
        }
    }

    /**
     * 尝试处理缓存命中逻辑。
     * @param cached Redis 中读取的缓存字符串
     * @param id 内容 ID
     * @param pageKey 页面缓存 Key
     * @param uid 当前用户 ID
     * @param sourceLog 日志来源标识
     * @return 若成功处理命中则返回响应对象，否则返回 null
     */

    private KnowPostDetailResponse tryProcessCacheHit(String cached, long id, String pageKey,
                                                      Long uid, String sourceLog) {
        // 1. 缓存为空，未命中
        if (cached == null) {
            return null;
        }
        // 2. 命中空值缓存（防止穿透）
        if ("NULL".equals(cached)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "内容不存在");
        }
        //3. 缓存命中
        try {
            KnowPostDetailResponse base = objectMapper.readValue(cached, KnowPostDetailResponse.class);
            // L1 填充
            knowPostDetailCache.put(pageKey, base);
            // 4. 记录热度并尝试续期
            // 如果该内容正在被高频访问，自动延长其缓存 TTL
            recordHotKeyAndExtendTtl(id, pageKey);
            log.info("detail source={} key={}", sourceLog, pageKey);
            // 5. 叠加实时数据（计数与用户状态）并返回
            return enrichDetailResponse(base, uid, true);
        }catch (Exception e){
            // 反序列化失败等异常情况，视为未命中，回源修复
            return null;
        }
    }

    /**
     * 丰富详情响应：叠加实时计数与用户状态。
     * @param base 基础响应对象（来自缓存或 DB）
     * @param uid 当前用户 ID
     * @param refreshCounts 是否需要从 CounterService 刷新计数（缓存命中时需要，DB 回源时不需要）
     * @return 叠加了最新状态的响应对象
     */

    private KnowPostDetailResponse enrichDetailResponse(KnowPostDetailResponse base, Long uid
            , boolean refreshCounts) {

        Long likeCount = base.likeCount();
        Long favCount = base.favoriteCount();
        // 1. 刷新计数（仅在走缓存时执行）
        // 因为缓存中的计数可能是旧的，权威计数在 CounterService (Redis SDS)
        if (refreshCounts){
            Map<String, Long> counts = counterService.getCounts("knowpost", base.id(), List.of("like", "fav"));
            likeCount = counts.getOrDefault("like", likeCount == null ? 0L : likeCount);
            favCount = counts.getOrDefault("fav", favCount == null ? 0L : favCount);
        }
        // 2. 获取用户维度的状态（是否已点赞/收藏）
        // 这部分数据是个性化的，不能存入公共缓存
        Boolean liked = uid != null && counterService.isLiked("knowpost", base.id(), uid);
        Boolean faved = uid != null && counterService.isFaved("knowpost", base.id(), uid);
        // 3. 构造新的 Record 对象返回
        return new KnowPostDetailResponse(
                base.id(),
                base.title(),
                base.description(),
                base.contentUrl(),
                base.images(),
                base.tags(),
                base.authorId(),
                base.authorAvatar(),
                base.authorNickname(),
                base.authorTagJson(),
                likeCount,
                favCount,
                liked,
                faved,
                base.isTop(),
                base.visible(),
                base.type(),
                base.publishTime()
        );
    }

    /**
     * 记录内容热度，并根据热度等级延长相关缓存的 TTL。
     * 延长的缓存包括：
     * 1. 详情页整页缓存 (knowpost:detail:{id})
     * 2. Feed 流内容片段缓存 (feed:item:{id})
     * 这样可以确保热点内容在 Feed 流中也不会轻易过期，避免 Feed 流回源。
     * @param id 内容 ID
     * @param detailPageKey 详情页缓存 Key
     */

    private void recordHotKeyAndExtendTtl(long id, String detailPageKey) {
        // 统一使用 knowpost:{id} 作为热度统计 Key
        String hotKeyId = "knowpost:" + id;
        hotKey.record(hotKeyId);
        int baseTtl = 60;
        int target = hotKey.ttlForPublic(baseTtl, hotKeyId);
        Long expire = redis.getExpire(detailPageKey);
        if (expire < target) {
            redis.expire(detailPageKey, java.time.Duration.ofSeconds(target));
        }
        // 2. 延长 Feed 流内容片段缓存
        String itemKey = "feed:item:" + id;
        Long itemTtl = redis.getExpire(itemKey);
        if (itemTtl < target) {
            redis.expire(itemKey, java.time.Duration.ofSeconds(target));
        }
    }
}
