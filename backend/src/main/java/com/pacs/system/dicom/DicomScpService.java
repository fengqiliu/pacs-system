package com.pacs.system.dicom;

import org.dcm4che3.data.Attributes;
import org.dcm4che3.data.Tag;
import org.dcm4che3.net.*;
import org.dcm4che3.net.service.BasicDicomService;
import org.dcm4che3.net.service.DicomServiceException;
import org.dcm4che3.net.service.DicomServiceRegistry;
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
    public void init() throws IOException {
        start();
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
            
            // 添加 DICOM 服务
            DicomServiceRegistry serviceRegistry = new DicomServiceRegistry();
            serviceRegistry.addDicomService(new StorageScpService());
            serviceRegistry.addDicomService(new QueryRetrieveScpService());
            device.addServiceRegistry(serviceRegistry);
            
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
            throw new IOException("启动 DICOM SCP 服务失败", e);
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
        if (executorService != null) {
            executorService.shutdown();
        }
    }

    /**
     * 存储 SCP 服务
     */
    private static class StorageScpService extends BasicDicomService {
        
        public StorageScpService() {
            addTransferCapability(
                    Role.PROP,
                    "*",
                    "*",
                    "*");
        }

        @Override
        protected void doCStore(RQ rq, PDVInputStream data, Attributes cmd, Attributes dataAttrs) 
                throws IOException, DicomServiceException {
            
            log.info("收到 C-STORE 请求 - SOP Class: {}", rq.getAffectedSOPClassUID());
            
            // 读取 DICOM 数据
            byte[] dicomBytes = data.readAll();
            
            // 这里可以调用存储逻辑
            // dicomService.storeDicomFile(...)
            
            log.info("C-STORE 完成 - 数据大小：{} bytes", dicomBytes.length);
        }
    }

    /**
     * 查询/检索 SCP 服务
     */
    private static class QueryRetrieveScpService extends BasicDicomService {
        
        public QueryRetrieveScpService() {
            addTransferCapability(
                    Role.SCP,
                    "*StudyRootQueryRetrieveInformationModelFind",
                    "*",
                    "*");
            addTransferCapability(
                    Role.SCP,
                    "*StudyRootQueryRetrieveInformationModelMove",
                    "*",
                    "*");
        }

        @Override
        protected void doCFind(RQ rq, Attributes cmd, Attributes dataAttrs) 
                throws IOException, DicomServiceException {
            log.info("收到 C-FIND 请求");
            // 实现查询逻辑
        }

        @Override
        protected void doCMove(RQ rq, Attributes cmd, Attributes dataAttrs) 
                throws IOException, DicomServiceException {
            log.info("收到 C-MOVE 请求");
            // 实现检索逻辑
        }
    }
}
