package com.xiaoce.zhiguang.oss.service.Impl;

import com.aliyun.oss.HttpMethod;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.GeneratePresignedUrlRequest;
import com.aliyun.oss.model.PutObjectRequest;
import com.xiaoce.zhiguang.knowpost.domain.po.KnowPosts;
import com.xiaoce.zhiguang.knowpost.mapper.KnowPostsMapper;
import com.xiaoce.zhiguang.oss.config.OssProperties;
import com.xiaoce.zhiguang.oss.domain.dto.StoragePresignRequest;
import com.xiaoce.zhiguang.oss.domain.vo.StoragePresignResponse;
import com.xiaoce.zhiguang.oss.service.IOssStorageService;
import com.xiaoce.zhiguang.common.exception.BusinessException;
import com.xiaoce.zhiguang.common.exception.ErrorCode;
import com.xiaoce.zhiguang.common.utils.FileUtil;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URL;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

/**
 * OssStorageServiceImpl
 * <p>
 *“开临时通行证”（让前端直传）和 “亲自搬运”（帮后端上传头像）的实现
 *
 * @author 小策
 * @date 2026/1/20 13:47
 */
@Service
@RequiredArgsConstructor
public class OssStorageServiceImpl implements IOssStorageService {
    private final OssProperties props;

    private final KnowPostsMapper knowPostMapper;

    /**
     * 生成用于上传文件（PUT 请求）的预签名 URL。
     * <p>
     * 该接口用于授权前端或客户端在指定时间内，直接将文件上传到对象存储服务（如 AWS S3、阿里云 OSS、MinIO），
     * 而无需通过后端服务器中转文件流，从而减轻后端服务器压力。
     * <p>
     * <strong>注意：</strong> 前端在执行 PUT 请求时，必须设置 Header 中的 Content-Type 与此处传入的一致，否则会报签名错误。
     * @param objectKey        对象在存储桶中的唯一标识（即文件路径+文件名），例如 "avatar/user_1001.jpg"。
     * @param contentType      文件的 MIME 类型（例如 "image/jpeg"、"application/pdf"）。
     * <br>该字段不能为空，用于确保上传的文件类型+符合预期。
     * @param expiresInSeconds URL 的有效时长（单位：秒）。超过该时间后 URL 将失效。
     * @return 包含签名信息的完整上传 URL 字符串。客户端可直接向此 URL 发起 PUT 请求上传文件。
     */
    public String generatePresignedPutUrl(String objectKey,
                                          @NotBlank(message = "文件类型不能为空") String contentType,
                                          int expiresInSeconds) {
        ensureConfigured(); // 确保配置已设置
        OSS client = new OSSClientBuilder().build(props.getEndpoint(), props.getAk(), props.getSk());
        try {
            // 创建过期时间对象，将当前时间加上指定的秒数转换为毫秒
            Date expiration = new Date(System.currentTimeMillis() + expiresInSeconds * 1000L);
            // 创建生成预签名URL请求对象，指定存储桶名称、对象键和HTTP方法为PUT
            GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(props.getBucket(), objectKey, HttpMethod.PUT);
            // 设置URL的过期时间
            request.setExpiration(expiration);
            // 如果内容类型不为空且不是空白字符串，则设置请求的内容类型
            if (contentType != null && !contentType.isBlank()) {
                request.setContentType(contentType);
            }
            // 生成预签名URL并将其转换为字符串返回
            URL url = client.generatePresignedUrl(request);
            return url.toString();
        } finally {
            // 在代码块执行完毕后，确保关闭客户端资源
            client.shutdown();
        }
    }

    /**
     * 生成对象的公共访问URL
     * @param objectKey 对象的键（文件名/路径）
     * @return 返回可公开访问的URL字符串
     */
    private String publicUrl(String objectKey) {
        // 检查是否配置了自定义的公共域名
        if (props.getPublicDomain() != null && !props.getPublicDomain().isBlank()) {
            // 如果配置了公共域名，则使用自定义域名
            // 去除域名末尾的斜杠，然后拼接对象键
            return props.getPublicDomain().replaceAll("/$", "") + "/" + objectKey;
        }
        // 如果未配置自定义域名，则使用默认的S3风格URL
        // 格式为：https://桶名.端点/对象键
        return "https://" + props.getBucket() + "." + props.getEndpoint() + "/" + objectKey;
    }

