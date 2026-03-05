package com.xiaoce.zhiguang;
import org.junit.jupiter.api.Test;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

/**
 * 1. 生成原始私钥
 * openssl genrsa -out rsa_private.pem 2048
 * 2. 转换成 PKCS#8 格式（最关键的一步）
 * 注意：不转这一步，Java 读取时会报错 InvalidKeySpecException。
 * openssl pkcs8 -topk8 -inform PEM -in rsa_private.pem -outform PEM -nocrypt -out private.pem
 * 生成的 private.pem 就是你要的私钥。
 * 3. 导出 X.509 公钥
 * openssl rsa -in private.pem -pubout -out public.pem
 * 生成的 public.pem 就是你要的公钥。
 */

public class PublicAndPrivateKeyGenerate {
    @Test
    public void Generate() throws Exception {

        // 1. 初始化 RSA 生成器
        KeyPairGenerator keyPairGen = KeyPairGenerator.getInstance("RSA");
        keyPairGen.initialize(2048); // 长度 2048 位，安全标准

        // 2. 生成密钥对
        KeyPair keyPair = keyPairGen.generateKeyPair();
        RSAPrivateKey privateKey = (RSAPrivateKey) keyPair.getPrivate();
        RSAPublicKey publicKey = (RSAPublicKey) keyPair.getPublic();

        // 3. 打印私钥 (Java 默认生成的就是 PKCS#8 格式)
        // 你的 PemUtils 代码里写的头是 "-----BEGIN PRIVATE KEY-----"，这里必须保持一致
        String privateKeyStr = Base64.getMimeEncoder().encodeToString(privateKey.getEncoded());
        System.out.println("-----BEGIN PRIVATE KEY-----");
        System.out.println(privateKeyStr);
        System.out.println("-----END PRIVATE KEY-----");

        System.out.println("\n---------------------------------------------------------------\n");

        // 4. 打印公钥 (Java 默认生成的就是 X.509 格式)
        String publicKeyStr = Base64.getMimeEncoder().encodeToString(publicKey.getEncoded());
        System.out.println("-----BEGIN PUBLIC KEY-----");
        System.out.println(publicKeyStr);
        System.out.println("-----END PUBLIC KEY-----");
    }
}

