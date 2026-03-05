CREATE TABLE `users` (
                         `id` bigint(20) unsigned NOT NULL AUTO_INCREMENT COMMENT '主键，自增ID',
                         `phone` varchar(32) DEFAULT NULL COMMENT '用户手机号，唯一 (UK)',
                         `email` varchar(128) DEFAULT NULL COMMENT '用户邮箱，唯一 (UK)',
                         `password_hash` varchar(128) NOT NULL COMMENT '加密后的密码 (Argon2/BCrypt)',
                         `nickname` varchar(64) DEFAULT NULL COMMENT '昵称',
                         `avatar` text COMMENT '头像URL (OSS地址)',
                         `bio` varchar(512) DEFAULT NULL COMMENT '个人简介',
                         `zg_id` varchar(64) DEFAULT NULL COMMENT '自定义唯一标识符 (如微信号)，唯一 (UK)',
                         `gender` varchar(16) DEFAULT NULL COMMENT '性别',
                         `birthday` date DEFAULT NULL COMMENT '生日',
                         `school` varchar(128) DEFAULT NULL COMMENT '学校',
                         `tags_json` json DEFAULT NULL COMMENT '用户标签数据 (JSON)',
                         `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
                         `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
                         PRIMARY KEY (`id`),
                         UNIQUE KEY `uk_users_phone` (`phone`),
                         UNIQUE KEY `uk_users_email` (`email`),
                         UNIQUE KEY `uk_users_zg_id` (`zg_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户核心表';


CREATE TABLE `login_logs` (
                              `id` bigint(20) unsigned NOT NULL AUTO_INCREMENT COMMENT '主键',
                              `user_id` bigint(20) unsigned DEFAULT NULL COMMENT '关联 users.id，登录失败可能为空',
                              `identifier` varchar(128) NOT NULL COMMENT '登录使用的标识 (手机/邮箱/用户名)',
                              `channel` varchar(32) DEFAULT NULL COMMENT '登录渠道 (iOS_App, Web_Console)',
                              `ip` varchar(45) DEFAULT NULL COMMENT '登录IP地址',
                              `user_agent` varchar(512) DEFAULT NULL COMMENT '用户设备信息',
                              `status` varchar(16) DEFAULT NULL COMMENT '状态 (成功/失败)',
                              `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '登录时间',
                              PRIMARY KEY (`id`),
                              KEY `ix_login_logs_user_created_at` (`user_id`,`created_at`) COMMENT '查询某用户最近登录记录'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='登录日志表';


CREATE TABLE `know_posts` (
                              `id` bigint(20) unsigned NOT NULL COMMENT '主键，雪花算法生成',
                              `creator_id` bigint(20) unsigned NOT NULL COMMENT '作者ID，关联 users.id',
                              `tag_id` bigint(20) unsigned DEFAULT NULL COMMENT '主分类ID',
                              `tags` json DEFAULT NULL COMMENT '标签数组 JSON',
                              `title` varchar(256) DEFAULT NULL COMMENT '标题',
                              `description` varchar(512) DEFAULT NULL COMMENT '摘要',
                              `content_url` text COMMENT '文章内容OSS地址 (大字段分离)',
                              `content_object_key` varchar(512) DEFAULT NULL COMMENT 'OSS Key',
                              `content_etag` varchar(128) DEFAULT NULL COMMENT 'OSS ETag校验',
                              `content_size` bigint(20) unsigned DEFAULT NULL COMMENT '正文大小',
                              `is_top` tinyint(1) DEFAULT '0' COMMENT '是否置顶 (0:否, 1:是)',
                              `type` varchar(32) DEFAULT NULL COMMENT '类型 (image, text, video)',
                              `status` varchar(16) NOT NULL DEFAULT 'draft' COMMENT '状态: draft(草稿), auditing(审核中), published(已发布)',
                              `visible` varchar(32) DEFAULT 'public' COMMENT '可见性',
                              `img_urls` json DEFAULT NULL COMMENT '图片列表 JSON',
                              `video_url` text COMMENT '视频地址',
                              `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
                              `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
                              `publish_time` timestamp NULL DEFAULT NULL COMMENT '发布时间',
                              PRIMARY KEY (`id`),
                              KEY `ix_know_posts_creator_ct` (`creator_id`,`create_time`) COMMENT '某用户的主页文章列表',
                              KEY `ix_know_posts_status_ct` (`status`,`create_time`) COMMENT 'Feed流/审核列表',
                              KEY `ix_know_posts_tag_ct` (`tag_id`,`create_time`) COMMENT '分类下的文章',
                              KEY `ix_know_posts_top_ct` (`is_top`,`create_time`) COMMENT '置顶文章',
                              CONSTRAINT `fk_know_posts_creator` FOREIGN KEY (`creator_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识库文章表';



-- 关注表：查询“我关注了谁”
CREATE TABLE `following` (
                             `id` bigint(20) unsigned NOT NULL COMMENT '主键，雪花算法',
                             `from_user_id` bigint(20) unsigned NOT NULL COMMENT '关注者 (我)',
                             `to_user_id` bigint(20) unsigned NOT NULL COMMENT '被关注者 (大V)',
                             `rel_status` tinyint(4) DEFAULT '1' COMMENT '关系状态 (1:正常)',
                             `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
                             `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                             PRIMARY KEY (`id`),
                             UNIQUE KEY `uk_from_to` (`from_user_id`,`to_user_id`),
                             KEY `idx_from_created` (`from_user_id`,`created_at`) COMMENT '我的关注列表'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户关注表';

-- 粉丝表：查询“谁关注了我”
CREATE TABLE `follower` (
                            `id` bigint(20) unsigned NOT NULL COMMENT '主键，雪花算法',
                            `to_user_id` bigint(20) unsigned NOT NULL COMMENT '被关注者 (我)',
                            `from_user_id` bigint(20) unsigned NOT NULL COMMENT '关注者 (粉丝)',
                            `rel_status` tinyint(4) DEFAULT '1' COMMENT '关系状态',
                            `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                            PRIMARY KEY (`id`),
                            UNIQUE KEY `uk_to_from` (`to_user_id`,`from_user_id`),
                            KEY `idx_to_created` (`to_user_id`,`created_at`) COMMENT '我的粉丝列表'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户粉丝表';

CREATE TABLE `outbox` (
                          `id` bigint(20) unsigned NOT NULL COMMENT '主键',
                          `aggregate_type` varchar(64) NOT NULL COMMENT '聚合根类型 (如: ORDER, USER)',
                          `aggregate_id` bigint(20) unsigned DEFAULT NULL COMMENT '聚合根ID (业务主键)',
                          `type` varchar(64) NOT NULL COMMENT '事件类型 (如: OrderCreated)',
                          `payload` json NOT NULL COMMENT '消息体内容 (JSON格式)',
                          `created_at` timestamp(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
                          PRIMARY KEY (`id`),
                          KEY `ix_outbox_agg` (`aggregate_type`,`aggregate_id`) COMMENT '聚合根联合索引，用于按业务实体查询',
                          KEY `ix_outbox_ct` (`created_at`) COMMENT '创建时间索引，用于任务轮询'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='本地消息发件箱表';