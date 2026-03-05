package com.xiaoce.zhiguang.common.utils;


import com.xiaoce.zhiguang.common.constant.Jwt.KeyConstant;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * PEM 密钥读取工具。
 * <p>
 * 支持从 `Resource` 读取 PKCS#8 私钥与 X.509 公钥，去除头尾与空白后进行 Base64 解码，
 * 生成 `RSAPrivateKey` 与 `RSAPublicKey`。用于 JWT 的 RS256 编解码配置。
 */
public class PemUtils {


    // 目的：工具类里的方法都是 static（静态）的，
    // 可以直接用 PemUtils.readPrivateKey(...) 调用，不需要 new PemUtils()。
    //把构造函数设为 private，就是为了防止你或者别人手误去 new 它。
    private PemUtils() {
    }


    /**
     * 从 PEM 资源读取 RSA 私钥（PKCS#8 格式）。
     *
     * @param resource Spring {@link org.springframework.core.io.Resource}，指向私钥 PEM 文件。
     * @return 解析得到的 {@link RSAPrivateKey}。
     * @throws IllegalStateException 当读取或解析失败时抛出。
     */
    public static RSAPrivateKey readPrivateKey(Resource resource) {
        try {
            // 1.先把文件里的内容全部读成一个长字符串
            String privatePem = readResource(resource);
            // 2. 剥壳：把头、尾、空格、换行符全部删掉
            String keyData = privatePem.replace(KeyConstant.PRIVATE_BEGIN, "")
                    .replace(KeyConstant.PRIVATE_END, "")
                    .replaceAll("\\s", ""); // \s 代表所有空白字符（空格、换行、制表符）

            // 3. 解码：把剩下的 Base64 字符串变成字节数组
            byte[] keyBytes = Base64.getDecoder().decode(keyData);

            // 4. 规格化：告诉 Java 这是 PKCS#8 格式的私钥
            PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(keyBytes);

            // 5. 生成：让 RSA 工厂生产出私钥对象
            KeyFactory kf = KeyFactory.getInstance("RSA");
            return (RSAPrivateKey) kf.generatePrivate(spec);

        } catch (IOException | GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to read RSA private key" , ex);
        }
    }

    public static RSAPublicKey readPublicKey(Resource resource){
        try {
            //读取到文件
            String publicPem = readResource(resource);
            //替换文件中的开头和结尾以及空字符串等等
            String keyData = publicPem.replace(KeyConstant.PUBLIC_BEGIN, "")
                    .replace(KeyConstant.PUBLIC_END, "")
                    .replaceAll("\\s", "");
            // 3. 解码：把剩下的 Base64 字符串变成字节数组
            byte[] keyBytes = Base64.getDecoder().decode(keyData);

            // 区别在这里！公钥使用的是 X509 标准，不是 PKCS#8
            X509EncodedKeySpec spec = new X509EncodedKeySpec(keyBytes);

            KeyFactory kf = KeyFactory.getInstance("RSA");
            return (RSAPublicKey) kf.generatePublic(spec);

        } catch (IOException | GeneralSecurityException e) {
            throw new RuntimeException("Failed to read RSA public key", e);
        }
    }



    /**
     * 读取给定资源的文本内容。
     *
     * @param resource 待读取的资源。
     * @return 使用 UTF-8 解码的文本内容。
     * @throws IOException 发生 I/O 错误时抛出。
     */
    // 这是一个私有的辅助方法：只负责读文件，不管内容
    private static String readResource(Resource resource) throws IOException {
        // 自动关闭流的 try-with-resources 写法
        try (InputStream is = resource.getInputStream()) {
            // 把文件流里的所有字节读出来，用 UTF-8 转成字符串
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

}
