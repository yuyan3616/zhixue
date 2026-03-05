package com.xiaoce.zhiguang.counter.schema;

/**
 * 用户维度计数器的结构定义
 */
public class UserCounterSchema {

    // 对应参数 "5"：总共有 5 个计数指标
    public static final int SCHEMA_LEN = 5;
    
    // 对应参数 "4"：每个指标占 4 个字节 (Int32)
    public static final int FIELD_SIZE = 4;


   // 索引 1: 关注数 (Following)
    public static final int IDX_FOLLOWING = 1;

    // 索引 2: 粉丝数 (Follower)
    public static final int IDX_FOLLOWER = 2;

    // 索引 3: 发文数 (Post)
    public static final int IDX_POST = 3;

    // 索引 4: 获赞数 (Like Got)
    public static final int IDX_LIKE_GOT = 4;

    // 索引 5: 获收藏数 (Fav Got)
    public static final int IDX_FAV_GOT = 5;
}