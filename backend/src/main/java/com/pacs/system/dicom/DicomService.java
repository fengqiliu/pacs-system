package com.pacs.system.dicom;

import lombok.extern.slf4j.Slf4j;
import org.dcm4che3.data.*;
import org.dcm4che3.imageio.plugins.dcm.DicomImageReadParam;
import org.dcm4che3.io.*;
import org.dcm4che3.util.TagUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * DICOM 服务类
 * 处理 DICOM 文件的存储、解析、转换等操作
 */
@Slf4j
@Service
public class DicomService {

    @Value("${dicom.storage-path}")
    private String storagePath;

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HHmmss");

    /**
     * 存储 DICOM 文件
     * @param file 上传的文件
     * @return 存储路径
     */
    public String storeDicomFile(MultipartFile file) throws IOException {
        byte[] bytes = file.getBytes();
        Attributes attributes = readDicomAttributes(bytes);
        
        // 生成存储路径：patientId/studyDate/studyInstanceUID/seriesInstanceUID/sopInstanceUID.dcm
        String patientId = attributes.getString(Tag.PatientID, "UNKNOWN");
        String studyDate = attributes.getString(Tag.StudyDate, LocalDate.now().format(DATE_FORMATTER));
        String studyUid = attributes.getString(Tag.StudyInstanceUID, UUID.randomUUID().toString());
        String seriesUid = attributes.getString(Tag.SeriesInstanceUID, UUID.randomUUID().toString());
        String sopUid = attributes.getString(Tag.SOPInstanceUID, UUID.randomUUID().toString());
        
        Path dirPath = Paths.get(storagePath, patientId, studyDate, studyUid, seriesUid);
        Files.createDirectories(dirPath);
        
        Path filePath = dirPath.resolve(sopUid + ".dcm");
        Files.write(filePath, bytes);
        
        log.info("DICOM 文件已存储：{}", filePath);
        return filePath.toString();
    }

    /**
     * 读取 DICOM 文件属性
     */
    public Attributes readDicomAttributes(byte[] bytes) throws IOException {
        try (InputStream is = new ByteArrayInputStream(bytes)) {
            DicomInputStream dis = new DicomInputStream(is);
            Attributes attributes = dis.readDataset(-1, -1);
            dis.close();
            return attributes;
        }
    }

    /**
     * 读取 DICOM 文件属性
     */
    public Attributes readDicomAttributes(Path path) throws IOException {
        try (InputStream is = Files.newInputStream(path)) {
            DicomInputStream dis = new DicomInputStream(is);
            Attributes attributes = dis.readDataset(-1, -1);
            dis.close();
            return attributes;
        }
    }

    /**
     * 将 DICOM 转换为 PNG/JPEG 图像
     * @param dicomPath DICOM 文件路径
     * @param format 输出格式 (png/jpeg)
     * @return 图像字节数组
     */
    public byte[] convertToImage(String dicomPath, String format) throws IOException {
        Path path = Paths.get(dicomPath);
        if (!Files.exists(path)) {
            throw new FileNotFoundException("DICOM 文件不存在：" + dicomPath);
        }

        try (InputStream is = Files.newInputStream(path)) {
            DicomInputStream dis = new DicomInputStream(is);
            DicomImageReader reader = (DicomImageReader) ImageIO.getImageReadersByFormatName("DICOM").next();
            reader.setInput(dis);
            
            DicomImageReadParam param = (DicomImageReadParam) reader.getDefaultImageReadParam();
            BufferedImage image = reader.read(0, param);
            
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(image, format, baos);
            
            reader.dispose();
            dis.close();
            
            return baos.toByteArray();
        }
    }

    /**
     * 提取 DICOM 元数据
     */
    public DicomMetadata extractMetadata(Attributes attributes) {
        DicomMetadata metadata = new DicomMetadata();
        
        // 患者信息
        metadata.setPatientId(attributes.getString(Tag.PatientID));
        metadata.setPatientName(attributes.getString(Tag.PatientName));
        metadata.setPatientSex(attributes.getString(Tag.PatientSex));
        metadata.setPatientBirthDate(attributes.getString(Tag.PatientBirthDate));
        
        // 检查信息
        metadata.setStudyInstanceUID(attributes.getString(Tag.StudyInstanceUID));
        metadata.setStudyDate(attributes.getString(Tag.StudyDate));
        metadata.setStudyTime(attributes.getString(Tag.StudyTime));
        metadata.setStudyDescription(attributes.getString(Tag.StudyDescription));
        metadata.setAccessionNumber(attributes.getString(Tag.AccessionNumber));
        metadata.setModalitiesInStudy(attributes.getString(Tag.ModalitiesInStudy));
        
        // 序列信息
        metadata.setSeriesInstanceUID(attributes.getString(Tag.SeriesInstanceUID));
        metadata.setSeriesNumber(attributes.getString(Tag.SeriesNumber));
        metadata.setSeriesDescription(attributes.getString(Tag.SeriesDescription));
        metadata.setModality(attributes.getString(Tag.Modality));
        metadata.setSeriesDate(attributes.getString(Tag.SeriesDate));
        metadata.setSeriesTime(attributes.getString(Tag.SeriesTime));
        metadata.setBodyPartExamined(attributes.getString(Tag.BodyPartExamined));
        
        // 实例信息
        metadata.setSopInstanceUID(attributes.getString(Tag.SOPInstanceUID));
        metadata.setSopClassUID(attributes.getString(Tag.SOPClassUID));
        metadata.setInstanceNumber(attributes.getString(Tag.InstanceNumber));
        
        // 设备信息
        metadata.setStationName(attributes.getString(Tag.StationName));
        metadata.setManufacturer(attributes.getString(Tag.Manufacturer));
        metadata.setInstitutionName(attributes.getString(Tag.InstitutionName));
        
        // 图像信息
        metadata.setRows(attributes.getInt(Tag.Rows, 0));
        metadata.setColumns(attributes.getInt(Tag.Columns, 0));
        metadata.setSamplesPerPixel(attributes.getInt(Tag.SamplesPerPixel, 0));
        metadata.setBitsAllocated(attributes.getInt(Tag.BitsAllocated, 0));
        
        return metadata;
    }

    /**
     * 匿名化 DICOM 数据（去除敏感信息）
     */
    public byte[] anonymize(byte[] dicomBytes) throws IOException {
        Attributes attributes = readDicomAttributes(dicomBytes);
        
        // 移除或替换敏感字段
        attributes.remove(Tag.PatientName);
        attributes.remove(Tag.PatientID);
        attributes.remove(Tag.PatientBirthDate);
        attributes.remove(Tag.AccessionNumber);
        attributes.remove(Tag.RequestingPhysician);
        attributes.remove(Tag.PerformingPhysicianName);
        
        // 写入新的 DICOM 数据
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DicomOutputStream dos = new DicomOutputStream(baos);
        dos.writeDataset(attributes);
        dos.close();
        
        return baos.toByteArray();
    }

    /**
     * 查询 DICOM 文件列表
     */
    public List<String> listDicomFiles(String patientId) throws IOException {
        Path patientPath = Paths.get(storagePath, patientId);
        if (!Files.exists(patientPath)) {
            return Collections.emptyList();
        }
        
        List<String> result = new ArrayList<>();
        Files.walk(patientPath)
                .filter(Files::isRegularFile)
                .filter(p -> p.toString().endsWith(".dcm"))
                .forEach(p -> result.add(p.toString()));
        
        return result;
    }
}
