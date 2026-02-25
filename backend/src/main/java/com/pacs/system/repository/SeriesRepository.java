package com.pacs.system.repository;

import com.pacs.system.entity.Series;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 序列数据访问层
 */
@Repository
public interface SeriesRepository extends JpaRepository<Series, Long> {

    /**
     * 根据 Series UID 查找
     */
    Optional<Series> findBySeriesInstanceUid(String seriesInstanceUid);

    /**
     * 根据 Study UID 查找所有序列
     */
    List<Series> findByStudyInstanceUidOrderBySeriesNumber(String studyInstanceUid);

    /**
     * 统计序列数量
     */
    long countByStudyInstanceUid(String studyInstanceUid);
}
