package com.investedu.smartassistant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 记录每个来源在各向量库中的标识，供重建及下架清理。 */
@Data
@TableName("kb_vector_ref")
public class KbVectorRef {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String refType;
    private String refId;
    private String store;
    private String vectorIds;
    private Integer segmentCount;
    private LocalDateTime createdAt;
}
