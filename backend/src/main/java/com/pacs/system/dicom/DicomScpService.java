package com.pacs.system.dicom;

import org.dcm4che3.data.Attributes;
import org.dcm4che3.net.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * DICOM SCP (Service Class Provider) 服务
 * 用于接收来自模态设备 (CT/MR 等) 的 DICOM 图像
 * 
 * TODO: 待完善 - 需要实现完整的 DICOM 存储逻辑
 */
@Component
public class DicomScpService {

    private static final Logger log = LoggerFactory.getLogger(DicomScpService.class);

    @Value("${dicom.ae-title:PACS_SERVER}")
    private String aeTitle;

    @Value("${dicom.port:11112}")
    private int port;

    private Device device;
    private ApplicationEntity applicationEntity;
    private ExecutorService executorService;

    @PostConstruct
    public void init() {
        // 延迟启动，避免启动时报错
    }

    @PreDestroy
    public void destroy() {
        stop();
    }

    /**
     * 启动 DICOM SCP 服务
     */
    public void start() throws IOException {
        try {
            // 创建设备
            device = new Device(aeTitle);

            // 创建应用实体
            applicationEntity = new ApplicationEntity(aeTitle);

            // 添加连接
            Connection connection = new Connection();
            connection.setPort(port);
            connection.setHostname("*");
            device.addConnection(connection);

            // 将连接绑定到应用实体
            applicationEntity.addConnection(connection);

            // 将应用实体添加到设备
            device.addApplicationEntity(applicationEntity);

            // 启动设备
            executorService = Executors.newCachedThreadPool();
            device.openConnections(executorService);

            log.info("DICOM SCP 服务已启动 - AE Title: {}, Port: {}", aeTitle, port);

        } catch (Exception e) {
            log.error("启动 DICOM SCP 服务失败", e);
            throw new IOException("启动 DICOM SCP 服务失败：" + e.getMessage(), e);
        }
    }

    /**
     * 停止 DICOM SCP 服务
     */
    public void stop() {
        if (device != null) {
            device.closeConnections();
            log.info("DICOM SCP 服务已停止");
        }
        if (executorService != null && !executorService.isShutdown()) {
            executorService.shutdown();
        }
    }
}
