package com.pacs.system.controller;

import com.pacs.system.config.BusinessException;
import com.pacs.system.dicom.DicomMetadata;
import com.pacs.system.dicom.DicomService;
import com.pacs.system.dto.ApiResponse;
import com.pacs.system.dto.SysErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * DICOM 文件管理控制器
 */
@Slf4j
@RestController
@RequestMapping("/dicom")
@RequiredArgsConstructor
public class DicomController {

    private final DicomService dicomService;

    /**
     * 上传 DICOM 文件
     */
    @PostMapping("/upload")
    public ApiResponse<Map<String, Object>> uploadDicomFile(
            @RequestParam("file") MultipartFile file) {
        try {
            String filePath = dicomService.storeDicomFile(file);
            
            // 读取元数据
            DicomMetadata metadata = dicomService.extractMetadata(
                    dicomService.readDicomAttributes(file.getBytes()));
            
            Map<String, Object> result = new HashMap<>();
            result.put("filePath", filePath);
            result.put("metadata", metadata);
            
            return ApiResponse.ok(result, "DICOM 文件上传成功");
        } catch (IOException e) {
            log.error("DICOM 文件上传失败", e);
            throw new BusinessException(SysErrorCode.DCM_UPLOAD_FAILED.getCode(), 
                    "DICOM 文件上传失败：" + e.getMessage());
        }
    }

    /**
     * 获取 DICOM 图像 (转换为 PNG)
     */
    @GetMapping("/image")
    public ResponseEntity<byte[]> getDicomImage(
            @RequestParam String path,
            @RequestParam(defaultValue = "png") String format) {
        try {
            byte[] imageBytes = dicomService.convertToImage(path, format);
            return ResponseEntity
                    .ok()
                    .contentType(MediaType.IMAGE_PNG)
                    .body(imageBytes);
        } catch (IOException e) {
            log.error("获取 DICOM 图像失败", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 获取 DICOM 元数据
     */
    @GetMapping("/metadata")
    public ApiResponse<DicomMetadata> getMetadata(@RequestParam String path) {
        try {
            DicomMetadata metadata = dicomService.extractMetadata(
                    dicomService.readDicomAttributes(Paths.get(path)));
            return ApiResponse.ok(metadata);
        } catch (IOException e) {
            log.error("读取 DICOM 元数据失败", e);
            throw new BusinessException(SysErrorCode.DCM_PARSE_ERROR.getCode(),
                    "读取 DICOM 元数据失败：" + e.getMessage());
        }
    }

    /**
     * 匿名化 DICOM 文件
     */
    @PostMapping("/anonymize")
    public ApiResponse<Map<String, Object>> anonymizeDicomFile(
            @RequestParam("file") MultipartFile file) {
        try {
            byte[] anonymizedBytes = dicomService.anonymize(file.getBytes());
            
            Map<String, Object> result = new HashMap<>();
            result.put("filename", "anonymized_" + file.getOriginalFilename());
            result.put("size", anonymizedBytes.length);
            result.put("data", anonymizedBytes);
            
            return ApiResponse.ok(result, "DICOM 文件已匿名化");
        } catch (IOException e) {
            log.error("DICOM 文件匿名化失败", e);
            throw new BusinessException(SysErrorCode.DCM_PARSE_ERROR.getCode(),
                    "DICOM 文件匿名化失败：" + e.getMessage());
        }
    }

    /**
     * 查询患者的 DICOM 文件列表
     */
    @GetMapping("/list")
    public ApiResponse<List<String>> listDicomFiles(@RequestParam String patientId) {
        try {
            List<String> files = dicomService.listDicomFiles(patientId);
            return ApiResponse.ok(files);
        } catch (IOException e) {
            log.error("查询 DICOM 文件列表失败", e);
            throw new BusinessException(SysErrorCode.STO_IO_ERROR.getCode(),
                    "查询 DICOM 文件列表失败：" + e.getMessage());
        }
    }
}
