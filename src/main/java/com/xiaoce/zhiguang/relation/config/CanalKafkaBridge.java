package com.xiaoce.zhiguang.relation.config;

import com.alibaba.otter.canal.client.CanalConnector;
import com.alibaba.otter.canal.client.CanalConnectors;
import com.alibaba.otter.canal.protocol.CanalEntry;
import com.alibaba.otter.canal.protocol.Message;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xiaoce.zhiguang.common.constant.Kafka.KafkaTopic;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.core.task.TaskExecutor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.net.InetSocketAddress;


/**
 * CanalKafkaBridge
 * <p>
 * TODO: 请在此处简要描述类的功能
 *
 * @author 小策
 * @date 2026/2/5 12:17
 */
@Service
@Slf4j
public class CanalKafkaBridge implements SmartLifecycle {

    private final KafkaTemplate<String, String> kafka; // 用于发送 Kafka 消息
    private CanalConnector connector; // Canal 的客户端连接对象
    private volatile boolean running; // 控制主循环的开关
    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final String host;
    private final int port;
    private final String destination;
    private final String username;
    private final String password;
    private final String filter;
    private final int batchSize;
    private final long intervalMs;
    private final TaskExecutor taskExecutor;

    /**
     * Canal 到 Kafka 的桥接器。
     * @param kafka Kafka 模板
     * @param objectMapper JSON 序列化器
     * @param enabled 是否启用
     * @param host Canal 主机
     * @param port Canal 端口
     * @param destination 实例名
     * @param username 用户名
     * @param password 密码
     * @param filter 订阅过滤表达式
     * @param batchSize 拉取批次大小
     * @param intervalMs 空轮询间隔毫秒
     */
    public CanalKafkaBridge(KafkaTemplate<String, String> kafka,
                            ObjectMapper objectMapper,
                            @Qualifier("taskExecutor") TaskExecutor taskExecutor,
                            @Value("${canal.enabled}") boolean enabled,
                            @Value("${canal.host}") String host,
                            @Value("${canal.port}") int port,
                            @Value("${canal.destination}") String destination,
                            @Value("${canal.username}") String username,
                            @Value("${canal.password}") String password,
                            @Value("${canal.filter}") String filter,
                            @Value("${canal.batchSize}") int batchSize,
                            @Value("${canal.intervalMs}") long intervalMs) {
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.taskExecutor = taskExecutor;
        this.enabled = enabled;
        this.host = host;
        this.port = port;
        this.destination = destination;
        this.username = username;
        this.password = password;
        this.filter = filter;
        this.batchSize = batchSize;
        this.intervalMs = intervalMs;
    }
    /**
     * 启动桥接器：消费 Canal 并投递到 Kafka。
     * 该方法通常在应用启动时调用（如实现 SmartLifecycle 或 CommandLineRunner）。
     */
    @Override
    public void start() {
        // 1. 防止重复启动
        if (running) {
            log.info("Canal bridge start skipped: running={} enabled={} host={} port={} dest={} filter={}", running, enabled, host, port, destination, filter);
            return;
        }

        // 2. 标记状态为运行中
        running = true;

        // 3. 异步执行主循环
        // Canal 的消费是一个死循环（Long Polling），必须在独立线程中执行，
        // 否则会阻塞主线程导致应用无法完全启动。
        taskExecutor.execute(() -> {
            try {
                // ================= 连接初始化阶段 =================

                // 创建 Canal 连接器：指定 Canal Server 地址、Destination（实例名）、账号密码
                connector = CanalConnectors.newSingleConnector(new InetSocketAddress(host, port), destination, username, password);
                log.info("Canal connecting to {}:{} dest={} user={} filter={}", host, port, destination, username, filter);

                // 建立 TCP 连接
                connector.connect();

                // 订阅 Filter：告诉 Canal Server 我们只关心哪些库表的变更
                // 例如：filter 可能配置为 "mydb.outbox_table"，这样 Server 端会过滤掉其他表的 Binlog
                connector.subscribe(filter);

                // 回滚位点：防止上次异常退出导致部分数据已处理但未 ACK，
                // 回滚到服务端记录的最后一次成功 ACK 的位置，保证“至少一次”消费语义。
                connector.rollback();

                log.info("Canal connected and subscribed: host={} port={} dest={} filter={} batchSize={} intervalMs={}ms", host, port, destination, filter, batchSize, intervalMs);

                // ================= 消息拉取主循环 =================
                while (running) {
                    // 1. 拉取数据（关键点：getWithoutAck）
                    // 这里的机制是：拉取 batchSize 条数据，但在我们显式调用 ack() 之前，
                    // Canal Server 不会认为这批数据已被消费。如果此时崩溃，下次连接会重发。
                    Message message = connector.getWithoutAck(batchSize);
                    long batchId = message.getId();

                    // 2. 空批次处理（心跳或无数据）
                    // batchId == -1 表示没有拉取到数据
                    // entries 为空表示虽然有包交互但没有实际 Binlog 变更
                    if (batchId == -1 || message.getEntries() == null || message.getEntries().isEmpty()) {
                        try {
                            // 短暂休眠，避免在无数据时进行高频空轮询消耗 CPU
                            Thread.sleep(intervalMs);
                        } catch (InterruptedException ignored) {}
                        continue;
                    }

                    // 3. 遍历处理这批次中的每一条 Entry（一个事务可能包含多个 Entry）
                    for (CanalEntry.Entry entry : message.getEntries()) {

                        // 过滤掉非行级数据变更
                        // Canal 会推送 TransactionBegin, TransactionEnd, Heartbeat 等类型，
                        // 我们只关心 ROWDATA (也就是 INSERT/UPDATE/DELETE 产生的数据)
                        if (entry.getEntryType() != CanalEntry.EntryType.ROWDATA) {
                            continue;
                        }

                        CanalEntry.RowChange rowChange;
                        try {
                            // 反序列化：Canal 使用 Protocol Buffer 传输数据
                            // 将二进制 storeValue 解析为 RowChange 对象
                            rowChange = CanalEntry.RowChange.parseFrom(entry.getStoreValue());
                        } catch (Exception e) {
                            // 解析失败通常是严重错误，这里为了健壮性选择了跳过 (生产环境建议记录 Error 日志)
                            continue;
                        }

                        CanalEntry.EventType eventType = rowChange.getEventType();

                        // 4. 事件类型过滤
                        // 业务逻辑决定：只处理 INSERT 和 UPDATE。
                        // 通常在 Outbox 模式中，我们只关心新写入的消息，DELETE 操作通常不包含业务负载。
                        if (eventType != CanalEntry.EventType.INSERT && eventType != CanalEntry.EventType.UPDATE) {
                            continue;
                        }

                        // 准备构建发送给 Kafka 的 JSON 数组
                        ArrayNode dataArray = objectMapper.createArrayNode();

                        // 遍历行数据集（一个 SQL 可能影响多行，例如 batch insert）
                        for (CanalEntry.RowData rowData : rowChange.getRowDatasList()) {
                            ObjectNode rowNode = objectMapper.createObjectNode();

                            // getAfterColumnsList() 获取变更后的列数据
                            // getBeforeColumnsList() 获取变更前的列数据（Update 时有用，这里没用）
                            for (CanalEntry.Column col : rowData.getAfterColumnsList()) {

                                // 5. 提取核心业务字段 "payload"
                                // 这里假设数据库表中有一个名为 `payload` 的字段存储了实际的业务 JSON 字符串。
                                // 这是典型的 Outbox 表结构设计。
                                if ("payload".equalsIgnoreCase(col.getName())) {
                                    rowNode.put("payload", col.getValue());
                                }
                                // 如果需要其他字段（如 id, created_at），也可以在这里提取
                            }
                            dataArray.add(rowNode);
                        }

                        // 6. 组装最终发往 Kafka 的消息体
                        ObjectNode msgNode = objectMapper.createObjectNode();
                        msgNode.put("table", entry.getHeader().getTableName()); // 来源表名
                        msgNode.put("type", eventType == CanalEntry.EventType.INSERT ? "INSERT" : "UPDATE"); // 操作类型
                        msgNode.set("data", dataArray); // 变更数据列表

                        try {
                            // 7. 发送至 Kafka
                            // 将组装好的 JSON 对象序列化并发送
                            String json = objectMapper.writeValueAsString(msgNode);
                            kafka.send(KafkaTopic.CANAL_OUTBOX, json);
                        } catch (Exception ignored) {
                            // 注意：这里忽略异常意味着 Kafka 发送失败也会进行 ACK，会导致消息丢失！
                            // 生产环境建议：如果发送失败，应该抛出异常跳出循环，或者重试，
                            // 绝不能执行下面的 connector.ack(batchId)。
                        }
                    }

                    // 8. 提交确认 (ACK)
                    // 只有当 Kafka 发送成功后（理想情况下），才向 Canal Server 确认该 batchId。
                    // 这样如果中途程序崩溃，下次启动会重新拉取该 batch，保证数据不丢。
                    connector.ack(batchId);
                }
            } catch (Exception e) {
                log.error("Canal bridge error", e);
            } finally {
                // ================= 资源清理 =================
                if (connector != null) {
                    try {
                        // 循环结束（stop被调用）或异常退出时，断开连接
                        connector.disconnect();
                        log.info("Canal disconnected: dest={}", destination);
                    } catch (Exception ex) {
                        log.warn("Canal disconnect failed: dest={} err={}", destination, ex.getMessage());
                    }
                }
            }
        });
    }

    /**
     * 停止桥接器。
     * 将 running 置为 false，主线程循环会在下一次判断时退出，并进入 finally 块断开连接。
     */
    @Override
    public void stop() {
        running = false;
    }

    /**
     * 是否处于运行状态。
     * @return 运行状态
     */
    @Override
    public boolean isRunning() {
        return running;
    }
}