    /**
     * 确保对象存储配置已正确设置
     * 检查必要的配置参数是否已设置，包括端点、访问密钥ID、访问密钥密钥和存储桶名称
     * 如果任何必需的配置参数缺失，将抛出业务异常
     *
     * @throws BusinessException 当任何必需的配置参数缺失时抛出，错误码为BAD_REQUEST，消息为"对象存储未配置"
     */
    private void ensureConfigured() {
        // 检查端点、访问密钥ID、访问密钥密钥和存储桶名称是否都已配置
        if (props.getEndpoint() == null || props.getAk() == null || props.getSk() == null || props.getBucket() == null) {
            // 如果任何必需的配置参数为null，抛出业务异常
            throw new BusinessException(ErrorCode.BAD_REQUEST, "对象存储未配置");
        }
    }

    /**
     * 生成预签名URL
     * @param request 包含生成预签名URL所需的信息
     * @param userId 当前用户的ID
     * @return 包含预签名URL和对象键的响应对象
     */
    @Override
    public StoragePresignResponse createPresign(StoragePresignRequest request, long userId) {
    // 声明一个长整型变量postId，用于存储帖子ID
        long postId;
        try {
    // 尝试将请求中的postId字符串转换为长整型
            postId = Long.parseLong(request.postId());
        } catch (NumberFormatException e) {
            // 如果转换失败，抛出业务异常，提示postId非法
            throw new BusinessException(ErrorCode.BAD_REQUEST, "postId 非法");
        }
        // 根据postId从数据库查询帖子信息
        KnowPosts post = knowPostMapper.selectById(postId);
        // 检查帖子是否存在、创建者ID是否为空、当前用户是否为帖子创建者
            // 如果检查不通过，抛出业务异常，提示草稿不存在或无权限
        if(post == null || post.getCreatorId() == null || !post.getCreatorId().equals(userId)){
            throw new BusinessException(ErrorCode.BAD_REQUEST, "草稿不存在或无权限");
        }
        // 3. 生成 ObjectKey
        // 获取场景
        String scene = request.scene();
        String objectKey; //文件上传成功后，它在云仓库里的唯一名字。
        //得到文件后缀
        String ext = FileUtil.normalizeExt(request.ext(), request.contentType(), scene);
        // 判断上传场景是否为"knowpost_content"
        if ("knowpost_content".equals(scene)) {
            // 如果是内容场景，则构建内容存储的objectKey，格式为"posts/{postId}/content{文件扩展名}"
            objectKey = "posts/" + postId + "/content" + ext;
        } else if ("knowpost_image".equals(scene)) {
            //如果是文章内的图片 (knowpost_image),因此这里的objectKey会和下述的上传头像的objectKey不同
            // 使用当前UTC日期格式化为yyyyMMdd格式的字符串
            String date = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneId.of("UTC")).format(Instant.now());
        // 生成一个UUID，移除其中的连字符，并取前8个字符作为随机字符串
            String rand = UUID.randomUUID().toString().replaceAll("-", "").substring(0, 8);
            objectKey = "posts/" + postId + "/images/" + date + "/" + rand + ext;
        } else {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的上传场景");
        }
        // 4. 生成签名URL
        // 设置过期时间为600秒，即10分钟
        int expiresIn = 600; // 10 分钟
        // 生成预签名上传URL，包含对象键、内容类型和过期时间
        String putUrl = this.generatePresignedPutUrl(objectKey, request.contentType(), expiresIn);
        // 创建请求头映射，设置内容类型
        Map<String, String> headers = Map.of("Content-Type", request.contentType());
        return new StoragePresignResponse(objectKey, putUrl, headers, expiresIn);
    }
    /**
     * 更新用户头像方法
     * @param userId 用户ID
     * @param file 用户上传的头像文件
     * @return 返回头像的公开访问URL
     */
    public String updateAvatar(Long userId , MultipartFile file) {
        // 确保配置已正确设置
        ensureConfigured();
        // 获取原始文件名
        String originalFilename = file.getOriginalFilename();
        String ext = "";
        // 如果文件名不为空且包含点号，则获取文件扩展名
        if (originalFilename != null && originalFilename.contains(".")) {
            ext = originalFilename.substring(originalFilename.lastIndexOf("."));
         }
        // 构建存储对象键，格式为：文件夹/用户ID-时间戳.扩展名
        String objectKey = props.getFolder() + "/" + userId + "-" + Instant.now().toEpochMilli() + ext;
        // 创建OSS客户端
        OSS client = new OSSClientBuilder().build(props.getEndpoint(),props.getAk() , props.getSk());
        try {
            // 创建上传请求并执行上传
            PutObjectRequest request = new PutObjectRequest(props.getBucket(), objectKey, file.getInputStream());
            client.putObject(request);
        } catch (IOException e) {
            // 处理文件读取异常
            throw new BusinessException(ErrorCode.BAD_REQUEST, "头像文件读取失败");
        } finally {
            // 确保关闭OSS客户端
            client.shutdown();
        }
        // 返回文件的公开访问URL
        return publicUrl(objectKey);
    }

}

